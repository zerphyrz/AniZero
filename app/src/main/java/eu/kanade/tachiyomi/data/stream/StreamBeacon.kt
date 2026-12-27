package eu.kanade.tachiyomi.data.stream

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration.Companion.seconds

/**
 * Small messages to everyone in the network, so devices find each other right away. Devices that share
 * say so every few seconds and when they're asked, the others ask. Either direction is enough.
 */
class StreamBeacon(private val network: StreamNetwork) {

    /** Runs until it's cancelled, on the device that shares at [port]. */
    fun share(scope: CoroutineScope, port: Int) {
        val answer = "$ANSWER$port".toByteArray()
        scope.launch(Dispatchers.IO) {
            listen(ASK_PORT) { packet ->
                if (packet.text() == QUESTION) sendSafely(answer, packet.address, packet.port)
            }
        }
        scope.launch(Dispatchers.IO) {
            while (true) {
                broadcast(answer, ANSWER_PORT)
                delay(SHARE_INTERVAL)
            }
        }
    }

    /** The addresses of the devices that share, whenever they say so. */
    fun find(): Flow<StreamAddress> = callbackFlow {
        fun onAnswer(packet: DatagramPacket) {
            val port = parsePort(packet.text()) ?: return
            packet.address.hostAddress?.let { trySend(StreamAddress(it, port)) }
        }
        launch(Dispatchers.IO) { listen(ANSWER_PORT, ::onAnswer) }
        launch(Dispatchers.IO) {
            while (true) {
                StreamNetwork.localAddresses().forEach { own ->
                    launch { ask(own, ::onAnswer) }
                }
                delay(INTERVAL)
            }
        }
        awaitClose()
    }

    private fun ask(own: LocalAddress, onAnswer: (DatagramPacket) -> Unit) {
        val target = own.broadcast ?: return
        try {
            network.openDatagramSocket(target).use { socket ->
                network.send(QUESTION.toByteArray(), target, ASK_PORT, socket)
                socket.receiveFor(ANSWER_TIME_MS, onAnswer)
            }
        } catch (e: IOException) {
            logcat(LogPriority.DEBUG, e) { "Failed to ask for devices" }
        }
    }

    private fun broadcast(message: ByteArray, port: Int) {
        StreamNetwork.localAddresses().mapNotNull { it.broadcast }.distinct().forEach {
            sendSafely(message, it, port)
        }
    }

    private fun sendSafely(message: ByteArray, address: InetAddress, port: Int) {
        try {
            network.send(message, address, port)
        } catch (e: IOException) {
            // The network may just be gone
            logcat(LogPriority.DEBUG, e) { "Failed to send a message to the network" }
        }
    }

    private suspend fun listen(port: Int, onPacket: (DatagramPacket) -> Unit) {
        while (true) {
            try {
                DatagramSocket(null).use { socket ->
                    // The same device can share and look for others
                    socket.reuseAddress = true
                    socket.broadcast = true
                    socket.bind(InetSocketAddress(port))
                    while (coroutineContext.isActive) socket.receiveFor(LISTEN_TIME_MS, onPacket)
                }
            } catch (e: IOException) {
                logcat(LogPriority.WARN, e) { "Failed to listen for devices" }
            }
            delay(INTERVAL)
        }
    }

    private fun DatagramSocket.receiveFor(durationMs: Long, onPacket: (DatagramPacket) -> Unit) {
        val end = System.nanoTime() + durationMs * 1_000_000
        while (true) {
            val left = (end - System.nanoTime()) / 1_000_000
            if (left <= 0) return
            soTimeout = left.toInt().coerceAtLeast(1)
            val packet = DatagramPacket(ByteArray(MAX_LENGTH), MAX_LENGTH)
            try {
                receive(packet)
            } catch (_: SocketTimeoutException) {
                return
            }
            onPacket(packet)
        }
    }

    companion object {
        private const val QUESTION = "AniZero?"
        private const val ANSWER = "AniZero:"
        private const val ASK_PORT = STREAM_PORT
        private const val ANSWER_PORT = STREAM_PORT + 1
        private const val MAX_LENGTH = 32
        private const val LISTEN_TIME_MS = 1000L
        private const val ANSWER_TIME_MS = 2000L
        private val INTERVAL = 4.seconds

        // Questions are answered right away, this is for networks that don't let them through
        private val SHARE_INTERVAL = 10.seconds

        private fun DatagramPacket.text() = String(data, offset, length)

        internal fun parsePort(answer: String): Int? =
            answer.takeIf { it.startsWith(ANSWER) }?.removePrefix(ANSWER)?.toIntOrNull()?.takeIf { it in 1..65535 }
    }
}
