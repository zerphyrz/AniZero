package eu.kanade.tachiyomi.data.stream

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import androidx.core.content.getSystemService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

data class FoundStreamDevice(val info: StreamInfo, val address: StreamAddress)

/**
 * Finds the devices that share their anime. They announce themselves, but many routers and phones don't
 * pass that on, so the ones that were used before, the router (the device itself in a hotspot) and then
 * every address of the network are asked as well.
 */
class StreamDiscovery(
    private val context: Context,
    private val network: StreamNetwork,
    private val client: StreamClient,
    private val preferences: StreamPreferences,
) {

    /** Emits all that can be reached, again and again. */
    fun devices(): Flow<List<FoundStreamDevice>> = channelFlow {
        val candidates = ConcurrentHashMap.newKeySet<StreamAddress>()
        val wake = Channel<Unit>(Channel.CONFLATED)
        launch {
            announced().collect {
                if (candidates.add(it)) wake.trySend(Unit)
            }
        }
        launch {
            delay(SCAN_DELAY)
            while (true) {
                candidates.addAll(scan())
                wake.trySend(Unit)
                delay(SCAN_INTERVAL)
            }
        }
        val misses = mutableMapOf<StreamAddress, Int>()
        var known = emptyMap<StreamAddress, FoundStreamDevice>()
        while (true) {
            candidates += preferences.devices().get().map { StreamAddress(it.host, it.port) }
            candidates += network.gateways().map { StreamAddress(it, STREAM_PORT) }
            val found = probe(candidates.toList()).associateBy { it.address }
            // One lost answer doesn't mean that it's gone
            known.keys.forEach { misses[it] = if (it in found) 0 else (misses[it] ?: 0) + 1 }
            known = known.filterKeys { (misses[it] ?: 0) < MAX_MISSES } + found
            send(known.values.filter { it.info.id != preferences.ownId }.distinctBy { it.info.id })
            withTimeoutOrNull(PROBE_INTERVAL) { wake.receive() }
        }
    }.flowOn(Dispatchers.IO)

    private val locateLock = Mutex()
    private val failedLocates = ConcurrentHashMap<String, Long>()

    /** Finds a device again whose address changed, and saves the new one. */
    suspend fun locate(id: String): StreamAddress? = locateLock.withLock {
        // Not for every one of its anime when it's off
        val lastFailure = failedLocates[id]
        if (lastFailure != null && System.currentTimeMillis() - lastFailure < LOCATE_PAUSE) return null
        val found = withTimeoutOrNull(LOCATE_TIMEOUT) {
            devices().mapNotNull { devices -> devices.find { it.info.id == id } }.firstOrNull()
        }
        if (found == null) {
            failedLocates[id] = System.currentTimeMillis()
            return null
        }
        failedLocates.remove(id)
        preferences.updateAddress(id, found.address.host, found.address.port)
        found.address
    }

    fun forgetFailure(id: String) {
        failedLocates.remove(id)
    }

    private suspend fun probe(addresses: List<StreamAddress>): List<FoundStreamDevice> = coroutineScope {
        addresses.map { address ->
            async { client.info(address)?.let { FoundStreamDevice(it, address) } }
        }.awaitAll().filterNotNull()
    }

    /** @return the devices in the networks this one is in that have something at the port of the app. */
    private suspend fun scan(): List<StreamAddress> = coroutineScope {
        val limit = Semaphore(MAX_CONNECTIONS)
        StreamNetwork.addresses()
            .flatMap { own ->
                val prefix = own.hostAddress!!.substringBeforeLast('.')
                (1..254).map { "$prefix.$it" }.filter { it != own.hostAddress }
            }
            .distinct()
            .map { host ->
                async {
                    limit.withPermit { StreamAddress(host, STREAM_PORT).takeIf { isOpen(host) } }
                }
            }
            .awaitAll()
            .filterNotNull()
    }

    private fun isOpen(host: String): Boolean = try {
        network.client.socketFactory.createSocket().use {
            it.connect(InetSocketAddress(host, STREAM_PORT), SCAN_TIMEOUT_MS)
        }
        true
    } catch (_: IOException) {
        false
    }

    /** The addresses of devices that announce themselves with [StreamAnnouncer]. */
    @Suppress("DEPRECATION")
    private fun announced(): Flow<StreamAddress> = callbackFlow {
        val nsdManager = context.getSystemService<NsdManager>()
        // The messages are dropped without this on many devices
        val lock = context.getSystemService<WifiManager>()?.createMulticastLock("AniZero:discovery")
        val services = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(service: NsdServiceInfo) {
                services.trySend(service)
            }
            override fun onServiceLost(service: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) {
                logcat(LogPriority.WARN) { "Failed to look for devices: $error" }
            }
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
        }
        try {
            lock?.acquire()
            nsdManager?.discoverServices(StreamAnnouncer.TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: RuntimeException) {
            logcat(LogPriority.WARN, e) { "Failed to look for devices" }
        }
        launch {
            // Only one can be asked for its address at a time
            for (service in services) {
                val result = Channel<StreamAddress?>(1)
                try {
                    nsdManager?.resolveService(
                        service,
                        object : NsdManager.ResolveListener {
                            override fun onResolveFailed(service: NsdServiceInfo, error: Int) {
                                result.trySend(null)
                            }
                            override fun onServiceResolved(service: NsdServiceInfo) {
                                val host = service.host?.hostAddress?.takeIf { ':' !in it }
                                result.trySend(host?.let { StreamAddress(it, service.port) })
                            }
                        },
                    )
                } catch (e: RuntimeException) {
                    logcat(LogPriority.WARN, e) { "Failed to get the address of a device" }
                    continue
                }
                withTimeoutOrNull(RESOLVE_TIMEOUT) { result.receive() }?.let { send(it) }
            }
        }
        awaitClose {
            try {
                nsdManager?.stopServiceDiscovery(listener)
            } catch (_: RuntimeException) {
                // Wasn't started
            }
            if (lock?.isHeld == true) lock.release()
        }
    }

    private companion object {
        val SCAN_DELAY = 2.seconds
        val SCAN_INTERVAL = 25.seconds
        val PROBE_INTERVAL = 5.seconds
        val RESOLVE_TIMEOUT = 5.seconds
        val LOCATE_TIMEOUT = 12.seconds
        const val LOCATE_PAUSE = 30_000L
        const val MAX_MISSES = 2
        const val MAX_CONNECTIONS = 48
        const val SCAN_TIMEOUT_MS = 500
    }
}

/** Tells the others in the network that this device shares something. */
class StreamAnnouncer(context: Context) {

    private val nsdManager = context.getSystemService<NsdManager>()
    private var listener: NsdManager.RegistrationListener? = null

    fun start(name: String, port: Int) {
        stop()
        val service = NsdServiceInfo().apply {
            serviceName = "AniZero $name".take(MAX_NAME_LENGTH)
            serviceType = TYPE
            setPort(port)
        }
        val newListener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(service: NsdServiceInfo) = Unit
            override fun onServiceUnregistered(service: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(service: NsdServiceInfo, error: Int) {
                logcat(LogPriority.WARN) { "Failed to announce this device: $error" }
            }
            override fun onUnregistrationFailed(service: NsdServiceInfo, error: Int) = Unit
        }
        try {
            nsdManager?.registerService(service, NsdManager.PROTOCOL_DNS_SD, newListener)
            listener = newListener
        } catch (e: RuntimeException) {
            logcat(LogPriority.WARN, e) { "Failed to announce this device" }
        }
    }

    fun stop() {
        try {
            listener?.let { nsdManager?.unregisterService(it) }
        } catch (_: RuntimeException) {
            // Wasn't registered
        }
        listener = null
    }

    companion object {
        const val TYPE = "_anizero._tcp"
        private const val MAX_NAME_LENGTH = 40
    }
}
