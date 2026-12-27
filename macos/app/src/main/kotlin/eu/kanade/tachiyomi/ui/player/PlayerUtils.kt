package eu.kanade.tachiyomi.ui.player

import android.content.Context
import android.net.Uri
import `is`.xyz.mpv.Utils
import logcat.LogPriority
import logcat.logcat

@Suppress("UNUSED_PARAMETER")
internal fun Uri.resolveUri(context: Context): String? {
    val filepath = when (scheme) {
        null, "file", "content" -> path
        "data" -> "data://$schemeSpecificPart"
        in Utils.PROTOCOLS -> toString()
        else -> null
    }

    if (filepath == null) logcat(LogPriority.ERROR) { "unknown scheme: $scheme" }
    return filepath
}

@Suppress("UNUSED_PARAMETER")
internal fun Uri.getFileName(context: Context): String? = lastPathSegment
