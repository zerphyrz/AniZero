package eu.kanade.tachiyomi.ui.reader.viewer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Where a page is in the window, and how large. */
class PageZoom {
    var scale by mutableFloatStateOf(1f)
        private set
    var x by mutableFloatStateOf(0f)
        private set
    var y by mutableFloatStateOf(0f)
        private set

    private var view = IntSize.Zero
    private var width = 0
    private var height = 0
    private var type = 0
    private var minimum = 1f
    private val maximum get() = max(minimum * 5, 3f)

    val isZoomed get() = scale > minimum * 1.01f

    /** @param type one of the scale types of the settings, 1 to 6 */
    fun fit(view: IntSize, width: Int, height: Int, type: Int, start: ReaderPageImageView.ZoomStartPosition) {
        if (view == this.view && width == this.width && height == this.height && type == this.type) return
        this.view = view
        this.width = width
        this.height = height
        this.type = type
        if (view.width == 0 || view.height == 0) return
        val horizontal = view.width.toFloat() / width
        val vertical = view.height.toFloat() / height
        minimum = when (type) {
            FILL -> max(horizontal, vertical)
            FIT_WIDTH -> horizontal
            FIT_HEIGHT -> vertical
            ORIGINAL -> 1f
            SMART -> if (height > width) horizontal else vertical
            else -> min(horizontal, vertical)
        }
        scale = minimum
        x = startX(scale, start)
        y = 0f
        limit()
    }

    private fun startX(scale: Float, start: ReaderPageImageView.ZoomStartPosition) = when (start) {
        ReaderPageImageView.ZoomStartPosition.LEFT -> 0f
        ReaderPageImageView.ZoomStartPosition.RIGHT -> view.width - width * scale
        ReaderPageImageView.ZoomStartPosition.CENTER -> (view.width - width * scale) / 2
    }

    private fun limit() {
        x = limited(x, view.width, width * scale)
        y = limited(y, view.height, height * scale)
    }

    private fun limited(position: Float, space: Int, size: Float) =
        if (size <= space) (space - size) / 2 else position.coerceIn(space - size, 0f)

    fun zoomTo(target: Float, focus: Offset = Offset(view.width / 2f, view.height / 2f)) {
        val new = target.coerceIn(minimum, maximum)
        x = focus.x - (focus.x - x) * new / scale
        y = focus.y - (focus.y - y) * new / scale
        scale = new
        limit()
    }

    fun zoomBy(factor: Float) = zoomTo(scale * factor)

    /** @return whether it moved */
    fun panBy(dx: Float, dy: Float): Boolean {
        val beforeX = x
        val beforeY = y
        x += dx
        y += dy
        limit()
        return abs(x - beforeX) > 0.5f || abs(y - beforeY) > 0.5f
    }

    fun canPanLeft() = isKnown && x < -1

    fun canPanRight() = isKnown && x + width * scale > view.width + 1

    private val isKnown get() = width > 0

    suspend fun panPage(right: Boolean) {
        val from = x
        val to = limited(from + if (right) -view.width else view.width, view.width, width * scale)
        Animatable(from).animateTo(to, tween(250)) { x = value }
    }

    suspend fun toggle(focus: Offset, duration: Int) {
        val from = scale
        val to = if (isZoomed) minimum else minimum * 2
        animate(from, to, duration) { zoomTo(it, focus) }
    }

    /** Shows a wide page as high as the window, from the side where reading starts. */
    suspend fun zoomLandscape(start: ReaderPageImageView.ZoomStartPosition, forward: Boolean) {
        if (type != FIT || width <= height || isZoomed || !isKnown) return
        val fromLeft = when (start) {
            ReaderPageImageView.ZoomStartPosition.LEFT -> forward
            ReaderPageImageView.ZoomStartPosition.RIGHT -> !forward
            ReaderPageImageView.ZoomStartPosition.CENTER -> null
        }
        val focus = Offset(
            x = when (fromLeft) {
                true -> 0f
                false -> view.width.toFloat()
                null -> view.width / 2f
            },
            y = view.height / 2f,
        )
        animate(scale, view.height.toFloat() / height, 500) { zoomTo(it, focus) }
    }

    private suspend fun animate(from: Float, to: Float, duration: Int, block: (Float) -> Unit) {
        if (duration <= 1) return block(to)
        Animatable(from).animateTo(to, tween(duration)) { block(value) }
    }

    companion object {
        const val FIT = 1
        const val FILL = 2
        const val FIT_WIDTH = 3
        const val FIT_HEIGHT = 4
        const val ORIGINAL = 5
        const val SMART = 6
    }
}
