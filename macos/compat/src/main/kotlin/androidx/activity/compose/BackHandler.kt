package androidx.activity.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf

/** What the Esc key and the back gesture do; the newest one that is enabled goes first. */
object BackHandlers {
    private class Handler(val screen: Any?, val isEnabled: () -> Boolean, val onBack: () -> Unit)

    private val handlers = mutableListOf<Handler>()

    internal fun add(screen: Any?, isEnabled: () -> Boolean, onBack: () -> Unit): Any =
        Handler(screen, isEnabled, onBack).also(handlers::add)

    internal fun remove(handler: Any) {
        handlers.removeAll { it === handler }
    }

    /** False when nothing in the [screen] wanted to go back. */
    fun goBack(screen: Any?): Boolean {
        val handler = handlers.lastOrNull { it.screen === screen && it.isEnabled() } ?: return false
        handler.onBack()
        return true
    }
}

/** The player or the reader, or null for everything else. */
val LocalBackScreen = staticCompositionLocalOf<Any?> { null }

@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnBack by rememberUpdatedState(onBack)
    val screen = LocalBackScreen.current
    DisposableEffect(screen) {
        val handler = BackHandlers.add(screen, { currentEnabled }, { currentOnBack() })
        onDispose { BackHandlers.remove(handler) }
    }
}
