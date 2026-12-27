package eu.kanade.tachiyomi.ui.reader.viewer

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.skia.CubicResampler
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import kotlin.math.abs
import kotlin.math.exp

/** Smooth in every size, small text on a page that's much larger than the window stays readable. */
fun DrawScope.drawPage(image: Image, x: Float, y: Float, width: Float, height: Float) {
    if (image.isClosed) return
    val sampling = if (width < image.width) {
        FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)
    } else {
        CubicResampler(1 / 3f, 1 / 3f)
    }
    drawContext.canvas.nativeCanvas.drawImageRect(
        image = image,
        src = Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
        dst = Rect.makeXYWH(x, y, width, height),
        samplingMode = sampling,
        paint = null,
        strict = true,
    )
}

/** The images to draw, which change with an animation. */
@Composable
fun animated(page: PageImage): State<List<Image>> {
    val animation = page.animation ?: return remember(page) { mutableStateOf(page.images) }
    return produceState(page.images, page) {
        var last: Image? = null
        try {
            var index = 0
            while (true) {
                delay(animation.duration(index).toLong())
                index = (index + 1) % animation.frames
                val frame = withContext(Dispatchers.Default) { animation.frame(index) }
                value = listOf(frame)
                last?.close()
                last = frame
            }
        } finally {
            last?.close()
        }
    }
}

/** Clicks, double clicks, and long or right clicks for the menu of the page. */
fun Modifier.pageClicks(
    key: Any,
    onClick: (position: Offset) -> Unit,
    onDoubleClick: ((position: Offset) -> Unit)?,
    onLongClick: (position: Offset) -> Unit,
): Modifier = pointerInput(key, onDoubleClick == null) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                event.changes.forEach { it.consume() }
                onLongClick(event.changes.first().position)
            }
        }
    }
}.pointerInput(key, onDoubleClick == null) {
    detectTapGestures(onTap = onClick, onDoubleTap = onDoubleClick, onLongPress = onLongClick)
}

/**
 * Turns pages with the wheel of the mouse or two fingers on the trackpad, once for each swipe. A page
 * that's larger than the window moves first.
 */
fun Modifier.turnsPages(
    pan: (Offset) -> Boolean,
    zoom: (factor: Float, focus: Offset) -> Unit,
    turn: (change: Int, isSideways: Boolean) -> Unit,
): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        var last = 0L
        var collected = Offset.Zero
        var isTurned = false
        var isPanned = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type != PointerEventType.Scroll) continue
            val change = event.changes.first()
            val delta = change.scrollDelta
            change.consume()
            if (event.keyboardModifiers.isMetaPressed || event.keyboardModifiers.isCtrlPressed) {
                zoom(exp(-delta.y * 0.1f), change.position)
                continue
            }
            // Fingers are still moving, or the trackpad still rolls out
            val isSame = change.uptimeMillis - last < PAUSE
            last = change.uptimeMillis
            // The wheel of a mouse has steps, each one is meant
            val isStep = delta.x % 1 == 0f && delta.y % 1 == 0f
            if (!isSame || isStep) {
                collected = Offset.Zero
                isTurned = false
                isPanned = false
            }
            if (isTurned) continue
            if (pan(-delta * PAN_DISTANCE)) {
                isPanned = true
                continue
            }
            // Reaching the edge doesn't turn the page yet
            if (isPanned) continue
            collected += delta
            val isSideways = abs(collected.x) > abs(collected.y)
            val distance = if (isSideways) collected.x else collected.y
            if (abs(distance) >= 1) {
                turn(if (distance > 0) 1 else -1, isSideways)
                isTurned = true
            }
        }
    }
}

private const val PAUSE = 150L
private const val PAN_DISTANCE = 40f

/** Zooms with the wheel while the Command or Control key is held, and moves to the side with two fingers. */
fun Modifier.zooms(zoom: (factor: Float, focus: Offset) -> Unit, pan: (Float) -> Unit): Modifier =
    pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll) continue
                val change = event.changes.first()
                val delta = change.scrollDelta
                if (event.keyboardModifiers.isMetaPressed || event.keyboardModifiers.isCtrlPressed) {
                    change.consume()
                    zoom(exp(-delta.y * 0.1f), change.position)
                } else if (abs(delta.x) > abs(delta.y)) {
                    change.consume()
                    pan(-delta.x * PAN_DISTANCE)
                }
            }
        }
    }
