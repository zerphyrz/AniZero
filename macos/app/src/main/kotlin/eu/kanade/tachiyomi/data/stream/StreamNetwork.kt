package eu.kanade.tachiyomi.data.stream

import android.content.Context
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
import java.util.concurrent.TimeUnit

/** Connects to devices in the same network. A Mac finds the way to them itself. */
@Suppress("UNUSED_PARAMETER")
class StreamNetwork(context: Context) {

    val client: OkHttpClient = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** Whether something answers at [address]. */
    fun reach(address: StreamAddress, timeoutMs: Int): Reach = try {
        Socket(Proxy.NO_PROXY).use { it.connect(InetSocketAddress(address.host, address.port), timeoutMs) }
        Reach.OPEN
    } catch (e: ConnectException) {
        if (e.message.orEmpty().contains("refused", ignoreCase = true)) Reach.REFUSED else Reach.SILENT
    } catch (_: IOException) {
        Reach.SILENT
    }

    /** Like [reach] for many addresses in the same network as [own]. */
    fun prober(own: LocalAddress, timeoutMs: Int): (StreamAddress) -> Reach = { reach(it, timeoutMs) }

    enum class Reach {
        OPEN,

        /** The device is there, but nothing is shared. */
        REFUSED,

        /** The device isn't there, or the router keeps devices away from each other. */
        SILENT,
    }

    /** Sends [message] from [socket], or from a new one. */
    fun send(message: ByteArray, address: InetAddress, port: Int, socket: DatagramSocket? = null) {
        val packet = DatagramPacket(message, message.size, address, port)
        if (socket != null) {
            socket.send(packet)
        } else {
            openDatagramSocket(address).use { it.send(packet) }
        }
    }

    fun openDatagramSocket(address: InetAddress) = DatagramSocket().apply { broadcast = true }

    fun useFor(host: String) = Unit

    fun release() = Unit

    /** The routers of the networks. In a hotspot that's the device that opened it. */
    fun gateways(): List<String> = try {
        ProcessBuilder("/usr/sbin/netstat", "-rn", "-f", "inet").redirectErrorStream(true).start()
            .inputStream.bufferedReader().useLines { lines ->
                lines.map { it.split(Regex("""\s+""")) }
                    .filter { it.first() == "default" && it.size > 1 && IPV4.matches(it[1]) }
                    .map { it[1] }
                    .distinct()
                    .toList()
            }
    } catch (_: IOException) {
        emptyList()
    }

    companion object {
        private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")

        /** VPNs, virtual machines and what the devices of Apple use between each other. */
        private val OTHER_INTERFACES =
            listOf("lo", "utun", "awdl", "llw", "bridge", "gif", "stf", "ap", "anpi", "vmnet", "vnic", "docker")

        /** The addresses of this device others can reach, the Wi-Fi first. */
        fun addresses(): List<Inet4Address> = localAddresses().map { it.address }

        fun localAddresses(): List<LocalAddress> = try {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && OTHER_INTERFACES.none(it.name::startsWith) }
                .sortedBy { if (it.name == "en0") 0 else 1 }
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
