package app.anizero.mac

import android.content.Intent
import android.net.Uri
import java.awt.Desktop
import java.io.File
import java.net.URI

/**
 * What happens when the app opens another screen or another app. The app registers its own screens
 * here; anything else is a page for the browser or a file for the Finder.
 */
object MacBridge {
    /** By the class name of the Android activity. */
    val screens = mutableMapOf<String, (Intent) -> Unit>()

    fun startActivity(intent: Intent) {
        val screen = intent.component?.className?.let(screens::get)
        if (screen != null) return screen(intent)
        when (intent.action) {
            Intent.ACTION_CHOOSER -> {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let(::startActivity)
            }
            Intent.ACTION_SEND -> share(intent)
            else -> intent.data?.let(::open)
        }
    }

    fun open(uri: Uri) {
        if (uri.scheme == null || uri.scheme == "file") {
            uri.path?.let { open(File(it)) }
        } else {
            open(uri.toString())
        }
    }

    fun open(url: String) {
        runCatching {
            if (MacDirs.isMac) {
                ProcessBuilder("/usr/bin/open", URI(url).toString()).start()
            } else {
                Desktop.getDesktop().browse(URI(url))
            }
        }
    }

    fun open(file: File) {
        runCatching {
            if (MacDirs.isMac) {
                ProcessBuilder("/usr/bin/open", file.absolutePath).start()
            } else {
                Desktop.getDesktop().open(file)
            }
        }
    }

    /** Shows a file in the Finder. */
    fun reveal(file: File) {
        runCatching {
            if (MacDirs.isMac) {
                ProcessBuilder("/usr/bin/open", "-R", file.absolutePath).start()
            } else {
                Desktop.getDesktop().open(file.parentFile)
            }
        }
    }

    private fun share(intent: Intent) {
        @Suppress("DEPRECATION")
        val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        if (stream?.path != null) return reveal(File(stream.path!!))
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        android.content.ClipboardManager().setPrimaryClip(android.content.ClipData.newPlainText(null, text))
        MacToasts.show(text, "Copied: $text", false)
    }
}
