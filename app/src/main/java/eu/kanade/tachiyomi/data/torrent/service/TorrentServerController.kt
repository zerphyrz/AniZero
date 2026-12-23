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
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.aniyomi.AYMR
import uy.kohesive.injekt.injectLazy
import xyz.secozzi.torrserver.TorrServer
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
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

    /** Runs [block] with the server on, and turns it off some time after the last use. */
    suspend fun <T> use(block: suspend () -> T): T {
        users.incrementAndGet()
        try {
            if (!ensureRunning()) throw IOException(context.stringResource(AYMR.strings.torrserver_disabled))
            return block()
        } finally {
            if (users.decrementAndGet() == 0) scope.launch { stopWhenUnused() }
        }
    }

    private suspend fun stopWhenUnused() {
        delay(STOP_DELAY)
        mutex.withLock {
            if (users.get() == 0 && !TorrentServerService.isRunning && api.echo() != "") TorrServer.stopServer()
        }
    }

    /** @return whether the server is running. */
    suspend fun ensureRunning(): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (api.echo() != "") return@withLock true

            if (networkPreferences.verboseLogging().get()) {
                TorrServer.registerLogCallback()
            }
            val proxyMode = torrentPreferences.torrServerProxyMode().get()
            val port = TorrServer.startServer(
                port = torrentPreferences.torrServerPort().get(),
                path = context.filesDir.absolutePath,
                proxyMode = proxyMode.value,
                proxyUrl = if (proxyMode == ProxyMode.None) "" else torrentPreferences.torrServerProxyUrl().get(),
            )
            if (port == -1) return@withLock false

            api.setPort(port)
            TorrentServerService.wait(10).also { started ->
                if (started) torrentServerUtils.setTrackersList()
            }
        }
    }

    private val STOP_DELAY = 60.seconds
}
