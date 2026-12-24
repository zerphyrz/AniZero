package eu.kanade.tachiyomi.network

import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AndroidCookieJar : CookieJar {

    // This loads the WebView, which takes too long to do it before the app is shown.
    // There's no lock, as the main thread may need this while another one waits for it.
    private val manager by lazy(LazyThreadSafetyMode.PUBLICATION) { getCookieManager() }

    /**
     * Some devices crash when the WebView is loaded in the background (https://crbug.com/1279562), so
     * that's always done by the main thread.
     */
    private fun getCookieManager(): CookieManager {
        val mainLooper = Looper.getMainLooper()
        if (Looper.myLooper() != mainLooper) {
            val loaded = CountDownLatch(1)
            Handler(mainLooper).post {
                try {
                    CookieManager.getInstance()
                } catch (_: Exception) {
                    // Thrown again below, for the request that needs it
                } finally {
                    loaded.countDown()
                }
            }
            loaded.await(LOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }
        return CookieManager.getInstance()
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val urlString = url.toString()

        cookies.forEach { manager.setCookie(urlString, it.toString()) }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        return get(url)
    }

    fun get(url: HttpUrl): List<Cookie> {
        val cookies = manager.getCookie(url.toString())

        return if (cookies != null && cookies.isNotEmpty()) {
            cookies.split(";").mapNotNull { Cookie.parse(url, it) }
        } else {
            emptyList()
        }
    }

    fun remove(url: HttpUrl, cookieNames: List<String>? = null, maxAge: Int = -1): Int {
        val urlString = url.toString()
        val cookies = manager.getCookie(urlString) ?: return 0

        fun List<String>.filterNames(): List<String> {
            return if (cookieNames != null) {
                this.filter { it in cookieNames }
            } else {
                this
            }
        }

        return cookies.split(";")
            .map { it.substringBefore("=") }
            .filterNames()
            .onEach { manager.setCookie(urlString, "$it=;Max-Age=$maxAge") }
            .count()
    }

    fun removeAll() {
        manager.removeAllCookies {}
    }
}

private const val LOAD_TIMEOUT_SECONDS = 10L
