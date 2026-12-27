package eu.kanade.tachiyomi.data.stream

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.getSystemService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.net.Inet4Address
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

data class FoundStreamDevice(val info: StreamInfo, val address: StreamAddress)

/**
 * Finds the devices that share their anime. They announce themselves in two ways, but many routers and
 * phones don't pass that on, so the ones that were used before, the router (the device itself in a hotspot)
 * and then every address of the network are asked as well.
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
        val lock = Mutex()
        val known = mutableMapOf<StreamAddress, FoundStreamDevice>()
        val misses = mutableMapOf<StreamAddress, Int>()

        suspend fun show() {
            // Not by its ID, a device that got the app data of this one has the same
            val own = StreamNetwork.addresses().map { it.hostAddress } + "127.0.0.1"
            send(known.values.filter { it.address.host !in own }.distinctBy { it.info.id })
        }

        suspend fun probe(address: StreamAddress) {
            val info = client.info(address)
            lock.withLock {
                if (info != null) {
                    misses.remove(address)
                    known[address] = FoundStreamDevice(info, address)
                    // The others may take longer
                    show()
                } else if (address in known) {
                    // One lost answer doesn't mean that it's gone
                    misses[address] = (misses[address] ?: 0) + 1
                    if (misses.getValue(address) >= MAX_MISSES) known.remove(address)
                }
            }
        }

        fun add(address: StreamAddress) {
            if (candidates.add(address)) launch { probe(address) }
        }
        launch { StreamBeacon(network).find().collect(::add) }
        launch {
            // What was started in one network doesn't find anything in the next one
            networkChanges().collectLatest {
                coroutineScope {
                    launch { announced().collect(::add) }
                    delay(SCAN_DELAY)
                    var pause = SCAN_INTERVAL
                    while (true) {
                        scan(::add)
                        delay(pause)
                        pause = (pause * 2).coerceAtMost(MAX_SCAN_INTERVAL)
                    }
                }
            }
        }
        while (true) {
            candidates += preferences.devices().get().map { StreamAddress(it.host, it.port) }
            candidates += network.gateways().map { StreamAddress(it, STREAM_PORT) }
            coroutineScope { candidates.toList().forEach { launch { probe(it) } } }
            lock.withLock { show() }
            delay(PROBE_INTERVAL)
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

    private fun networkChanges() = flow {
        while (true) {
            emit(StreamNetwork.localAddresses())
            delay(NETWORK_INTERVAL)
        }
    }.distinctUntilChanged()

    /** Looks for devices in the same networks that have something at the port of the app. */
    private suspend fun scan(onFound: (StreamAddress) -> Unit) = coroutineScope {
        StreamNetwork.localAddresses().forEach { own ->
            val probe = network.prober(own, SCAN_TIMEOUT_MS)
            own.neighbors().forEach { host ->
                launch(scanDispatcher) {
                    val address = StreamAddress(host, STREAM_PORT)
                    if (probe(address) == StreamNetwork.Reach.OPEN) onFound(address)
                }
            }
        }
    }

    /** Most of them only wait. */
    private val scanDispatcher = Dispatchers.IO.limitedParallelism(MAX_CONNECTIONS)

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
                val result = Channel<List<StreamAddress>>(1)
                try {
                    nsdManager?.resolveService(
                        service,
                        object : NsdManager.ResolveListener {
                            override fun onResolveFailed(service: NsdServiceInfo, error: Int) {
                                result.trySend(emptyList())
                            }
                            override fun onServiceResolved(service: NsdServiceInfo) {
                                result.trySend(service.ipv4Hosts().map { StreamAddress(it, service.port) })
                            }
                        },
                    )
                } catch (e: RuntimeException) {
                    logcat(LogPriority.WARN, e) { "Failed to get the address of a device" }
                    continue
                }
                withTimeoutOrNull(RESOLVE_TIMEOUT) { result.receive() }?.forEach { send(it) }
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

    /** Android often only gives the IPv6 address, which can't be used without more information. */
    @Suppress("DEPRECATION")
    private fun NsdServiceInfo.ipv4Hosts(): List<String> {
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            hostAddresses
        } else {
            listOfNotNull(host)
        }
        val announced = attributes[StreamAnnouncer.ADDRESSES]?.let(::String).orEmpty().split(',')
        return (resolved.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress } + announced)
            .filter { IPV4.matches(it) }
            .distinct()
    }

    private companion object {
        val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")
        val NETWORK_INTERVAL = 3.seconds
        val SCAN_DELAY = 1.seconds
        val SCAN_INTERVAL = 30.seconds
        val MAX_SCAN_INTERVAL = 4.minutes
        val PROBE_INTERVAL = 5.seconds
        val RESOLVE_TIMEOUT = 5.seconds
        val LOCATE_TIMEOUT = 15.seconds
        const val LOCATE_PAUSE = 30_000L
        const val MAX_MISSES = 2
        const val MAX_CONNECTIONS = 96

        /** Enough for devices whose Wi-Fi sleeps between messages. */
        const val SCAN_TIMEOUT_MS = 2000
    }
}

/** Tells the others in the network that this device shares something. */
class StreamAnnouncer(context: Context) {

    private val nsdManager = context.getSystemService<NsdManager>()
    private var listener: NsdManager.RegistrationListener? = null

    fun start(name: String, port: Int, addresses: List<String>) {
        stop()
        val service = NsdServiceInfo().apply {
            serviceName = "AniZero $name".take(MAX_NAME_LENGTH)
            serviceType = TYPE
            setPort(port)
            setAttribute(ADDRESSES, addresses.take(MAX_ADDRESSES).joinToString(","))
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
        const val ADDRESSES = "ip"
        private const val MAX_ADDRESSES = 5
        private const val MAX_NAME_LENGTH = 40
    }
}
