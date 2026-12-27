package `is`.xyz.mpv

import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import app.anizero.mac.MacDirs

/** The video of the player. */
abstract class BaseMPVView(val context: Context) {
    private var output by mutableStateOf<VideoOutput?>(null)

    val isAccelerated get() = output is MacLayerOutput

    /** @param window the window that shows the video, 0 if it isn't one of macOS */
    fun initialize(configDir: String, cacheDir: String, window: Long, logLvl: String) {
        MPVLib.create()
        MPVLib.setOptionString("config", "yes")
        MPVLib.setOptionString("config-dir", configDir)
        for (option in listOf("gpu-shader-cache-dir", "icc-cache-dir")) MPVLib.setOptionString(option, cacheDir)
        initOptions("libmpv")
        MPVLib.init()
        MPVLib.setOptionString("save-position-on-quit", "no")
        MPVLib.setOptionString("force-window", "no")
        MPVLib.setOptionString("idle", "yes")
        output = open(window)
        postInitOptions()
        observeProperties()
    }

    private fun open(window: Long): VideoOutput {
        if (MacDirs.isMac && window != 0L) {
            try {
                return MacLayerOutput(window).apply { start() }
            } catch (e: Throwable) {
                // Also when a function is missing
                Log.e("mpv", "The graphics chip can't be used", e)
            }
        }
        return SoftwareOutput().apply { start() }
    }

    fun destroy() {
        // Before the player, which waits for it
        output?.close()
        output = null
        MPVLib.destroy()
    }

    protected fun setVo(vo: String) {
        MPVLib.setOptionString("vo", vo)
    }

    protected abstract fun initOptions(vo: String)
    protected abstract fun postInitOptions()
    protected abstract fun observeProperties()

    @Composable
    fun Content(modifier: Modifier = Modifier) {
        val output = output ?: return
        output.Content(modifier.fillMaxSize().onSizeChanged { output.resize(it.width, it.height) })
    }
}
