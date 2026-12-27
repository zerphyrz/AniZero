package app.anizero.mac

import java.net.HttpCookie
import java.net.URI

/** Cookies in a file, by the site that set them. */
object MacCookies {
    private val preferences by lazy { MacPreferences("cookies") }

    /** One entry for each cookie: "domain|path|name". */
    @Synchronized
    fun set(url: String, value: String) {
        val uri = runCatching { URI(url) }.getOrNull() ?: return
        val host = uri.host?.lowercase() ?: return
        // HttpCookie refuses names that sites do use, so the parts are read here
        val parts = value.split(';').map(String::trim)
        val name = parts[0].substringBefore('=').trim()
        if (name.isEmpty()) return
        val attributes = parts.drop(1).associate { it.substringBefore('=').lowercase() to it.substringAfter('=', "") }
        val domain = attributes["domain"]?.removePrefix(".")?.lowercase()?.takeIf(String::isNotEmpty)
            ?.takeIf { host == it || host.endsWith(".$it") }
        val path = attributes["path"]?.takeIf { it.startsWith("/") } ?: "/"
        val expires = attributes["max-age"]?.toLongOrNull()?.let { System.currentTimeMillis() + it * 1000 }
            ?: attributes["expires"]?.let(::parseDate)
        val key = "${domain?.let { ".$it" } ?: host}|$path|$name"
        if (expires != null && expires <= System.currentTimeMillis()) {
            preferences.edit().remove(key).apply()
        } else {
            preferences.edit().putString(key, "${expires ?: 0}|${parts[0].substringAfter('=', "")}").apply()
        }
    }

    private fun parseDate(text: String): Long? = runCatching {
        HttpCookie.parse("a=b; expires=$text").first().maxAge.let { System.currentTimeMillis() + it * 1000 }
    }.getOrNull()

    @Synchronized
    fun get(url: String): String? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val requestPath = uri.rawPath.orEmpty().ifEmpty { "/" }
        val now = System.currentTimeMillis()
        return preferences.all.mapNotNull { (key, stored) ->
            val (domain, path, name) = key.split('|', limit = 3).takeIf { it.size == 3 } ?: return@mapNotNull null
            val matches = if (domain.startsWith(".")) {
                host == domain.drop(1) || host.endsWith(domain)
            } else {
                host ==
                    domain
            }
            if (!matches || !requestPath.startsWith(path)) return@mapNotNull null
            val expires = (stored as String).substringBefore('|').toLong()
            if (expires in 1..now) return@mapNotNull null
            path.length to "$name=${stored.substringAfter('|')}"
        }.sortedByDescending { it.first }.joinToString("; ") { it.second }.ifEmpty { null }
    }

    /** @param expires in milliseconds since 1970, 0 for never */
    class Entry(val domain: String, val path: String, val name: String, val value: String, val expires: Long)

    @Synchronized
    fun all(): List<Entry> {
        val now = System.currentTimeMillis()
        return preferences.all.mapNotNull { (key, stored) ->
            val (domain, path, name) = key.split('|', limit = 3).takeIf { it.size == 3 } ?: return@mapNotNull null
            val expires = (stored as String).substringBefore('|').toLong()
            if (expires in 1..now) null else Entry(domain, path, name, stored.substringAfter('|'), expires)
        }
    }

    /** Uses the cookies of a page that was open: it has every cookie of the sites it knows. */
    @Synchronized
    fun replace(cookies: List<Entry>) {
        val edit = preferences.edit()
        cookies.filter { it.name.isNotEmpty() }.forEach {
            edit.putString("${it.domain}|${it.path}|${it.name}", "${it.expires}|${it.value}")
        }
        edit.apply()
    }

    fun hasAny() = preferences.all.isNotEmpty()

    fun clear() = preferences.edit().clear().apply()
}
