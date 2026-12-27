@file:JvmName("MacCoilKt")

package coil3

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.toAwtImage

/* The functions of the image loader that only exist on Android. */

val Context.imageLoader: ImageLoader get() = SingletonImageLoader.get(PlatformContext.INSTANCE)

fun Image.asDrawable(resources: Resources): Drawable =
    BitmapDrawable(resources, Bitmap(toBitmap().asComposeImageBitmap().toAwtImage()))
