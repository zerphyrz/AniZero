package eu.kanade.tachiyomi.data.stream

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.core.content.getSystemService
import logcat.LogPriority
import okhttp3.OkHttpClient
import tachiyomi.core.common.util.system.logcat
import java.io.IOException
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Proxy
import java.net.Socket
import java.net.SocketAddress
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

/**
 * Connects to devices in the same network. Android sends everything over mobile data when the Wi-Fi has
 * no internet, like the hotspot of the other device, and nothing in that Wi-Fi can be reached then
 * unless it's asked for.
 */
class StreamNetwork(context: Context) {

    private val connectivityManager = context.getSystemService<ConnectivityManager>()!!

    val client: OkHttpClient = OkHttpClient.Builder()
        .socketFactory(LocalSocketFactory())
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** The network that has [address] in it, null if Android finds the way itself. */
    private fun networkOf(address: InetAddress): Network? {
        @Suppress("DEPRECATION")
        return connectivityManager.allNetworks.firstOrNull { network ->
            val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return@firstOrNull false
            val isLocal = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            isLocal &&
                !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                connectivityManager.getLinkProperties(network)?.routes.orEmpty().any {
                    !it.isDefaultRoute && it.matches(address)
                }
        }
    }

    /** Whether something answers at [address]. */
    fun reach(address: StreamAddress, timeoutMs: Int): Reach = try {
        connect(address, networkOf(InetAddress.getByName(address.host)), timeoutMs)
    } catch (_: IOException) {
        Reach.SILENT
    }

    /** Like [reach] for many addresses in the same network as [own], which is much less work for Android. */
    fun prober(own: LocalAddress, timeoutMs: Int): (StreamAddress) -> Reach {
        val network = networkOf(own.address)
        return { connect(it, network, timeoutMs) }
    }

    private fun connect(address: StreamAddress, network: Network?, timeoutMs: Int): Reach = try {
        Socket().use { socket ->
            network?.bindSafely(socket)
            socket.connect(InetSocketAddress(address.host, address.port), timeoutMs)
        }
        Reach.OPEN
    } catch (e: ConnectException) {
        if (e.message.orEmpty().contains("refused", ignoreCase = true)) Reach.REFUSED else Reach.SILENT
    } catch (_: IOException) {
        Reach.SILENT
    }

    private fun Network.bindSafely(socket: Socket) {
        try {
            bindSocket(socket)
        } catch (e: IOException) {
            // Not allowed with some VPNs, which may let it through
            logcat(LogPriority.WARN, e) { "Failed to choose the network" }
        }
    }

    enum class Reach {
        OPEN,

        /** The device is there, but nothing is shared. */
        REFUSED,

        /** The device isn't there, or the router keeps devices away from each other. */
        SILENT,
    }

    /** Sends [message] from [socket], or from a new one, in the network that has [address] in it. */
    fun send(message: ByteArray, address: InetAddress, port: Int, socket: DatagramSocket? = null) {
        val packet = DatagramPacket(message, message.size, address, port)
        if (socket != null) {
            socket.send(packet)
        } else {
            openDatagramSocket(address).use { it.send(packet) }
        }
    }

    /** @return a socket in the network that has [address] in it. */
    fun openDatagramSocket(address: InetAddress): DatagramSocket {
        val socket = DatagramSocket()
        try {
            socket.broadcast = true
            networkOf(address)?.bindSocket(socket)
        } catch (e: IOException) {
            // Not allowed with some VPNs, which may let it through
            logcat(LogPriority.WARN, e) { "Failed to choose the network" }
        }
        return socket
    }

    /**
     * For the player, which opens connections itself. Everything of the app uses that network until
     * [release] is called.
     */
    fun useFor(host: String) {
        try {
            val network = networkOf(InetAddress.getByName(host))
            // Nothing has to change when it's the one that is used anyway
            connectivityManager.bindProcessToNetwork(network?.takeIf { it != connectivityManager.activeNetwork })
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Failed to use the network of the device" }
        }
    }

    fun release() {
        connectivityManager.bindProcessToNetwork(null)
    }

    /** The routers of the networks. In a hotspot that's the device that opened it. */
    @Suppress("DEPRECATION")
    fun gateways(): List<String> = connectivityManager.allNetworks
        .filter {
            connectivityManager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ==
                false
        }
        .flatMap { connectivityManager.getLinkProperties(it)?.routes.orEmpty() }
        .mapNotNull { (it.gateway as? Inet4Address)?.takeIf { address -> !address.isAnyLocalAddress }?.hostAddress }
        .distinct()

    private inner class LocalSocketFactory : SocketFactory() {
        override fun createSocket(): Socket = object : Socket() {
            override fun connect(endpoint: SocketAddress, timeout: Int) {
                (endpoint as? InetSocketAddress)?.address?.let { networkOf(it) }?.bindSafely(this)
                super.connect(endpoint, timeout)
            }
        }

        override fun createSocket(host: String, port: Int) = createSocket().apply {
            connect(InetSocketAddress(host, port), 0)
        }

        override fun createSocket(host: InetAddress, port: Int) = createSocket().apply {
            connect(InetSocketAddress(host, port), 0)
        }

        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int) =
            createSocket().apply {
                bind(InetSocketAddress(localHost, localPort))
                connect(InetSocketAddress(host, port), 0)
            }

        override fun createSocket(host: InetAddress, port: Int, localAddress: InetAddress, localPort: Int) =
            createSocket().apply {
                bind(InetSocketAddress(localAddress, localPort))
                connect(InetSocketAddress(host, port), 0)
            }
    }

    companion object {
        private val OTHER_INTERFACES = listOf("rmnet", "ccmni", "tun", "ppp", "dummy", "v4-", "ipsec", "lo", "p2p")

        /** The addresses of this device others can reach, the Wi-Fi first. */
        fun addresses(): List<Inet4Address> = localAddresses().map { it.address }

        fun localAddresses(): List<LocalAddress> = try {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && OTHER_INTERFACES.none(it.name::startsWith) }
                .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
                .flatMap { it.interfaceAddresses.asSequence() }
                .mapNotNull { own ->
                    (own.address as? Inet4Address)
                        ?.takeIf { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                        ?.let { LocalAddress(it, own.networkPrefixLength.toInt(), own.broadcast as? Inet4Address) }
                }
                .toList()
        } catch (e: IOException) {
            logcat(LogPriority.WARN, e) { "Failed to get the addresses" }
            emptyList()
        }
    }
}

/** An address of this device, and the network it's in. */
data class LocalAddress(val address: Inet4Address, val prefixLength: Int, val broadcast: Inet4Address?) {

    private val value = address.toInt()

    /** Whether [other] is in the same network. */
    operator fun contains(other: Inet4Address): Boolean {
        val mask = if (prefixLength <= 0) 0 else -1 shl (32 - prefixLength.coerceAtMost(32))
        return other.toInt() and mask == value and mask
    }

    /**
     * All the other addresses of the network, the ones closest to this device first. Of networks that are
     * too large to ask everyone, only the part this device is in.
     */
    fun neighbors(): List<String> {
        val prefix = prefixLength.coerceIn(LARGEST_SCAN, 32)
        if (prefix >= 31) return emptyList()
        val first = value and (-1 shl (32 - prefix))
        val last = first + (1 shl (32 - prefix)) - 1
        return (first + 1..<last)
            .filter { it != value }
            .sortedBy { if (it ushr 8 == value ushr 8) 0 else 1 }
            .map { "${it ushr 24}.${it ushr 16 and 0xFF}.${it ushr 8 and 0xFF}.${it and 0xFF}" }
    }

    private companion object {
        /** 1022 devices */
        const val LARGEST_SCAN = 22

        fun Inet4Address.toInt() = getAddress().fold(0) { result, byte -> result shl 8 or (byte.toInt() and 0xFF) }
    }
}
