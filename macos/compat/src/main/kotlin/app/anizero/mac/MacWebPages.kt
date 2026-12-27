package app.anizero.mac

import kotlinx.serialization.json.put

/** Web pages in a window, for logging in and for solving captchas. */
object MacWebPages {
    private val open = mutableSetOf<MacWebProcess>()

    /** @return whether there is a window, without the helper the browser has to be used */
    fun open(url: String, title: String?, headers: Map<String, String>, onClosed: () -> Unit = {}): Boolean {
        if (!MacHelper.isAvailable) return false
        lateinit var page: MacWebProcess
        page = MacWebProcess(
            mode = "window",
            onMessage = { type, message ->
                if (type == "browser") message.text("url")?.let(MacBridge::open)
                if (type == "clearCookies") MacCookies.clear()
            },
            onExit = {
                synchronized(open) { open -= page }
                onClosed()
            },
        )
        synchronized(open) { open += page }
        page.sendCookies()
        page.send("load") {
            put("url", url)
            put("title", title.orEmpty())
            put("userAgent", headers.userAgent() ?: android.webkit.WebSettings.USER_AGENT)
            putHeaders(headers.withoutUserAgent())
        }
        return true
    }

    fun close() = synchronized(open) { open.toList() }.forEach { it.close() }
}

internal fun Map<String, String>.userAgent() = entries.find { it.key.equals("User-Agent", true) }?.value

internal fun Map<String, String>.withoutUserAgent() = filterKeys { !it.equals("User-Agent", true) }
