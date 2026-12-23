package eu.kanade.tachiyomi.data.torrent.service

import android.app.Application
import aniyomi.core.common.torrent.ProxyMode
import aniyomi.core.common.torrent.TorrentPreferences
import aniyomi.core.common.torrent.TorrentServerApi
import aniyomi.core.common.torrent.TorrentServerUtils
import eu.kanade.tachiyomi.network.NetworkPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.aniyomi.AYMR
import uy.kohesive.injekt.injectLazy
import xyz.secozzi.torrserver.TorrServer
import java.io.IOException
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Starts the torrent server inside the app. The player keeps it alive with [TorrentServerService];
 * downloads already run in a foreground worker, and starting another foreground service isn't allowed
 * while the app is in the background.
 */
object TorrentServerController {

    private val context: Application by injectLazy()
    private val networkPreferences: NetworkPreferences by injectLazy()
    private val torrentPreferences: TorrentPreferences by injectLazy()
    private val torrentServerUtils: TorrentServerUtils by injectLazy()
    private val api: TorrentServerApi by injectLazy()

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val users = AtomicInteger()

    /** Guarded by [mutex]. */
    private var started = false

    /** Runs [block] with the server on, and leaves its torrents some time after the last use. */
    suspend fun <T> use(block: suspend () -> T): T {
        users.incrementAndGet()
        try {
            if (!ensureRunning()) throw IOException(context.stringResource(AYMR.strings.torrserver_disabled))
            return block()
        } finally {
            if (users.decrementAndGet() == 0) scope.launch { leaveTorrentsWhenUnused() }
        }
    }

    /**
     * Stops downloading and sharing torrents, unless something still needs them.
     *
     * The server itself is never stopped: TorrServer.stopServer() closes its database but leaves its
     * port open, so it can't be started again until the app restarts, fails every request until then,
     * and crashes the app when it's stopped again.
     */
    suspend fun leaveTorrentsWhenUnused(delay: Duration = LEAVE_DELAY) {
        delay(delay)
        mutex.withLock {
            if (users.get() != 0 || TorrentServerService.isRunning || api.echo() == "") return
            try {
                api.removeAllTorrents()
            } catch (e: IOException) {
                logcat(LogPriority.WARN, e) { "Failed to remove the torrents" }
            }
        }
    }

    /** @return whether the server is running. */
    suspend fun ensureRunning(): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (api.echo() != "") return@withLock true
            // Only slow to answer, a second one would break the first
            if (started) return@withLock TorrentServerService.wait(10)

            if (networkPreferences.verboseLogging().get()) {
                TorrServer.registerLogCallback()
            }
            val proxyMode = torrentPreferences.torrServerProxyMode().get()
            // Other apps with a torrent server use the same port by default, and only one can have it
            val preferredPort = torrentPreferences.torrServerPort().get()
            val port = TorrServer.startServer(
                port = if (isPortFree(preferredPort)) preferredPort else findFreePort(),
                path = context.filesDir.absolutePath,
                proxyMode = proxyMode.value,
                proxyUrl = if (proxyMode == ProxyMode.None) "" else torrentPreferences.torrServerProxyUrl().get(),
            )
            if (port == -1) return@withLock false

            started = true
            api.setPort(port)
            TorrentServerService.wait(10).also { answered ->
                if (answered) torrentServerUtils.setTrackersList()
            }
        }
    }

    private fun isPortFree(port: String): Boolean = try {
        ServerSocket(port.toInt()).close()
        true
    } catch (_: Exception) {
        false
    }

    private fun findFreePort(): String = ServerSocket(0).use { it.localPort.toString() }

    private val LEAVE_DELAY = 60.seconds
}
