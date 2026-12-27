package eu.kanade.tachiyomi.util.system

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import app.anizero.mac.MacIcon
import app.anizero.mac.MacImages
import eu.kanade.domain.ui.UiPreferences
import logcat.LogPriority
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.system.logcat
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.io.IOException

/** Shows the image the user picked in the Dock and the Finder instead of the icon of the app. */
class CustomAppIcon(
    private val context: Context,
    private val preferences: UiPreferences = Injekt.get(),
) {
    private val file = File(context.filesDir, "custom_app_icon.png")

    /** That's how it gets to the home screen on Android, here it's just used. */
    val isPinSupported = false

    fun load(): Bitmap? = if (file.exists()) Bitmap(MacImages.decode(file.readBytes())) else null

    /**
     * Saves the image from [uri] cropped to a square, and uses it.
     *
     * @return whether the image could be used
     */
    suspend fun set(uri: Uri): Boolean = withIOContext {
        try {
            val image = context.contentResolver.openInputStream(uri)?.use { MacImages.decode(it.readBytes()) }
                ?: throw IOException("Unable to open $uri")
            file.writeBytes(MacImages.encode(MacIcon.square(image), "png", 100))
            preferences.customAppIconVersion().set(System.currentTimeMillis())
            MacIcon.use(file)
            true
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to set custom app icon" }
            false
        }
    }

    suspend fun reset() = withIOContext {
        file.delete()
        preferences.customAppIconVersion().delete()
        MacIcon.use(null)
    }

    /** macOS forgets the one in the Dock when the app is closed. */
    fun restore() {
        if (file.exists()) MacIcon.use(file)
    }

    fun requestPin() = false
}
