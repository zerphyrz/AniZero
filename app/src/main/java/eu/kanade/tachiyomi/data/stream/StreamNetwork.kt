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
                (endpoint as? InetSocketAddress)?.address?.let { networkOf(it) }?.let {
                    try {
                        it.bindSocket(this)
                    } catch (e: IOException) {
                        // Not allowed with some VPNs, which may let it through
                        logcat(LogPriority.WARN, e) { "Failed to choose the network" }
                    }
                }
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
        fun addresses(): List<Inet4Address> = try {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && OTHER_INTERFACES.none(it.name::startsWith) }
                .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
                .flatMap { it.inetAddresses.asSequence() }
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress }
                .toList()
        } catch (e: IOException) {
            logcat(LogPriority.WARN, e) { "Failed to get the addresses" }
            emptyList()
        }
    }
}
