package app.anizero.mac

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.NetworkInterface
import kotlin.time.Duration.Companion.seconds

object MacNetwork {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val watchers = mutableMapOf<Any, (Boolean) -> Unit>()
    private var job: Job? = null

    /** True when a network other than the Mac itself is connected. */
    val isOnline: Boolean
        get() = runCatching {
            NetworkInterface.networkInterfaces().anyMatch { net ->
                net.isUp &&
                    !net.isLoopback &&
                    !net.isPointToPoint &&
                    net.inetAddresses().anyMatch { !it.isLinkLocalAddress && !it.isLoopbackAddress }
            }
        }.getOrDefault(true)

    @Synchronized
    fun watch(key: Any, onChange: (Boolean) -> Unit) {
        watchers[key] = onChange
        val online = isOnline
        onChange(online)
        if (job == null) job = scope.launch { check(online) }
    }

    @Synchronized
    fun unwatch(key: Any) {
        watchers -= key
        if (watchers.isEmpty()) {
            job?.cancel()
            job = null
        }
    }

    private suspend fun check(start: Boolean) {
        var last = start
        while (true) {
            delay(15.seconds)
            val online = isOnline
            if (online != last) {
                last = online
                synchronized(this) { watchers.values.toList() }.forEach { it(online) }
            }
        }
    }
}
