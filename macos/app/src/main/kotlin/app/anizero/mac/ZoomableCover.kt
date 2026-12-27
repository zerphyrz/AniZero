package app.anizero.mac

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import kotlin.math.exp

/** A cover in its full size, that can be zoomed with the wheel or a double click. */
@Composable
fun ZoomableCover(request: ImageRequest, contentPadding: PaddingValues, onClick: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    fun change(factor: Float, move: Offset, width: Int, height: Int) {
        scale = (scale * factor).coerceIn(1f, 5f)
        val x = width * (scale - 1) / 2
        val y = height * (scale - 1) / 2
        offset = (offset * factor + move).let { Offset(it.x.coerceIn(-x, x), it.y.coerceIn(-y, y)) }
    }

    Image(
        painter = rememberAsyncImagePainter(request),
        contentDescription = null,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type != PointerEventType.Scroll) continue
                        val delta = event.changes.first().scrollDelta
                        event.changes.first().consume()
                        change(exp(-delta.y * 0.1f), Offset.Zero, size.width, size.height)
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onClick() },
                    onDoubleTap = { change(if (scale > 1f) 1 / scale else 2f, Offset.Zero, size.width, size.height) },
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ -> change(zoom, pan, size.width, size.height) }
            }
            .padding(contentPadding)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}
