package app.anizero.mac

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.concurrent.thread

/**
 * A page of the helper, with one JSON object on each line in both directions.
 *
 * @param mode "web" for a page that isn't shown, "window" for one that is
 */
internal class MacWebProcess(
    mode: String,
    private val onMessage: (type: String, message: JsonObject) -> Unit,
    private val onExit: () -> Unit,
) {
    private val process = ProcessBuilder(MacHelper.command(mode))
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()
    private val input = process.outputStream.bufferedWriter()

    init {
        thread(name = "web page", isDaemon = true) {
            try {
                process.inputStream.bufferedReader().forEachLine { line ->
                    val message = runCatching { Json.parseToJsonElement(line).jsonObject }.getOrNull()
                    val type = message?.text("type") ?: return@forEachLine
                    if (type == "cookies") {
                        MacCookies.replace(message["cookies"]!!.jsonArray.map { it.jsonObject.toCookie() })
                    } else {
                        onMessage(type, message)
                    }
                }
            } catch (_: java.io.IOException) {
                // It was closed
            } finally {
                process.destroy()
                onExit()
            }
        }
    }

    @Synchronized
    fun send(type: String, build: JsonObjectBuilder.() -> Unit = {}) {
        try {
            input.write(
                buildJsonObject {
                    put("type", type)
                    build()
                }.toString(),
            )
            input.newLine()
            input.flush()
        } catch (_: java.io.IOException) {
            // It's closed already
        }
    }

    /** The page has the same cookies as the app. */
    fun sendCookies() = send("cookies") {
        put(
            "cookies",
            JsonArray(
                MacCookies.all().map {
                    buildJsonObject {
                        put("domain", it.domain)
                        put("path", it.path)
                        put("name", it.name)
                        put("value", it.value)
                        put("expires", it.expires)
                    }
                },
            ),
        )
    }

    fun close() {
        process.destroy()
    }

    private fun JsonObject.toCookie() = MacCookies.Entry(
        domain = text("domain").orEmpty(),
        path = text("path") ?: "/",
        name = text("name").orEmpty(),
        value = text("value").orEmpty(),
        expires = text("expires")?.toDoubleOrNull()?.toLong() ?: 0,
    )
}

internal fun JsonObject.text(name: String): String? = (this[name] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull

internal fun JsonObjectBuilder.putHeaders(headers: Map<String, String>) =
    put("headers", JsonObject(headers.mapValues { kotlinx.serialization.json.JsonPrimitive(it.value) }))
