package eu.kanade.tachiyomi.data.torrent.service

import android.app.Application
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import aniyomi.core.common.torrent.TorrentServerApi
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.util.system.cancelNotification
import eu.kanade.tachiyomi.util.system.notificationBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.i18n.aniyomi.AYMR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class TorrentServerService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob())
    private var idleJob: Job? = null
    private val applicationContext = Injekt.get<Application>()

    override fun onBind(p0: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.let {
            if (it.action != null) {
                when (it.action) {
                    ACTION_START -> {
                        isRunning = true
                        startServer()
                        notification(applicationContext)
                        stopWhenUnused()
                        return START_STICKY
                    }
                    ACTION_STOP -> {
                        isRunning = false
                        stopServer()
                        return START_NOT_STICKY
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startServer() {
        serviceScope.launch {
            TorrentServerController.ensureRunning()
        }
    }

    /**
     * Nothing tells when another app is done with a video, and the server leaves torrents by itself when
     * they aren't read anymore. Without this, it kept the device busy until it was stopped by hand.
     */
    private fun stopWhenUnused() {
        idleJob?.cancel()
        idleJob = serviceScope.launch(Dispatchers.IO) {
            var idleChecks = 0
            while (idleChecks < IDLE_CHECKS) {
                delay(IDLE_CHECK_INTERVAL)
                val isUsed = players.get() > 0 ||
                    try {
                        api.hasActiveTorrents()
                    } catch (e: IOException) {
                        logcat(LogPriority.DEBUG, e) { "The torrent server doesn't answer" }
                        false
                    } catch (e: SerializationException) {
                        logcat(LogPriority.WARN, e) { "Unknown answer of the torrent server" }
                        true
                    }
                idleChecks = if (isUsed) 0 else idleChecks + 1
            }
            isRunning = false
            applicationContext.cancelNotification(Notifications.ID_TORRENT_SERVER)
            stopSelf()
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun stopServer() {
        serviceScope.launch {
            TorrentServerController.leaveTorrentsWhenUnused(Duration.ZERO)
            applicationContext.cancelNotification(Notifications.ID_TORRENT_SERVER)
            stopSelf()
        }
    }

    private fun notification(context: Context) {
        // fuck android 14
        val startAgainIntent = PendingIntent.getService(
            applicationContext,
            0,
            Intent(applicationContext, TorrentServerService::class.java).apply {
                action = ACTION_START
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val exitPendingIntent =
            PendingIntent.getService(
                applicationContext,
                0,
                Intent(applicationContext, TorrentServerService::class.java).apply {
                    action = ACTION_STOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        val builder = context.notificationBuilder(Notifications.CHANNEL_TORRENT_SERVER) {
            setSmallIcon(R.drawable.ic_ani)
            setContentText(stringResource(AYMR.strings.torrentserver_is_running))
            setContentTitle(stringResource(MR.strings.app_name))
            setAutoCancel(false)
            setOngoing(true)
            setDeleteIntent(startAgainIntent)
            setUsesChronometer(true)
            addAction(
                R.drawable.ic_close_24dp,
                "Stop",
                exitPendingIntent,
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                Notifications.ID_TORRENT_SERVER,
                builder.build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(Notifications.ID_TORRENT_SERVER, builder.build())
        }
    }

    companion object {
        const val ACTION_START = "start_torrent_server"
        const val ACTION_STOP = "stop_torrent_server"
        val applicationContext = Injekt.get<Application>()
        val api = Injekt.get<TorrentServerApi>()

        private const val IDLE_CHECKS = 4
        private val IDLE_CHECK_INTERVAL = 30.seconds

        /** The open players that show a torrent, which may be paused for long. */
        val players = AtomicInteger()

        /** Whether the server was started for the player, which then has to stay on. */
        @Volatile
        var isRunning = false
            private set

        suspend fun start() {
            try {
                val intent =
                    Intent(applicationContext, TorrentServerService::class.java).apply {
                        action = ACTION_START
                    }
                applicationContext.startService(intent)
                wait(10)
            } catch (e: Exception) {
                logcat(LogPriority.DEBUG, e) { "Failed to start torrent service" }
                e.printStackTrace()
            }
        }

        fun stop() {
            try {
                val intent =
                    Intent(applicationContext, TorrentServerService::class.java).apply {
                        action = ACTION_STOP
                    }
                applicationContext.startService(intent)
            } catch (e: Exception) {
                logcat(LogPriority.DEBUG, e) { "Failed to stop torrent service" }
                e.printStackTrace()
            }
        }

        suspend fun wait(timeout: Int = -1): Boolean {
            var count = 0
            if (timeout < 0) {
                count = -20
            }
            while (api.echo() == "") {
                delay(1.seconds)
                count++
                if (count > timeout) {
                    return false
                }
            }
            return true
        }
    }
}
