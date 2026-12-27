package eu.kanade.tachiyomi.util.system

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

fun Drawable.getBitmapOrNull(): Bitmap? = (this as? BitmapDrawable)?.bitmap
