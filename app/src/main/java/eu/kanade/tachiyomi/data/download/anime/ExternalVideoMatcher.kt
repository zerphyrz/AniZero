package eu.kanade.tachiyomi.data.download.anime

import aniyomi.core.common.torrent.TorrentLink
import aniyomi.core.common.torrent.TorrentServerFileOrder
import eu.kanade.tachiyomi.animesource.model.Video
import kotlinx.serialization.Serializable
import tachiyomi.domain.entries.anime.model.Anime
import tachiyomi.domain.items.episode.model.Episode

/**
 * What is known about a video that another app was asked to download.
 *
 * @param names names the file, or the folder of its torrent, may have.
 * @param size as the source shows it, like "238.47 MB".
 * @param index the file of the torrent, numbered like the torrent server does, or 0 if unknown.
 */
@Serializable
data class ExternalVideo(
    val names: List<String>,
    val episodeName: String,
    val size: String? = null,
    val index: Int = 0,
) {
    companion object {
        fun of(anime: Anime, episode: Episode, video: Video? = null) = ExternalVideo(
            names = listOf(anime.title, "${anime.title} - ${episode.name}") + video?.videoTitle.orEmpty().lines(),
            episodeName = episode.name,
            size = "${episode.scanlator.orEmpty()} ${episode.name}",
            index = video?.let { TorrentLink.parse(it.videoUrl) }?.index ?: 0,
        )
    }
}

/**
 * Finds the files of other downloaders. These decide themselves how a file is called: for torrents it's
 * the name in the torrent, which isn't always the title that the source shows.
 */
class ExternalVideoMatcher(private val video: ExternalVideo) {

    /** @param path the name of the file, after the folders it's in. */
    class Candidate<T>(val path: String, val value: T, size: () -> Long) {
        val size by lazy(size)
        val name = path.substringAfterLast('/')
        val folders = path.split('/').dropLast(1)
        val isVideo = isVideo(name)
    }

    // Something like "Episode 1" could be from any anime
    private val names = (video.names + video.episodeName).map(::normalize).filter { it.length >= MIN_NAME }.toSet()
    private val words = (video.names + video.episodeName).flatMap(::words).toSet()
    private val sizes = parseSize(video.size)

    /** Whether the file may be in this folder, to not look into all of them. */
    fun mayContain(folder: String): Boolean = normalize(folder) in names || similarity(folder) >= MIN_SIMILARITY

    fun <T> find(files: List<Candidate<T>>): T? =
        (findByName(files) ?: findInFolder(files) ?: findBySize(files))?.value

    private fun <T> findByName(files: List<Candidate<T>>) = files
        .filter { it.isVideo && normalize(it.name) in names && !isIncomplete(it) }
        .let { found -> found.firstOrNull { hasSize(it) } ?: found.firstOrNull() }

    private fun <T> findInFolder(files: List<Candidate<T>>): Candidate<T>? {
        val folder = files.firstNotNullOfOrNull { file -> file.folders.find { normalize(it) in names } } ?: return null
        val content = files.filter { folder in it.folders }
        val sorted = TorrentServerFileOrder.sort(content.map { it.path }).map { content[it] }
        val videos = sorted.filter { it.isVideo }
        val episode = normalize(video.episodeName)
        return videos.find { normalize(it.name) == episode }
            ?: sorted.getOrNull(video.index - 1)?.takeIf { it.isVideo }
            ?: videos.find { hasSize(it) }
            ?: videos.firstOrNull()
    }

    private fun <T> findBySize(files: List<Candidate<T>>) = files
        .filter { it.isVideo && similarity(it.name) >= MIN_SIMILARITY && hasSize(it) }
        .maxByOrNull { similarity(it.name) }

    private fun hasSize(file: Candidate<*>) = sizes.any { file.size in it }

    private fun isIncomplete(file: Candidate<*>) = sizes.isNotEmpty() && file.size < sizes.minOf { it.first } * 0.98

    /** How much of [name] is also in the known names. */
    private fun similarity(name: String): Double {
        val words = words(name)
        return if (words.isEmpty()) 0.0 else words.count { it in this.words }.toDouble() / words.size
    }

    companion object {
        private const val MIN_NAME = 10
        private const val MIN_SIMILARITY = 0.5

        private val VIDEO_EXTENSIONS =
            setOf("mkv", "mp4", "webm", "avi", "mov", "m4v", "ts", "m2ts", "flv", "wmv", "ogm")
        private val COPY = Regex("""\s*\(\d{1,2}\)$""")
        private val SEPARATORS = Regex("""[^\p{L}\p{N}]+""")
        private val SIZE = Regex("""(\d+)(?:[.,](\d+))?\s*([KMGT])i?B""", RegexOption.IGNORE_CASE)

        fun isVideo(name: String) = name.substringAfterLast('.', "").lowercase() in VIDEO_EXTENSIONS

        private fun withoutExtension(name: String) = if (isVideo(name)) name.substringBeforeLast('.') else name

        /** Downloaders replace different characters, and add a number if the file existed. */
        private fun normalize(name: String) =
            withoutExtension(name).replace(COPY, "").lowercase().replace(SEPARATORS, "")

        private fun words(name: String) =
            withoutExtension(name).lowercase().split(SEPARATORS).filter { it.isNotEmpty() }.distinct()

        /** The sizes that are rounded to [text]. Whether MB are 1000 or 1024 KB depends on the source. */
        fun parseSize(text: String?): List<LongRange> {
            val (whole, decimals, unit) = SIZE.find(text.orEmpty())?.destructured ?: return emptyList()
            val value = "$whole.${decimals.ifEmpty { "0" }}".toDouble()
            val rounding = Math.pow(10.0, -decimals.length.toDouble())
            val power = "KMGT".indexOf(unit.uppercase()) + 1
            return listOf(1000.0, 1024.0).map { base ->
                val factor = Math.pow(base, power.toDouble())
                ((value - rounding) * factor).toLong()..((value + rounding) * factor).toLong()
            }
        }
    }
}
