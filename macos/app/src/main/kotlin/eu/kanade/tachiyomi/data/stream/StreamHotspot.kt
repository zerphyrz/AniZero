package eu.kanade.tachiyomi.data.stream

import android.content.Context
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Apps can't open a Wi-Fi network on a Mac, only the user can in the settings, so the screen doesn't
 * offer it. A phone or tablet can open one that the Mac joins.
 */
@Suppress("UNUSED_PARAMETER")
class StreamHotspot(context: Context) {

    sealed interface State {
        data object Off : State
        data object Starting : State
        data class On(val name: String, val password: String) : State
        data object Failed : State
    }

    private val _state = MutableStateFlow<State>(State.Off)
    val state = _state.asStateFlow()

    fun start() {
        _state.value = State.Failed
    }

    fun stop() {
        _state.value = State.Off
    }

    companion object {
        const val PERMISSION = ""
        const val IS_SUPPORTED = false

        fun isAllowed(context: Context) = true

        fun qrText(name: String, password: String) = "WIFI:T:WPA;S:$name;P:$password;;"

        fun qrCode(text: String): BitMatrix =
            QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
    }
}
