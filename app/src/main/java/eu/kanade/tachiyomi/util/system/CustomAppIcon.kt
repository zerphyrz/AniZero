package eu.kanade.tachiyomi.util.system

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.main.MainActivity
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.io.IOException
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Handles the image the user picked as their own app icon.
 *
 * Launchers read the regular app icon from the installed APK, so it can't be changed to an arbitrary image at runtime.
 * A pinned shortcut that opens the app is used instead.
 */
class CustomAppIcon(
    private val context: Context,
    private val preferences: UiPreferences = Injekt.get(),
) {

    private val file = File(context.filesDir, "custom_app_icon.png")

    val isPinSupported: Boolean
        get() = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    fun load(): Bitmap? = if (file.exists()) BitmapFactory.decodeFile(file.path) else null

    /**
     * Saves the image from [uri] cropped to a square, and updates the home screen icon if it was already added.
     *
     * @return whether the image could be used
     */
    suspend fun set(uri: Uri): Boolean = withIOContext {
        try {
            val bitmap = decodeSquare(uri)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            preferences.customAppIconVersion().set(System.currentTimeMillis())
            updateShortcut()
            true
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to set custom app icon" }
            false
        }
    }

    suspend fun reset() = withIOContext {
        file.delete()
        preferences.customAppIconVersion().delete()
        updateShortcut()
    }

    /**
     * Asks the launcher to add an icon with the custom image to the home screen.
     */
    fun requestPin(): Boolean {
        if (!isPinSupported) return false
        return ShortcutManagerCompat.requestPinShortcut(context, createShortcut(), null)
    }

    private fun updateShortcut() {
        try {
            ShortcutManagerCompat.updateShortcuts(context, listOf(createShortcut()))
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to update home screen icon" }
        }
    }

    private fun createShortcut(): ShortcutInfoCompat {
        val icon = load()?.let { IconCompat.createWithAdaptiveBitmap(it.toAdaptiveIcon()) }
            ?: IconCompat.createWithResource(context, R.mipmap.ic_launcher)

        return ShortcutInfoCompat.Builder(context, SHORTCUT_ID)
            .setShortLabel(context.stringResource(MR.strings.app_name))
            .setIcon(icon)
            .setIntent(
                // Same as the one launchers use, so an already open app is resumed
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClass(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
            )
            .build()
    }

    private fun decodeSquare(uri: Uri): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        val smallestSide = min(bounds.outWidth, bounds.outHeight)
        if (smallestSide <= 0) throw IOException("Not an image")

        val options = BitmapFactory.Options().apply {
            inSampleSize = Integer.highestOneBit((smallestSide / IMAGE_SIZE).coerceAtLeast(1))
        }
        val source = openStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Unable to decode image")

        val rotation = getRotation(uri)
        val size = min(source.width, source.height)
        val scale = IMAGE_SIZE.toFloat() / size
        val matrix = Matrix().apply {
            postTranslate(-source.width / 2f, -source.height / 2f)
            postRotate(rotation)
            postScale(scale, scale)
            postTranslate(IMAGE_SIZE / 2f, IMAGE_SIZE / 2f)
        }
        return createBitmap(IMAGE_SIZE, IMAGE_SIZE).also {
            Canvas(it).drawBitmap(source, matrix, bitmapPaint)
        }
    }

    private fun getRotation(uri: Uri): Float {
        val orientation = try {
            openStream(uri).use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        } catch (_: IOException) {
            // Not every image format has this
            ExifInterface.ORIENTATION_NORMAL
        }
        return when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }

    private fun openStream(uri: Uri) = context.contentResolver.openInputStream(uri)
        ?: throw IOException("Unable to open $uri")

    /**
     * Launchers only show the middle 72dp of the 108dp an adaptive icon has. The image is placed there, on top of a
     * bigger copy of itself so that there's something to show when the launcher moves the icon around.
     */
    private fun Bitmap.toAdaptiveIcon(): Bitmap {
        val inset = (ADAPTIVE_ICON_SIZE * 18f / 108f).roundToInt()
        return createBitmap(ADAPTIVE_ICON_SIZE, ADAPTIVE_ICON_SIZE).also {
            val canvas = Canvas(it)
            canvas.drawBitmap(this, null, Rect(0, 0, ADAPTIVE_ICON_SIZE, ADAPTIVE_ICON_SIZE), bitmapPaint)
            canvas.drawBitmap(
                this,
                null,
                Rect(inset, inset, ADAPTIVE_ICON_SIZE - inset, ADAPTIVE_ICON_SIZE - inset),
                bitmapPaint,
            )
        }
    }

    private val bitmapPaint get() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    companion object {
        private const val SHORTCUT_ID = "custom_app_icon"
        private const val IMAGE_SIZE = 512
        private const val ADAPTIVE_ICON_SIZE = 432
    }
}
