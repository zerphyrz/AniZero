package tachiyomi.core.common.util.system

import app.anizero.mac.MacImages
import com.hippo.unifile.UniFile
import okio.Buffer
import okio.BufferedSource
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.io.InputStream
import java.net.URLConnection

object ImageUtil {

    fun isImage(name: String?, openStream: (() -> InputStream)? = null): Boolean {
        if (name == null) return false
        val extension = name.substringAfterLast('.').lowercase()
        return ImageType.entries.any { it.extension == extension } ||
            extension == "jpeg" ||
            URLConnection.guessContentTypeFromName(name)?.startsWith("image/") == true ||
            openStream?.let { findImageType(it) } != null
    }

    fun findImageType(openStream: () -> InputStream): ImageType? = openStream().use { findImageType(it) }

    fun findImageType(stream: InputStream): ImageType? = try {
        val bytes = if (stream.markSupported()) {
            stream.mark(32)
            stream.readNBytes(32).also { stream.reset() }
        } else {
            stream.readNBytes(32)
        }
        findImageType(bytes)
    } catch (_: Exception) {
        null
    }

    private fun findImageType(bytes: ByteArray): ImageType? {
        fun text(start: Int, end: Int) =
            if (bytes.size >= end) String(bytes, start, end - start, Charsets.ISO_8859_1) else ""
        val first = bytes.take(2).map { it.toInt() and 0xFF }
        return when {
            first == listOf(0xFF, 0xD8) -> ImageType.JPEG
            text(1, 4) == "PNG" -> ImageType.PNG
            text(0, 4) == "GIF8" -> ImageType.GIF
            text(0, 4) == "RIFF" && text(8, 12) == "WEBP" -> ImageType.WEBP
            first == listOf(0xFF, 0x0A) || text(4, 8) == "JXL " -> ImageType.JXL
            text(4, 8) == "ftyp" -> when (text(8, 12)) {
                "avif", "avis" -> ImageType.AVIF
                "heic", "heix", "hevc", "hevx", "mif1", "msf1" -> ImageType.HEIF
                else -> null
            }
            else -> null
        }
    }

    fun getExtensionFromMimeType(mime: String?, openStream: () -> InputStream): String {
        val type = mime?.let { ImageType.entries.find { it.mime == mime } } ?: findImageType(openStream)
        return type?.extension ?: "jpg"
    }

    enum class ImageType(val mime: String, val extension: String) {
        AVIF("image/avif", "avif"),
        GIF("image/gif", "gif"),
        HEIF("image/heif", "heif"),
        JPEG("image/jpeg", "jpg"),
        JXL("image/jxl", "jxl"),
        PNG("image/png", "png"),
        WEBP("image/webp", "webp"),
    }

    enum class Side {
        RIGHT,
        LEFT,
    }

    /** The part of [image] that [side] of a spread shows. */
    fun half(image: Image, side: Side): Image {
        val width = image.width / 2
        val left = if (side == Side.RIGHT) image.width - width else 0
        return crop(image, left, 0, width, image.height)
    }

    fun crop(image: Image, left: Int, top: Int, width: Int, height: Int): Image {
        val surface = Surface.makeRasterN32Premul(width, height)
        surface.canvas.drawImageRect(
            image,
            Rect.makeXYWH(left.toFloat(), top.toFloat(), width.toFloat(), height.toFloat()),
            Rect.makeWH(width.toFloat(), height.toFloat()),
        )
        return surface.makeImageSnapshot().also { surface.close() }
    }

    /**
     * Splits very tall pictures into several files, like the Android app does with downloads.
     */
    fun splitTallImage(tmpDir: UniFile, imageFile: UniFile, filenamePrefix: String): Boolean {
        val bytes = imageFile.openInputStream().use { it.readBytes() }
        val type = findImageType(bytes)
        val size = MacImages.size(bytes)
        if (type == ImageType.GIF || size == null || size.height / size.width <= 3) return true
        return try {
            MacImages.image(bytes).use { image ->
                val count = (image.height - 1) / PART_HEIGHT + 1
                repeat(count) { index ->
                    val top = index * image.height / count
                    val bottom = (index + 1) * image.height / count
                    val name = "${filenamePrefix}__${"%03d".format(java.util.Locale.ENGLISH, index + 1)}.jpg"
                    tmpDir.findFile(name)?.delete()
                    crop(image, 0, top, image.width, bottom - top).use { part ->
                        tmpDir.createFile(name)!!.openOutputStream().use {
                            it.write(MacImages.encode(part, "jpg", 100))
                        }
                    }
                }
            }
            imageFile.delete()
            true
        } catch (_: Exception) {
            tmpDir.listFiles()?.filter { it.name!!.startsWith("${filenamePrefix}__") }?.forEach { it.delete() }
            false
        }
    }

    private const val PART_HEIGHT = 4000

    @Suppress("UNUSED_PARAMETER")
    fun canUseHardwareBitmap(imageSource: BufferedSource): Boolean = true

    fun BufferedSource.copy(): Buffer = Buffer().also { peek().readAll(it) }

    const val HARDWARE_BITMAP_UNSUPPORTED = false
}
