package app.anizero.mac

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState

/** The one window of the app. */
object MacWindow {
    val state = WindowState(size = DpSize(1280.dp, 820.dp), position = WindowPosition.PlatformDefault)

    var window: ComposeWindow? = null

    /** Closed, while something is still being done. */
    var isClosed by mutableStateOf(false)

    /** Not shown at all: in the Dock, or behind other windows. */
    var isVisible by mutableStateOf(true)

    /** The native window, 0 when it isn't one of macOS. */
    val handle: Long get() = if (MacDirs.isMac) window?.windowHandle ?: 0 else 0

    val isFullscreen get() = state.placement == WindowPlacement.Fullscreen

    /** Width by height of what's in the window. */
    val ratio: Double get() = window?.contentPane?.let { it.width / it.height.coerceAtLeast(1).toDouble() } ?: 1.6

    fun toggleFullscreen() {
        state.placement = if (isFullscreen) WindowPlacement.Floating else WindowPlacement.Fullscreen
    }

    private var before: Pair<DpSize, WindowPosition>? = null

    /** A small video that stays above everything else. */
    var isSmall by mutableStateOf(false)
        private set

    fun makeSmall(aspect: Double) {
        if (isSmall) return
        if (isFullscreen) toggleFullscreen()
        before = state.size to state.position
        isSmall = true
        state.size = DpSize(480.dp, (480 / aspect.coerceIn(0.5, 3.0)).dp + 28.dp)
    }

    fun makeNormal() {
        if (!isSmall) return
        isSmall = false
        before?.let { (size, position) ->
            state.size = size
            state.position = position
        }
        before = null
    }

    private fun nativeWindow(): com.sun.jna.Pointer? {
        val pointer = handle.takeIf { it != 0L }?.let { com.sun.jna.Pointer(it) } ?: return null
        // Depending on the version it's the window or the view in it
        return if (ObjC.responds(pointer, "occlusionState")) pointer else ObjC.pointerOrNull(pointer, "window")
    }

    /** False when it's completely behind other windows, or on another space. */
    fun isOnScreen(): Boolean =
        nativeWindow()?.let { ObjC.int(it, "occlusionState") and OCCLUSION_VISIBLE != 0 } ?: true

    /** Not shown in screenshots and recordings. */
    fun setSecret(isSecret: Boolean) {
        nativeWindow()?.let { ObjC.send(it, "setSharingType:", if (isSecret) 0L else 1L) }
    }

    private const val OCCLUSION_VISIBLE = 2
}

/** Colors the title bar, and what is below it if that has a color. */
fun Modifier.titleBar(color: Color, height: Dp) = drawBehind {
    val isVideo = color == Color.Black
    drawRect(color, size = if (isVideo) Size(size.width, height.toPx()) else size)
}

/** Keeps the content, but doesn't draw it and takes no clicks for it. */
fun Modifier.hidden(isHidden: Boolean): Modifier = if (!isHidden) {
    this
} else {
    layout { measurable, constraints ->
        measurable.measure(constraints)
        layout(constraints.maxWidth, constraints.maxHeight) {}
    }
}
