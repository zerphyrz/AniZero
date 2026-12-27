@file:JvmName("MacPointerInteropKt")

package androidx.compose.ui.input.pointer

import android.view.MotionEvent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed

/** Tells when the mouse is pressed and released. */
fun Modifier.pointerInteropFilter(onTouchEvent: (MotionEvent) -> Boolean): Modifier = composed {
    val callback by rememberUpdatedState(onTouchEvent)
    Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false).consume()
            callback(MotionEvent(MotionEvent.ACTION_DOWN))
            try {
                val up = waitForUpOrCancellation()
                callback(MotionEvent(if (up != null) MotionEvent.ACTION_UP else MotionEvent.ACTION_CANCEL))
            } catch (e: Exception) {
                callback(MotionEvent(MotionEvent.ACTION_CANCEL))
                throw e
            }
        }
    }
}
