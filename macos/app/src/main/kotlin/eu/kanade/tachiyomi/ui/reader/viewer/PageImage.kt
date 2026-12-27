package eu.kanade.tachiyomi.ui.reader.viewer

import app.anizero.mac.MacImages
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import tachiyomi.core.common.util.system.ImageUtil
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A page that's ready to be drawn: one image, or more of them below each other. */
class PageImage(val images: List<Image>, val animation: PageAnimation? = null, val background: Int? = null) {
    val width = images.maxOf { it.width }
    val height = images.sumOf { it.height }

    fun close() {
        images.forEach { it.close() }
        animation?.close()
    }

    /** What the settings say about pages. */
    class Options(
        val cropBorders: Boolean = false,
        /** The half to show of a double page, null for all of it. */
        val half: ImageUtil.Side? = null,
        /** The half that comes first when both are shown below each other. */
        val stack: ImageUtil.Side? = null,
        /** By 1 or -1 quarter turns, only double pages. */
        val rotation: Int = 0,
        val findBackground: Boolean = false,
    )

    companion object {
        /** @param onDouble tells whether the page is a double one, before it's split */
        fun decode(bytes: ByteArray, options: (isDouble: Boolean) -> Options): PageImage {
            PageAnimation.open(bytes)?.let { return PageImage(listOf(it.frame(0)), it) }

            val encoded = MacImages.image(bytes)
            // An image in its file is decoded when it's drawn for the first time, which would stop the window
            var image = encoded.use { it.decoded() }
            val isDouble = image.width > image.height
            val use = options(isDouble)
            if (isDouble && use.rotation != 0) image = image.replace { rotate(it, use.rotation) }
            if (isDouble && use.half != null) image = image.replace { ImageUtil.half(it, use.half) }
            val pixels = if (use.cropBorders || use.findBackground) Pixels(image) else null
            val background = if (use.findBackground) pixels?.background() else null
            if (use.cropBorders) {
                pixels?.content()?.let { area ->
                    image = image.replace { ImageUtil.crop(it, area[0], area[1], area[2], area[3]) }
                }
            }
            if (isDouble && use.stack != null) {
                val other = if (use.stack == ImageUtil.Side.LEFT) ImageUtil.Side.RIGHT else ImageUtil.Side.LEFT
                val halves = listOf(ImageUtil.half(image, use.stack), ImageUtil.half(image, other))
                image.close()
                return PageImage(halves)
            }
            return PageImage(listOf(image), background = background)
        }

        private inline fun Image.replace(change: (Image) -> Image): Image {
            val changed = change(this)
            if (changed !== this) close()
            return changed
        }

        private fun Image.decoded(): Image = Bitmap().use { bitmap ->
            check(bitmap.allocPixels(ImageInfo.makeN32Premul(width, height))) { "Not enough memory" }
            check(readPixels(bitmap)) { "Failed to decode the image" }
            Image.makeFromBitmap(bitmap.setImmutable())
        }

        private fun rotate(image: Image, turns: Int): Image = Bitmap().use { bitmap ->
            check(bitmap.allocPixels(ImageInfo.makeN32Premul(image.height, image.width))) { "Not enough memory" }
            org.jetbrains.skia.Canvas(bitmap).use { canvas ->
                if (turns >
                    0
                ) {
                    canvas.translate(image.height.toFloat(), 0f)
                } else {
                    canvas.translate(0f, image.width.toFloat())
                }
                canvas.rotate(90f * turns)
                canvas.drawImage(image, 0f, 0f)
            }
            Image.makeFromBitmap(bitmap.setImmutable())
        }
    }
}

/** GIF, WebP and PNG files with more than one frame. */
class PageAnimation private constructor(private val data: Data, private val codec: Codec) {
    val frames = codec.frameCount

    fun duration(frame: Int): Int = codec.getFrameInfo(frame).duration.let { if (it < 20) 100 else it }

    fun frame(index: Int): Image = Bitmap().use { bitmap ->
        bitmap.allocPixels(ImageInfo.makeN32Premul(codec.width, codec.height))
        codec.readPixels(bitmap, index)
        Image.makeFromBitmap(bitmap.setImmutable())
    }

    fun close() {
        codec.close()
        data.close()
    }

    companion object {
        fun open(bytes: ByteArray): PageAnimation? = try {
            val data = Data.makeFromBytes(bytes)
            val codec = Codec.makeFromData(data)
            if (codec.frameCount > 1) {
                PageAnimation(data, codec)
            } else {
                codec.close()
                data.close()
                null
            }
        } catch (_: IllegalArgumentException) {
            // One of the kinds that only macOS knows
            null
        }
    }
}

/** Looks for the empty borders of a page, and for the color around it. */
private class Pixels(image: Image) {
    private val width = image.width
    private val height = image.height
    private val pixels = IntArray(width * height)

    init {
        Bitmap().use { bitmap ->
            val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
            bitmap.allocPixels(info)
            image.readPixels(bitmap)
            ByteBuffer.wrap(bitmap.readPixels(info)!!).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(pixels)
        }
    }

    private fun light(x: Int, y: Int): Int {
        val color = pixels[y * width + x]
        return ((color shr 16 and 255) * 77 + (color shr 8 and 255) * 150 + (color and 255) * 29) shr 8
    }

    private enum class Border { WHITE, BLACK }

    private fun Border.matches(light: Int) = if (this == Border.WHITE) light > 192 else light < 64

    /** Whether nearly nothing in the line has another color than [border]. */
    private inline fun isEmpty(length: Int, border: Border, light: (Int) -> Int): Boolean {
        var others = 0
        val limit = (length * MAX_FILLED).toInt()
        for (i in 0 until length) if (!border.matches(light(i)) && ++others > limit) return false
        return true
    }

    /** How many lines from the edge are empty. */
    private inline fun border(count: Int, length: Int, light: (line: Int, position: Int) -> Int): Int {
        val border = Border.entries.find { kind -> isEmpty(length, kind) { light(0, it) } } ?: return 0
        for (line in 1 until count) if (!isEmpty(length, border) { light(line, it) }) return line
        // Everything is empty, that's how the page is meant
        return 0
    }

    /** @return the left, top, width and height of what isn't border, null for everything */
    fun content(): IntArray? {
        val top = border(height, width) { line, x -> light(x, line) }
        val bottom = border(height, width) { line, x -> light(x, height - 1 - line) }
        val rows = height - top - bottom
        val left = border(width, rows) { line, y -> light(line, top + y) }
        val right = border(width, rows) { line, y -> light(width - 1 - line, top + y) }
        if (top + bottom + left + right == 0 || rows <= 0 || width - left - right <= 0) return null
        return intArrayOf(left, top, width - left - right, rows)
    }

    /** White or black when most of the outline of the page is that. */
    fun background(): Int? {
        var white = 0
        var black = 0
        var all = 0
        fun count(x: Int, y: Int) {
            val light = light(x, y)
            all++
            if (Border.WHITE.matches(light)) white++
            if (Border.BLACK.matches(light)) black++
        }
        for (x in 0 until width) {
            count(x, 0)
            count(x, height - 1)
        }
        for (y in 0 until height) {
            count(0, y)
            count(width - 1, y)
        }
        return when {
            white > all * 0.7 -> 0xFFFFFFFF.toInt()
            black > all * 0.7 -> 0xFF000000.toInt()
            else -> null
        }
    }

    private companion object {
        const val MAX_FILLED = 0.0025
    }
}
