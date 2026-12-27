package android.media

import android.content.Context
import android.net.Uri
import app.anizero.mac.MacTools
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** What a video is like, for example to name its quality. ffprobe reads it. */
class MediaMetadataRetriever : AutoCloseable {
    private var video = JsonObject(emptyMap())
    private var format = JsonObject(emptyMap())

    fun setDataSource(path: String) = setDataSource(path, emptyMap())

    fun setDataSource(context: Context, uri: Uri) =
        setDataSource(if (uri.scheme == "file") uri.path!! else uri.toString(), emptyMap())

    fun setDataSource(context: Context, uri: Uri, headers: Map<String, String>?) =
        setDataSource(uri.toString(), headers)

    fun setDataSource(uri: String, headers: Map<String, String>?) {
        val isWeb = uri.startsWith("http")
        val command = buildList {
            add(MacTools.ffprobe)
            addAll(listOf("-v", "error", "-of", "json", "-select_streams", "v:0"))
            addAll(listOf("-show_entries", "stream=width,height,avg_frame_rate:format=duration,bit_rate"))
            if (isWeb && !headers.isNullOrEmpty()) {
                add("-headers")
                add(headers.entries.joinToString("") { "${it.key}: ${it.value}\r\n" })
            }
            if (isWeb) addAll(listOf("-rw_timeout", "${TIMEOUT_SECONDS * 1_000_000}"))
            add("-i")
            add(uri)
        }
        val process = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val watch = thread(isDaemon = true, name = "ffprobe") {
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) process.destroyForcibly()
        }
        val text = process.inputStream.bufferedReader().use { it.readText() }
        watch.join()
        if (process.exitValue() != 0) throw IllegalArgumentException("The video couldn't be read")
        val result = Json.parseToJsonElement(text).jsonObject
        video = (result["streams"] as? JsonArray)?.firstOrNull() as? JsonObject ?: video
        format = result["format"] as? JsonObject ?: format
    }

    fun extractMetadata(key: Int): String? = when (key) {
        METADATA_KEY_VIDEO_WIDTH -> video.text("width")
        METADATA_KEY_VIDEO_HEIGHT -> video.text("height")
        METADATA_KEY_HAS_VIDEO -> if (video.isEmpty()) null else "yes"
        METADATA_KEY_DURATION -> format.text("duration")?.toDoubleOrNull()?.let { (it * 1000).toLong().toString() }
        METADATA_KEY_BITRATE -> format.text("bit_rate")
        METADATA_KEY_VIDEO_ROTATION -> "0"
        else -> null
    }

    private fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull

    fun release() = Unit

    override fun close() = release()

    companion object {
        const val METADATA_KEY_DURATION = 9
        const val METADATA_KEY_HAS_VIDEO = 17
        const val METADATA_KEY_VIDEO_WIDTH = 18
        const val METADATA_KEY_VIDEO_HEIGHT = 19
        const val METADATA_KEY_BITRATE = 20
        const val METADATA_KEY_VIDEO_ROTATION = 24
        private const val TIMEOUT_SECONDS = 15L
    }
}
