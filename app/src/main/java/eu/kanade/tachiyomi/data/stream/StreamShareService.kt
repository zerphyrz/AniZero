package eu.kanade.tachiyomi.data.stream

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.util.system.notificationBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.i18n.aniyomi.AYMR
import uy.kohesive.injekt.injectLazy
import java.io.IOException
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Shares the anime of this device while it runs, see [StreamServer]. */
class StreamShareService : Service() {

    data class State(
        val isOn: Boolean = false,
        val hasFailed: Boolean = false,
        val pin: String = "",
        val addresses: List<String> = emptyList(),
        val library: StreamLibrary.State = StreamLibrary.State(),
        val hotspot: StreamHotspot.State = StreamHotspot.State.Off,
    )

    private val preferences: StreamPreferences by injectLazy()
    private val network: StreamNetwork by injectLazy()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val hotspot by lazy { StreamHotspot(applicationContext) }
    private val announcer by lazy { StreamAnnouncer(applicationContext) }
    private val library by lazy { StreamLibrary(applicationContext, scope) }
    private val access by lazy { preferences.access() }
    private val usage = StreamUsage(SLEEP_AFTER, SystemClock::elapsedRealtime, ::keepAwake)
    private var server: StreamServer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    @Volatile
    private var isDestroyed = false

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(
                this,
                Notifications.ID_STREAM_SHARE,
                notification(),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                } else {
                    0
                },
            )
        } catch (e: RuntimeException) {
            logcat(LogPriority.ERROR, e) { "Failed to share in the background" }
            _state.value = State(hasFailed = true)
            stopSelf()
            return START_NOT_STICKY
        }
        if (server == null && !share()) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_START_HOTSPOT -> hotspot.start()
            ACTION_STOP_HOTSPOT -> hotspot.stop()
            ACTION_NEW_PIN -> {
                val pin = access.newPin()
                _state.update { it.copy(pin = pin) }
            }
        }
        return START_STICKY
    }

    private fun share(): Boolean {
        val texts = StreamWebPages.Texts(
            enterPin = stringResource(AYMR.strings.stream_enter_pin),
            open = stringResource(AYMR.strings.stream_connect),
            wrongPin = stringResource(AYMR.strings.stream_wrong_pin),
            locked = stringResource(AYMR.strings.stream_pin_locked),
            empty = stringResource(AYMR.strings.stream_nothing_shared),
            playlist = stringResource(AYMR.strings.stream_web_playlist),
            playerHint = stringResource(AYMR.strings.stream_web_hint),
            back = stringResource(MR.strings.action_bar_up_description),
        )
        val info = StreamInfo(preferences.ownId, preferences.ownName, STREAM_APP)
        // Another app may have the usual one
        val started = (STREAM_PORT..STREAM_PORT + 9).firstNotNullOfOrNull { port ->
            val candidate = StreamServer(port, { info }, access, library, texts, usage::touch)
            try {
                candidate.start(SOCKET_TIMEOUT, true)
                candidate
            } catch (e: IOException) {
                logcat(LogPriority.WARN, e) { "Failed to share at port $port" }
                null
            }
        }
        if (started == null) {
            _state.value = State(hasFailed = true)
            return false
        }
        server = started

        usage.touch()

        _state.value = State(isOn = true, pin = access.pin())
        library.state.onEach { library -> _state.update { it.copy(library = library) } }.launchIn(scope)
        hotspot.state.onEach { hotspot -> _state.update { it.copy(hotspot = hotspot) } }.launchIn(scope)
        preferences.folders().changes().drop(1).onEach { library.refresh(restart = true) }.launchIn(scope)
        library.refresh()
        StreamBeacon(network).share(scope, started.listeningPort) { usage.isAwake }

        scope.launch {
            var announced: List<String>? = null
            while (true) {
                val addresses = StreamNetwork.addresses().mapNotNull { it.hostAddress }
                if (addresses != announced) {
                    announced = addresses
                    announcer.start(info.name, started.listeningPort, addresses)
                    _state.update { state ->
                        state.copy(addresses = addresses.map { "http://$it:${started.listeningPort}" })
                    }
                }
                val isAlwaysOn = preferences.alwaysOn().get()
                usage.check(
                    canSleep = isAlwaysOn &&
                        !preferences.stayAwake().get() &&
                        !library.state.value.isScanning &&
                        hotspot.state.value !is StreamHotspot.State.On &&
                        hotspot.state.value != StreamHotspot.State.Starting,
                )
                val idleTime = System.currentTimeMillis() - started.lastUsed
                if (!isAlwaysOn && idleTime > IDLE_TIMEOUT.inWholeMilliseconds) {
                    // It was forgotten, and keeps the device awake
                    stopSelf()
                    return@launch
                }
                delay(ADDRESS_INTERVAL)
            }
        }
        scope.launch {
            // An SD card isn't there right after the device was started
            delay(SECOND_SCAN)
            library.refresh()
        }
        return true
    }

    /** The processor and the Wi-Fi go to sleep with the screen otherwise, and the video stops. */
    @SuppressLint("WakelockTimeout")
    @Synchronized
    private fun keepAwake(isAwake: Boolean) {
        if (!isAwake || isDestroyed) {
            wakeLock?.takeIf { it.isHeld }?.release()
            wifiLock?.takeIf { it.isHeld }?.release()
            multicastLock?.takeIf { it.isHeld }?.release()
            return
        }
        val wifiManager = applicationContext.getSystemService<WifiManager>()
        val wakeLock = wakeLock ?: getSystemService<PowerManager>()
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AniZero:share")
            ?.also { wakeLock = it }
        wakeLock?.takeUnless { it.isHeld }?.acquire()
        @Suppress("DEPRECATION")
        val wifiLock = wifiLock ?: wifiManager
            ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "AniZero:share")
            ?.also { wifiLock = it }
        wifiLock?.takeUnless { it.isHeld }?.acquire()
        // Questions of devices that look for this one are dropped without it on many devices
        val multicastLock = multicastLock ?: wifiManager
            ?.createMulticastLock("AniZero:share")
            ?.also { multicastLock = it }
        multicastLock?.takeUnless { it.isHeld }?.acquire()
    }

    private fun notification() = notificationBuilder(Notifications.CHANNEL_STREAM_SHARE) {
        setSmallIcon(R.drawable.ic_ani)
        setContentTitle(stringResource(AYMR.strings.stream_sharing))
        setContentText(stringResource(AYMR.strings.stream_sharing_summary))
        setOngoing(true)
        setShowWhen(false)
        setContentIntent(
            PendingIntent.getActivity(
                this@StreamShareService,
                0,
                Intent(this@StreamShareService, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        addAction(
            R.drawable.ic_close_24dp,
            stringResource(AYMR.strings.stream_stop),
            PendingIntent.getService(
                this@StreamShareService,
                0,
                intent(this@StreamShareService, ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE,
            ),
        )
    }.build()

    override fun onDestroy() {
        scope.cancel()
        hotspot.stop()
        announcer.stop()
        server?.stop()
        server = null
        // A request that is still being answered must not turn it on again
        isDestroyed = true
        keepAwake(false)
        _state.update { State(hasFailed = it.hasFailed) }
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START = "start_stream_share"
        private const val ACTION_STOP = "stop_stream_share"
        private const val ACTION_START_HOTSPOT = "start_stream_hotspot"
        private const val ACTION_STOP_HOTSPOT = "stop_stream_hotspot"
        private const val ACTION_NEW_PIN = "new_stream_pin"

        private const val SOCKET_TIMEOUT = 30_000
        private val ADDRESS_INTERVAL = 4.seconds
        private val IDLE_TIMEOUT = 3.hours
        private val SLEEP_AFTER = 5.minutes
        private val SECOND_SCAN = 1.minutes

        private val _state = MutableStateFlow(State())
        val state = _state.asStateFlow()

        fun start(context: Context) = send(context, ACTION_START)

        fun startHotspot(context: Context) = send(context, ACTION_START_HOTSPOT)

        fun stopHotspot(context: Context) {
            if (state.value.isOn) send(context, ACTION_STOP_HOTSPOT)
        }

        fun newPin(context: Context) {
            if (state.value.isOn) send(context, ACTION_NEW_PIN)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, StreamShareService::class.java))
        }

        private fun send(context: Context, action: String) {
            try {
                ContextCompat.startForegroundService(context, intent(context, action))
            } catch (e: RuntimeException) {
                logcat(LogPriority.ERROR, e) { "Failed to start sharing" }
                _state.value = State(hasFailed = true)
            }
        }

        private fun intent(context: Context, action: String) =
            Intent(context, StreamShareService::class.java).setAction(action)
    }
}
