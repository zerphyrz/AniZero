package app.anizero.mac

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Loads web pages for extensions. */
interface MacWebEngine {
    fun load(url: String, headers: Map<String, String>, userAgent: String?)
    fun loadHtml(baseUrl: String, html: String, userAgent: String?)
    fun evaluate(script: String, onResult: (String) -> Unit)
    fun addInterface(name: String, target: Any)
    fun removeInterface(name: String)
    fun stop()
    fun destroy()

    companion object {
        fun create(view: WebView): MacWebEngine = if (MacHelper.isAvailable) HelperWebEngine(view) else NoWebEngine

        /** Nothing is saved between pages, apart from the cookies. */
        fun clear() = Unit
    }
}

private object NoWebEngine : MacWebEngine {
    override fun load(url: String, headers: Map<String, String>, userAgent: String?) = Unit
    override fun loadHtml(baseUrl: String, html: String, userAgent: String?) = Unit
    override fun evaluate(script: String, onResult: (String) -> Unit) = onResult("null")
    override fun addInterface(name: String, target: Any) = Unit
    override fun removeInterface(name: String) = Unit
    override fun stop() = Unit
    override fun destroy() = Unit
}

private class HelperWebEngine(private val view: WebView) : MacWebEngine {
    private val main = Handler(Looper.getMainLooper())
    private val interfaces = ConcurrentHashMap<String, Any>()
    private val results = ConcurrentHashMap<Int, (String) -> Unit>()
    private val nextId = AtomicInteger()

    /** Started with the first page, many web views are never used. */
    private var process: MacWebProcess? = null

    @Synchronized
    private fun process(): MacWebProcess = process ?: MacWebProcess("web", ::onMessage, ::onExit).also {
        process = it
        interfaces.forEach { (name, target) -> it.sendInterface(name, target) }
    }

    private fun onExit() {
        val waiting = results.values.toList()
        results.clear()
        main.post { waiting.forEach { it("null") } }
    }

    private fun onMessage(type: String, message: JsonObject) {
        when (type) {
            "started" -> main.post { view.onStarted(message.text("url").orEmpty()) }
            "finished" -> main.post { view.onFinished(message.text("url").orEmpty(), message.text("title").orEmpty()) }
            "error" -> main.post {
                val request = Request(message)
                val error = Error(message.text("code")?.toIntOrNull() ?: -1, message.text("text").orEmpty())
                view.webViewClient.onReceivedError(view, request, error)
            }
            "status" -> main.post {
                val code = message.text("code")?.toIntOrNull() ?: 0
                val response = WebResourceResponse("text/html", "utf-8", code, "Error", emptyMap(), null)
                view.webViewClient.onReceivedHttpError(view, Request(message), response)
            }
            // Not on the main thread, as on Android
            "request" -> runCatching { view.webViewClient.shouldInterceptRequest(view, Request(message)) }
            "console" -> main.post {
                val level = when (message.text("level")) {
                    "error" -> ConsoleMessage.MessageLevel.ERROR
                    "warn" -> ConsoleMessage.MessageLevel.WARNING
                    "debug" -> ConsoleMessage.MessageLevel.DEBUG
                    else -> ConsoleMessage.MessageLevel.LOG
                }
                val console = ConsoleMessage(message.text("text").orEmpty(), message.text("url").orEmpty(), 0, level)
                view.webChromeClient?.onConsoleMessage(console)
            }
            "result" -> {
                val result = message.text("id")?.toIntOrNull()?.let(results::remove) ?: return
                main.post { result(message.text("value") ?: "null") }
            }
            "call" -> process?.send("reply") {
                put("id", message.text("id"))
                put("value", call(message))
            }
        }
    }

    private fun call(message: JsonObject): JsonPrimitive = try {
        val target = interfaces[message.text("name")]!!
        val arguments = message["arguments"]!!.jsonArray
        val method = target.javaClass.methods.first {
            it.name == message.text("method") && it.parameterCount == arguments.size && it.isShared()
        }
        // Classes that extensions don't show to others
        method.isAccessible = true
        val values = method.parameterTypes.mapIndexed<Class<*>, Any?> { index, type ->
            val value = arguments[index] as? JsonPrimitive
            when (type) {
                Boolean::class.java -> value?.booleanOrNull ?: false
                Int::class.java -> value?.doubleOrNull?.toInt() ?: 0
                Long::class.java -> value?.doubleOrNull?.toLong() ?: 0L
                Float::class.java -> value?.doubleOrNull?.toFloat() ?: 0f
                Double::class.java -> value?.doubleOrNull ?: 0.0
                else -> value?.contentOrNull ?: arguments[index].takeIf { value == null }?.toString()
            }
        }
        when (val result = method.invoke(target, *values.toTypedArray<Any?>())) {
            is Boolean -> JsonPrimitive(result)
            is Number -> JsonPrimitive(result)
            is String -> JsonPrimitive(result)
            else -> JsonPrimitive(null as String?)
        }
    } catch (e: Exception) {
        JsonPrimitive(null as String?)
    }

    private fun java.lang.reflect.Method.isShared() = isAnnotationPresent(JavascriptInterface::class.java)

    override fun load(url: String, headers: Map<String, String>, userAgent: String?) {
        val process = process()
        process.sendCookies()
        process.send("load") {
            put("url", url)
            put("userAgent", userAgent ?: headers.userAgent() ?: WebSettings.USER_AGENT)
            putHeaders(headers.withoutUserAgent())
        }
    }

    override fun loadHtml(baseUrl: String, html: String, userAgent: String?) {
        val process = process()
        process.sendCookies()
        process.send("html") {
            put("url", baseUrl)
            put("html", html)
            put("userAgent", userAgent ?: WebSettings.USER_AGENT)
        }
    }

    override fun evaluate(script: String, onResult: (String) -> Unit) {
        val id = nextId.incrementAndGet()
        results[id] = onResult
        process().send("eval") {
            put("id", id)
            put("script", script)
        }
    }

    override fun addInterface(name: String, target: Any) {
        interfaces[name] = target
        process?.sendInterface(name, target)
    }

    private fun MacWebProcess.sendInterface(name: String, target: Any) = send("interface") {
        put("name", name)
        putJsonArray("methods") {
            target.javaClass.methods.filter { it.isShared() }.map { it.name }.distinct().forEach { add(it) }
        }
    }

    override fun removeInterface(name: String) {
        interfaces -= name
        process?.send("removeInterface") { put("name", name) }
    }

    override fun stop() {
        process?.send("stop")
    }

    override fun destroy() {
        process?.close()
        process = null
    }

    private class Request(message: JsonObject) : WebResourceRequest {
        private val url = Uri.parse(message.text("url").orEmpty())
        private val method = message.text("method") ?: "GET"
        private val isMain = message.text("main") == "true"
        private val headers = (message["headers"] as? JsonObject)?.jsonObject.orEmpty()
            .mapValues { (it.value as? JsonPrimitive)?.contentOrNull.orEmpty() }

        override fun getUrl(): Uri = url
        override fun isForMainFrame() = isMain
        override fun isRedirect() = false
        override fun hasGesture() = false
        override fun getMethod() = method
        override fun getRequestHeaders() = headers
    }

    private class Error(private val code: Int, private val text: String) : WebResourceError() {
        override fun getErrorCode() = code
        override fun getDescription(): CharSequence = text
    }
}
