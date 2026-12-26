package eu.kanade.tachiyomi.data.stream

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat

/**
 * Opens a Wi-Fi network without internet that only exists for the devices around, for when there's no
 * other one or it keeps its devices apart. It needs no SIM card and uses no mobile data.
 */
class StreamHotspot(private val context: Context) {

    sealed interface State {
        data object Off : State
        data object Starting : State
        data class On(val name: String, val password: String) : State

        /** Some phones don't support it, or not while their usual hotspot is on. */
        data object Failed : State
    }

    private val _state = MutableStateFlow<State>(State.Off)
    val state = _state.asStateFlow()

    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null

    /** Raised for every start and stop, the answer to an earlier one doesn't count anymore. */
    private var attempt = 0

    // The permission was granted when the screen starts it, everything else is caught
    @SuppressLint("MissingPermission")
    @Synchronized
    fun start() {
        if (_state.value is State.Starting || _state.value is State.On) return
        _state.value = State.Starting
        val current = ++attempt
        val callback = object : WifiManager.LocalOnlyHotspotCallback() {
            override fun onStarted(newReservation: WifiManager.LocalOnlyHotspotReservation) {
                synchronized(this@StreamHotspot) {
                    if (current != attempt) {
                        newReservation.close()
                        return
                    }
                    reservation = newReservation
                    _state.value = newReservation.toState()
                }
            }

            override fun onStopped() = ended(current, State.Off)

            override fun onFailed(reason: Int) {
                logcat(LogPriority.WARN) { "Failed to open the hotspot: $reason" }
                ended(current, State.Failed)
            }
        }
        try {
            context.getSystemService<WifiManager>()!!
                .startLocalOnlyHotspot(callback, Handler(Looper.getMainLooper()))
        } catch (e: RuntimeException) {
            // No permission, location turned off on older versions, or it's already on for something else
            logcat(LogPriority.WARN, e) { "Failed to open the hotspot" }
            _state.value = State.Failed
        }
    }

    @Synchronized
    private fun ended(endedAttempt: Int, state: State) {
        if (endedAttempt != attempt) return
        reservation = null
        _state.value = state
    }

    @Synchronized
    fun stop() {
        attempt++
        reservation?.close()
        reservation = null
        _state.value = State.Off
    }

    @Suppress("DEPRECATION")
    private fun WifiManager.LocalOnlyHotspotReservation.toState(): State {
        val (name, password) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            softApConfiguration.ssid to softApConfiguration.passphrase
        } else {
            wifiConfiguration?.SSID to wifiConfiguration?.preSharedKey
        }
        return State.On(name.orEmpty().removeSurrounding("\""), password.orEmpty().removeSurrounding("\""))
    }

    companion object {
        val PERMISSION: String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }

        fun isAllowed(context: Context) =
            ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

        /** What cameras understand as a Wi-Fi network to connect to. */
        fun qrText(name: String, password: String): String {
            fun String.escape() = replace(Regex("""[\\;,:"]""")) { "\\${it.value}" }
            val type = if (password.isEmpty()) "nopass" else "WPA"
            return "WIFI:T:$type;S:${name.escape()};P:${password.escape()};;"
        }

        fun qrCode(text: String): BitMatrix =
            QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
    }
}
