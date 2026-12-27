package app.anizero.mac

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos

/**
 * Makes the content again when the version changes, for a new theme or language. The open screens
 * and where they are scrolled to stay, as when Android recreates an activity.
 */
@Composable
fun Redrawn(version: Any, content: @Composable () -> Unit) {
    val state = remember { RedrawnState(version) }
    if (state.shown == version) {
        key(SameHash(version)) {
            val registry = remember { SaveableStateRegistry(state.saved) { true }.also { state.registry = it } }
            CompositionLocalProvider(LocalSaveableStateRegistry provides registry, content = content)
        }
    } else {
        // The old content has to be gone first, it would take what it shares with the new one along
        remember(version) { state.saved = state.registry?.performSave() }
        LaunchedEffect(version) {
            withFrameNanos {}
            state.shown = version
        }
    }
}

private class RedrawnState(version: Any) {
    var shown by mutableStateOf(version)
    var saved: Map<String, List<Any?>>? = null
    var registry: SaveableStateRegistry? = null
}

/** What is saved is found by a hash of everything around it. */
private data class SameHash(val version: Any) {
    override fun hashCode() = 0
}
