package app.anizero.mac

import android.content.Intent
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import javax.swing.SwingUtilities

/** The screens that are above the app itself, the last one is the one that is seen. */
object MacActivities {
    val open = mutableStateListOf<MacActivity>()

    /** Opens [create]'s screen for each intent for the Android class [name]. */
    fun register(name: String, create: (Intent) -> MacActivity) {
        MacBridge.screens[name] = { intent ->
            SwingUtilities.invokeLater {
                // One player at a time
                open.filter { it.javaClass.name == name }.forEach { it.finish() }
                val screen = create(intent)
                try {
                    screen.start()
                    open += screen
                } catch (e: Throwable) {
                    Log.e("AniZero", "Failed to open $name", e)
                    MacToasts.show(name, e.message ?: e.toString(), true)
                    runCatching { screen.finish() }
                }
            }
        }
    }

    internal fun closed(activity: MacActivity) {
        open -= activity
    }
}
