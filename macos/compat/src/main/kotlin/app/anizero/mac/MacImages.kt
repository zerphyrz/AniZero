package app.anizero.mac

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Reads and writes pictures with the same library that draws the window. */
object MacImages {
    class Size(val width: Int, val height: Int, val mime: String)

    /** Null when it isn't a picture. */
    fun size(bytes: ByteArray): Size? = runCatching {
        Data.makeFromBytes(readable(bytes)).use { data ->
            Codec.makeFromData(data).use {
                Size(it.width, it.height, "image/" + it.encodedImageFormat.name.lowercase())
            }
        }
    }.getOrNull()

    fun image(bytes: ByteArray): Image = Image.makeFromEncoded(readable(bytes))

    fun decode(bytes: ByteArray): BufferedImage = image(bytes).use { image ->
        val result = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_ARGB)
        Bitmap().use { bitmap ->
            val info = ImageInfo(image.width, image.height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
            bitmap.allocPixels(info)
            image.readPixels(bitmap)
            val pixels = bitmap.readPixels(info)!!
            ByteBuffer.wrap(pixels).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
                .get((result.raster.dataBuffer as DataBufferInt).data)
        }
        result
    }

    fun toImage(image: BufferedImage): Image {
        val pixels = ByteBuffer.allocate(image.width * image.height * 4).order(ByteOrder.LITTLE_ENDIAN)
        pixels.asIntBuffer().put(image.getRGB(0, 0, image.width, image.height, null, 0, image.width))
        val info = ImageInfo(image.width, image.height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
        return Image.makeRaster(info, pixels.array(), image.width * 4)
    }

    fun encode(image: BufferedImage, format: String, quality: Int): ByteArray =
        toImage(image).use { encode(it, format, quality) }

    fun encode(image: Image, format: String, quality: Int): ByteArray {
        val type = when (format) {
            "png" -> EncodedImageFormat.PNG
            "webp" -> EncodedImageFormat.WEBP
            else -> EncodedImageFormat.JPEG
        }
        return image.encodeToData(type, quality)!!.use { it.bytes }
    }

    /** HEIC, AVIF and JPEG XL need the Mac's own reader. */
    private fun readable(bytes: ByteArray): ByteArray {
        if (!MacDirs.isMac || !needsSystem(bytes)) return bytes
        val from = File.createTempFile("picture", ".img", MacDirs.temp)
        val to = File(from.path + ".png")
        try {
            from.writeBytes(bytes)
            ProcessBuilder("/usr/bin/sips", "-s", "format", "png", from.path, "--out", to.path)
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor()
            return if (to.length() > 0) to.readBytes() else bytes
        } finally {
            from.delete()
            to.delete()
        }
    }

    private fun needsSystem(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        if (bytes[0] == 0xFF.toByte() && bytes[1] == 0x0A.toByte()) return true
        val box = String(bytes, 4, 4, Charsets.ISO_8859_1)
        return box == "ftyp" || box == "JXL "
    }
}
