package androidx.core.graphics

import android.graphics.Bitmap
import android.graphics.Canvas
import kotlin.math.max
import kotlin.math.min

val Int.alpha: Int get() = (this shr 24) and 0xff
val Int.red: Int get() = (this shr 16) and 0xff
val Int.green: Int get() = (this shr 8) and 0xff
val Int.blue: Int get() = this and 0xff

fun createBitmap(width: Int, height: Int, config: Bitmap.Config = Bitmap.Config.ARGB_8888): Bitmap =
    Bitmap.createBitmap(width, height, config)

inline fun Bitmap.applyCanvas(block: Canvas.() -> Unit): Bitmap = apply { Canvas(this).block() }

operator fun Bitmap.get(x: Int, y: Int) = getPixel(x, y)

object ColorUtils {
    fun setAlphaComponent(color: Int, alpha: Int) = (color and 0x00ffffff) or (alpha shl 24)

    fun blendARGB(from: Int, to: Int, ratio: Float): Int {
        fun mix(a: Int, b: Int) = (a * (1 - ratio) + b * ratio).toInt()
        return (mix(from.alpha, to.alpha) shl 24) or (mix(from.red, to.red) shl 16) or
            (mix(from.green, to.green) shl 8) or mix(from.blue, to.blue)
    }

    fun calculateLuminance(color: Int): Double {
        fun linear(value: Int): Double {
            val part = value / 255.0
            return if (part < 0.04045) part / 12.92 else Math.pow((part + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)
    }

    fun colorToHSL(color: Int, out: FloatArray) {
        val r = color.red / 255f
        val g = color.green / 255f
        val b = color.blue / 255f
        val high = max(r, max(g, b))
        val low = min(r, min(g, b))
        val delta = high - low
        val light = (high + low) / 2
        val hue = when {
            delta == 0f -> 0f
            high == r -> ((g - b) / delta) % 6f
            high == g -> (b - r) / delta + 2f
            else -> (r - g) / delta + 4f
        }
        out[0] = (hue * 60 + 360) % 360
        out[1] = if (delta == 0f) 0f else delta / (1 - kotlin.math.abs(2 * light - 1))
        out[2] = light
    }
}
