package app.anizero.mac

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner

/** A screen that takes the whole window, like an activity does on Android: the player and the reader. */
abstract class MacActivity(intent: Intent) :
    FragmentActivity(MacContext.applicationContext),
    LifecycleOwner,
    ViewModelStoreOwner {

    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry
    override val viewModelStore = ViewModelStore()

    private var finishing = false

    init {
        setIntent(intent)
    }

    fun start() {
        onCreate()
        registry.currentState = Lifecycle.State.RESUMED
    }

    override fun isFinishing() = finishing

    override fun finish() = runOnUiThread {
        if (finishing) return@runOnUiThread
        finishing = true
        MacActivities.closed(this)
        try {
            onDestroy()
        } finally {
            registry.currentState = Lifecycle.State.DESTROYED
            viewModelStore.clear()
        }
    }

    protected abstract fun onCreate()
    protected abstract fun onDestroy()

    /** Closes what is open in this screen, or the screen itself. */
    open fun onBack() = finish()

    /** Whether keys are for the screen itself and not for something that's open in it, like a text field. */
    open val ownsKeys: Boolean get() = true

    /** @return whether the key was used */
    open fun onKey(event: androidx.compose.ui.input.key.KeyEvent): Boolean = false

    /** Two fingers moving apart or together on the trackpad. */
    open fun onZoom(factor: Float) = Unit

    @Composable
    abstract fun Content()
}
