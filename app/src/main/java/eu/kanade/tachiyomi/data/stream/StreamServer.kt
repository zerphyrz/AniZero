package eu.kanade.tachiyomi.data.stream

import fi.iki.elonen.NanoHTTPD
import kotlinx.serialization.encodeToString
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.FilterInputStream
import java.io.InputStream
import java.net.URLEncoder

/**
 * Shares the anime of this device with others in the same network, with the app or a browser.
 * Files are only found by their ID, so nothing outside of the shared folders can be asked for.
 */
class StreamServer(
    port: Int,
    private val info: () -> StreamInfo,
    private val access: StreamAccess,
    private val library: Library,
    private val texts: StreamWebPages.Texts,
    /** Called for every request and while something is sent. */
    private val onUse: () -> Unit = {},
) : NanoHTTPD(port) {

    interface Library {
        fun list(): List<StreamAnimeItem>
        fun details(id: String): StreamAnimeDetails?
        fun find(animeId: String, episodeId: String): SharedEpisode?
        fun openCover(id: String): Pair<InputStream, Long>?
    }

    /** When someone last watched or looked for something. */
    @Volatile
    var lastUsed: Long = System.currentTimeMillis()
        private set

    override fun serve(session: IHTTPSession): Response {
        onUse()
        val response = try {
            route(session)
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Failed to answer ${session.uri}" }
            text(Response.Status.INTERNAL_ERROR, "Error")
        }
        // What was sent along may not have been read, it would be taken for the next request
        if (session.method == Method.POST) response.closeConnection(true)
        response.addHeader(STREAM_ID_HEADER, info().id)
        response.addHeader("X-Content-Type-Options", "nosniff")
        response.addHeader("Referrer-Policy", "no-referrer")
        return response
    }

    private fun route(session: IHTTPSession): Response {
        val path = session.uri.trim('/').split('/').filter { it.isNotEmpty() }
        if (session.method == Method.POST) {
            return when (path) {
                listOf("api", "pair") -> pairApp(session)
                listOf("pin") -> pairBrowser(session)
                else -> notFound()
            }
        }
        if (session.method != Method.GET && session.method != Method.HEAD) {
            return text(Response.Status.METHOD_NOT_ALLOWED, "Not allowed")
        }
        if (path == listOf("api", "info")) return json(streamJson.encodeToString(info()))

        val token = session.headers[STREAM_TOKEN_HEADER.lowercase()]
            ?: session.parameters["t"]?.firstOrNull()
            ?: session.cookies.read(COOKIE)
        if (!access.isAllowed(token)) {
            return when {
                path.isEmpty() -> html(StreamWebPages.pin(info().name, texts))
                path.first() == "anime" -> redirect("/")
                else -> text(Response.Status.UNAUTHORIZED, "PIN needed")
            }
        }
        lastUsed = System.currentTimeMillis()

        return when (path.firstOrNull()) {
            null -> html(StreamWebPages.list(info().name, library.list(), texts))
            "anime" -> path.getOrNull(1)?.let(library::details)
                ?.let { html(StreamWebPages.anime(it, token!!, texts)) }
            "playlist.m3u" -> session.parameters["anime"]?.firstOrNull()?.let(library::details)
                ?.let { playlist(it, session.headers["host"].orEmpty(), token!!) }
            "cover" -> path.getOrNull(1)?.let(library::openCover)?.let { (stream, length) ->
                newFixedLengthResponse(Response.Status.OK, "image/*", stream, length).apply {
                    addHeader("Cache-Control", "private, max-age=86400")
                }
            }
            "video" -> episode(path)?.let { sendFile(it.file, session) }
            "subtitle" -> path.getOrNull(3)?.toIntOrNull()
                ?.let { episode(path)?.subtitles?.getOrNull(it) }
                ?.let { sendFile(it, session) }
            "api" -> when (path.getOrNull(1)) {
                "anime" -> when (val id = path.getOrNull(2)) {
                    null -> json(streamJson.encodeToString(library.list()))
                    else -> library.details(id)?.let { json(streamJson.encodeToString(it)) }
                }
                "subtitles" -> episode(path.drop(1))?.let { episode ->
                    val subtitles = episode.subtitles.mapIndexed { index, it -> StreamSubtitle(index, it.name) }
                    json(streamJson.encodeToString(subtitles))
                }
                else -> null
            }
            else -> null
        } ?: notFound()
    }

    private fun episode(path: List<String>): SharedEpisode? {
        return library.find(path.getOrNull(1) ?: return null, path.getOrNull(2) ?: return null)
    }

    private fun sendFile(file: StreamNode, session: IHTTPSession): Response {
        val stream = try {
            file.open()
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Failed to open ${file.name}" }
            return notFound()
        }
        try {
            // The listed size is outdated when the file is still being written
            val length = stream.channel.size()
            val header = session.headers["range"]
            val range = header?.let { parseRange(it, length) }
            if (header != null && range == null && header.startsWith("bytes=") && ',' !in header) {
                stream.close()
                return text(Response.Status.RANGE_NOT_SATISFIABLE, "").apply {
                    addHeader("Content-Range", "bytes */$length")
                }
            }
            val sent = range ?: 0L..<length
            val count = sent.last - sent.first + 1
            val mime = mimeType(file.name)
            val status = if (range != null) Response.Status.PARTIAL_CONTENT else Response.Status.OK
            val response = if (session.method == Method.HEAD) {
                stream.close()
                newFixedLengthResponse(status, mime, null, 0).apply { addHeader("Content-Length", "$count") }
            } else {
                stream.channel.position(sent.first)
                newFixedLengthResponse(status, mime, UsedStream(stream), count)
            }
            response.addHeader("Accept-Ranges", "bytes")
            if (range != null) response.addHeader("Content-Range", "bytes ${sent.first}-${sent.last}/$length")
            return response
        } catch (e: Exception) {
            stream.close()
            throw e
        }
    }

    /** One request can be enough for a whole episode, so it's in use as long as it's read. */
    private inner class UsedStream(stream: InputStream) : FilterInputStream(stream) {
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            lastUsed = System.currentTimeMillis()
            onUse()
            return super.read(b, off, len)
        }
    }

    private fun pairApp(session: IHTTPSession): Response {
        return when (val result = access.pair(readForm(session)["pin"].orEmpty())) {
            is StreamAccess.Result.Paired -> json(streamJson.encodeToString(StreamToken(result.token)))
            StreamAccess.Result.WrongPin -> text(Response.Status.FORBIDDEN, "Wrong PIN")
            is StreamAccess.Result.Locked -> text(Response.Status.TOO_MANY_REQUESTS, "${result.seconds}")
        }
    }

    private fun pairBrowser(session: IHTTPSession): Response {
        return when (val result = access.pair(readForm(session)["pin"].orEmpty())) {
            is StreamAccess.Result.Paired -> redirect("/").apply {
                val year = 365 * 24 * 60 * 60
                addHeader(
                    "Set-Cookie",
                    "$COOKIE=${result.token}; Path=/; Max-Age=$year; HttpOnly; SameSite=Lax",
                )
            }
            StreamAccess.Result.WrongPin ->
                html(StreamWebPages.pin(info().name, texts, texts.wrongPin), Response.Status.FORBIDDEN)
            is StreamAccess.Result.Locked ->
                html(StreamWebPages.pin(info().name, texts, texts.locked), Response.Status.TOO_MANY_REQUESTS)
        }
    }

    private fun readForm(session: IHTTPSession): Map<String, String> {
        // Longer ones would be written to the storage first
        val length = session.headers["content-length"]?.toLongOrNull() ?: 0
        if (length !in 1..MAX_FORM_LENGTH) return emptyMap()
        session.parseBody(mutableMapOf())
        return session.parameters.mapValues { it.value.firstOrNull().orEmpty() }
    }

    private fun playlist(details: StreamAnimeDetails, host: String, token: String): Response {
        val content = buildString {
            append("#EXTM3U\n")
            details.episodes.asReversed().forEach {
                append("#EXTINF:-1,${it.name.replace('\n', ' ')}\n")
                append("http://$host${videoPath(details.anime.id, it)}?t=$token\n")
            }
        }
        return newFixedLengthResponse(Response.Status.OK, "audio/x-mpegurl", content).apply {
            addHeader("Content-Disposition", "attachment; filename=\"anizero.m3u\"")
        }
    }

    private fun json(content: String) = newFixedLengthResponse(Response.Status.OK, "application/json", content)

    private fun html(content: String, status: Response.Status = Response.Status.OK) =
        newFixedLengthResponse(status, "text/html; charset=utf-8", content).apply {
            addHeader("Cache-Control", "no-store")
        }

    private fun text(status: Response.Status, content: String) = newFixedLengthResponse(status, MIME_PLAINTEXT, content)

    private fun notFound() = text(Response.Status.NOT_FOUND, "Not found")

    private fun redirect(path: String) = text(Response.Status.REDIRECT_SEE_OTHER, "").apply {
        addHeader("Location", path)
    }

    companion object {
        private const val COOKIE = "anizero"
        private const val MAX_FORM_LENGTH = 4096L

        /** With the name of the file at the end, for players and download managers. */
        fun videoPath(animeId: String, episode: StreamEpisodeItem): String {
            val name = URLEncoder.encode(episode.fileName, "UTF-8").replace("+", "%20")
            return "/video/$animeId/${episode.id}/$name"
        }

        /** @return null if there's nothing to send for it. */
        fun parseRange(header: String, length: Long): LongRange? {
            val (from, to) = Regex("""bytes=(\d*)-(\d*)""").matchEntire(header.trim())?.destructured ?: return null
            val range = when {
                from.isEmpty() -> (length - (to.toLongOrNull() ?: return null)).coerceAtLeast(0)..<length
                else -> (from.toLongOrNull() ?: return null)..(to.toLongOrNull() ?: Long.MAX_VALUE)
                    .coerceAtMost(length - 1)
            }
            return range.takeUnless { it.isEmpty() }
        }

        private fun mimeType(name: String) = when (name.substringAfterLast('.').lowercase()) {
            "mkv" -> "video/x-matroska"
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "ts", "m2ts" -> "video/mp2t"
            "vtt" -> "text/vtt"
            else -> "application/octet-stream"
        }
    }
}
