package eu.kanade.tachiyomi.data.updater

import android.content.Context
import app.anizero.mac.MacBridge

/** A Mac app can't replace itself without being signed by Apple, so the browser downloads the new one. */
@Suppress("UNUSED_PARAMETER")
object AppUpdateDownloadJob {
    const val EXTRA_DOWNLOAD_URL = "DOWNLOAD_URL"
    const val EXTRA_DOWNLOAD_TITLE = "DOWNLOAD_TITLE"

    fun start(context: Context, url: String, title: String? = null) = MacBridge.open(url)

    fun stop(context: Context) = Unit
}
