package eu.kanade.tachiyomi.util.system

import android.content.Context
import android.webkit.WebView

/** The web view is a part of macOS and updated with it. */
@Suppress("UNUSED_PARAMETER")
object WebViewUtil {
    fun getVersion(context: Context) = "WebKit"

    fun supportsWebView(context: Context) = true
}

@Suppress("UnusedReceiverParameter")
fun WebView.isOutdated() = false

fun WebView.setDefaultSettings() {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
}
