package androidx.core.graphics.drawable

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

fun Drawable.toBitmap(
    width: Int = intrinsicWidth.coerceAtLeast(1),
    height: Int = intrinsicHeight.coerceAtLeast(1),
    config: Bitmap.Config? = null,
): Bitmap {
    if (this is BitmapDrawable && width == intrinsicWidth && height == intrinsicHeight) return bitmap
    return Bitmap.createBitmap(width, height, config ?: Bitmap.Config.ARGB_8888).also {
        setBounds(0, 0, width, height)
        draw(Canvas(it))
    }
}
