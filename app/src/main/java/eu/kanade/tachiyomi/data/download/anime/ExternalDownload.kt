package eu.kanade.tachiyomi.data.download.anime

import android.os.Environment
import aniyomi.core.common.torrent.TorrentLink
import com.hippo.unifile.UniFile
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.net.URLDecoder

/**
 * What was handed to an external downloader like 1DM+. Those apps save the video wherever they're set
 * to, often under another name (for a torrent, the torrent's own name), so the episode folder stays
 * empty. This is kept in the episode folder to find the video again, or to stream the torrent when the
 * video can't be found.
 *
 * @param url the link that was handed over: a magnet, a .torrent file or a video.
 * @param names names the saved video may have, like the torrent's name or the title of the video.
 */
data class ExternalDownloadInfo(val url: String, val names: List<String>) {

    /** The torrent to stream when the saved video can't be found, if it was one. */
    val torrent: TorrentLink?
        get() = TorrentLink.parse(url)

    /** The torrent's info hash, which some apps use as the name until they know the real one. */
    val infoHash: String?
        get() = INFO_HASH.find(torrent?.url ?: url)?.groupValues?.get(1)?.lowercase()

    fun write(dir: UniFile) {
        try {
            dir.findFile(FILE_NAME)?.delete()
            val file = dir.createFile(FILE_NAME) ?: return
            file.openOutputStream().bufferedWriter().use { writer ->
                writer.appendLine("$URL_KEY=${url.oneLine()}")
                names.forEach { writer.appendLine("$NAME_KEY=${it.oneLine()}") }
            }
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Couldn't save where the external download came from" }
        }
    }

    companion object {
        const val FILE_NAME = "external-download.txt"
        private const val URL_KEY = "url"
        private const val NAME_KEY = "name"

        private val INFO_HASH = Regex("""xt=urn:btih:([0-9a-zA-Z]{32,40})""", RegexOption.IGNORE_CASE)
        private val DISPLAY_NAME = Regex("""[?&]dn=([^&]+)""")
        private val STREAM_NAME = Regex("""/stream/([^/?]+)""")

        /**
         * @param videoUrl the link given to the external downloader.
         * @param names other names the video may be saved as.
         */
        fun of(videoUrl: String, names: List<String>): ExternalDownloadInfo {
            val torrent = TorrentLink.parse(videoUrl)
            // Links to the torrent server name the file they play, magnets may name the torrent
            val namesInUrl = listOfNotNull(
                STREAM_NAME.find(videoUrl)?.groupValues?.get(1)?.urlDecoded(),
                torrent?.let { DISPLAY_NAME.find(it.url)?.groupValues?.get(1)?.urlDecoded() },
            )
            val url = torrent?.let { link ->
                if (link.index > 0 && "index=" !in link.url) "${link.url}&index=${link.index}" else link.url
            } ?: videoUrl
            return ExternalDownloadInfo(url, (namesInUrl + names).filter { it.isNotBlank() }.distinct())
        }

        fun read(dir: UniFile?): ExternalDownloadInfo? {
            val file = dir?.findFile(FILE_NAME) ?: return null
            return try {
                val lines = file.openInputStream().bufferedReader().use { it.readLines() }
                val url = lines.firstOrNull { it.startsWith("$URL_KEY=") }?.substringAfter('=') ?: return null
                val names = lines.filter { it.startsWith("$NAME_KEY=") }.map { it.substringAfter('=') }
                ExternalDownloadInfo(url, names)
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Couldn't read where the external download came from" }
                null
            }
        }

        private fun String.oneLine() = replace('\n', ' ').replace('\r', ' ')

        private fun String.urlDecoded(): String = try {
            URLDecoder.decode(this, "UTF-8")
        } catch (_: Exception) {
            this
        }
    }
}

/**
 * Finds a video that an external downloader saved outside of the episode folder.
 */
object ExternalDownloadFinder {

    /**
     * @param folders the folders to look in, the most likely first.
     * @param keys names the video or its folder may have, see [ExternalDownloadMatcher.keys].
     * @param episodeNumber the number of the episode, to tell episodes of the same anime apart.
     */
    fun find(folders: List<UniFile>, keys: ExternalDownloadMatcher.Keys, episodeNumber: Double?): UniFile? {
        if (keys.isEmpty()) return null

        val candidates = mutableListOf<Pair<UniFile, ExternalDownloadMatcher.Match>>()
        val seen = mutableSetOf<String>()
        for (folder in folders) {
            if (!seen.add(folder.uri.toString())) continue
            val children = try {
                folder.listFiles().orEmpty()
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Couldn't look in ${folder.uri}" }
                continue
            }
            for (child in children) {
                val name = child.name ?: continue
                if (child.isDirectory) {
                    // Torrents with several files, or with a folder, are saved in a folder of their name
                    val match = ExternalDownloadMatcher.match(name, keys) ?: continue
                    pickInFolder(child, episodeNumber, depth = 2)?.let { video ->
                        candidates += video to match.copy(
                            episode = ExternalDownloadMatcher.hasEpisodeNumber(video.name.orEmpty(), episodeNumber),
                        )
                    }
                } else if (isVideo(child, keys)) {
                    val match = ExternalDownloadMatcher.match(name, keys) ?: continue
                    candidates += child to match.copy(
                        episode = ExternalDownloadMatcher.hasEpisodeNumber(name, episodeNumber),
                    )
                }
            }
            // The folders are in order of how likely they are, so a sure match ends the search
            candidates.filter { it.second.isSure }.maxByOrNull { it.second }?.let { return it.first }
        }
        return ExternalDownloadMatcher.best(candidates.map { it.second })?.let { best ->
            candidates.first { it.second == best }.first
        }
    }

    /** The folders 1DM+ and other downloaders are usually set to save in, when the app can read them. */
    fun publicFolders(): List<UniFile> {
        return try {
            val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            listOf(downloads, File(downloads, "1DMP"), File(downloads, "1DM"), File(downloads, "ADM"))
                .filter { it.isDirectory && it.canRead() && it.list() != null }
                .map { UniFile.fromFile(it)!! }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun pickInFolder(folder: UniFile, episodeNumber: Double?, depth: Int): UniFile? {
        if (depth == 0) return null
        val children = folder.listFiles().orEmpty()
        val videos = children.filter { !it.isDirectory && isVideo(it, null) }
        return when {
            videos.size == 1 -> videos.single()
            videos.isNotEmpty() ->
                videos.filter { ExternalDownloadMatcher.hasEpisodeNumber(it.name.orEmpty(), episodeNumber) }
                    .singleOrNull()
                    ?: videos.takeIf { episodeNumber == null }?.maxByOrNull { it.length() }
            else -> children.filter { it.isDirectory }
                .firstNotNullOfOrNull { pickInFolder(it, episodeNumber, depth - 1) }
        }
    }

    private fun isVideo(file: UniFile, keys: ExternalDownloadMatcher.Keys?): Boolean {
        val name = file.name ?: return false
        val extension = name.substringAfterLast('.', "").lowercase()
        if (extension in VIDEO_EXTENSIONS) return true
        if ("video" in file.type.orEmpty()) return true
        // Saved with no extension, under the name the downloader was given (often the info hash)
        return keys != null &&
            '.' !in name &&
            ExternalDownloadMatcher.match(name, keys)?.fromDownload == true &&
            file.length() > MIN_VIDEO_SIZE
    }

    private val VIDEO_EXTENSIONS = setOf("mkv", "mp4", "m4v", "webm", "avi", "mov", "ts", "m2ts", "flv", "wmv")
    private const val MIN_VIDEO_SIZE = 1024L * 1024
}

/**
 * Compares file names with the names a video may have. Extensions and downloaders change the
 * punctuation and spaces of names, so only the words are compared.
 */
object ExternalDownloadMatcher {

    /**
     * Names to compare with, the most reliable first.
     *
     * @param sureCount how many of the first [names] come from the download itself (the torrent's name
     * or info hash, the name it was saved as). The others only come from the anime and the episode, and
     * may fit other episodes too.
     */
    data class Keys(val names: List<String>, val sureCount: Int) {
        fun isEmpty() = names.isEmpty()
    }

    /**
     * How well a file name matches.
     *
     * @param key position of the name that matched, lower is more reliable.
     * @param exact whether the file is named exactly that, not just containing it.
     * @param fromDownload whether the name came from the download itself.
     * @param episode whether the file name has the number of the episode.
     */
    data class Match(
        val key: Int,
        val exact: Boolean,
        val fromDownload: Boolean,
        val episode: Boolean = false,
    ) : Comparable<Match> {

        /** Named after the download itself, or exactly like the anime, so it's the video. */
        val isSure: Boolean
            get() = fromDownload || exact

        override fun compareTo(other: Match): Int = compareValuesBy(
            this,
            other,
            { it.isSure },
            { -it.key },
            { it.exact },
            { it.episode },
        )
    }

    fun keys(fromDownload: List<String>, fromEntry: List<String>): Keys {
        // Short names like "1080p" or "Torrent" are what extensions call a video, not the name of a file
        val download = fromDownload.comparableKeys(MIN_DOWNLOAD_KEY_LENGTH)
        val entry = fromEntry.comparableKeys(MIN_KEY_LENGTH).filter { it !in download }
        return Keys(download + entry, download.size)
    }

    fun match(fileName: String, keys: Keys): Match? {
        val name = fileName.withoutExtension().words()
        if (name.isEmpty()) return null
        val compactName = name.compact()
        keys.names.forEachIndexed { index, key ->
            val fromDownload = index < keys.sureCount
            if (compactName == key.compact()) return Match(index, exact = true, fromDownload = fromDownload)
            if (name.containsName(key)) return Match(index, exact = false, fromDownload = fromDownload)
        }
        return null
    }

    /**
     * Picks the best match. A file that only contains the anime's title may be any of its episodes, so
     * it must have the episode's number when there are others.
     */
    fun best(matches: List<Match>): Match? {
        val sure = matches.filter { it.isSure }
        if (sure.isNotEmpty()) return sure.max()
        return matches.singleOrNull() ?: matches.filter { it.episode }.singleOrNull()
    }

    /** Whether one of the numbers in [fileName] is [episodeNumber], ignoring tags like [1080p]. */
    fun hasEpisodeNumber(fileName: String, episodeNumber: Double?): Boolean {
        if (episodeNumber == null || episodeNumber < 0) return false
        val number = episodeNumber.toInt().takeIf { it.toDouble() == episodeNumber } ?: return false
        val withoutTags = fileName.withoutExtension()
            .replace(TAGS, " ")
            .replace(QUALITY, " ")
        return NUMBERS.findAll(withoutTags).any { it.value.toIntOrNull() == number }
    }

    private fun List<String>.comparableKeys(minLength: Int) =
        map { it.withoutExtension().words() }.filter { it.compact().length >= minLength }.distinct()

    /**
     * Contains the words of [key] as whole words: "episode 1" isn't in "episode 10". Long names may
     * also be written without spaces: "ao ashi" is in "[Aoashi]".
     */
    private fun String.containsName(key: String): Boolean {
        var start = indexOf(key)
        while (start != -1) {
            val end = start + key.length
            if ((start == 0 || this[start - 1] == ' ') && (end == length || this[end] == ' ')) return true
            start = indexOf(key, start + 1)
        }
        // Without spaces numbers can't be told apart, so only for names that end with a letter
        val compactKey = key.compact()
        return compactKey.length >= MIN_COMPACT_KEY_LENGTH && key.last().isLetter() && compact().contains(compactKey)
    }

    private fun String.withoutExtension(): String {
        val extension = substringAfterLast('.', "")
        val isExtension = extension.length in 2..4 &&
            extension.all { it.isLetterOrDigit() } &&
            extension.any { it.isLetter() }
        return if (isExtension) {
            substringBeforeLast('.')
        } else {
            this
        }
    }

    /** Lowercase words separated by single spaces, whatever punctuation was between them. */
    private fun String.words(): String = lowercase().split(NON_WORD).filter { it.isNotEmpty() }.joinToString(" ")

    private fun String.compact(): String = replace(" ", "")

    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")

    private const val MIN_KEY_LENGTH = 4
    private const val MIN_DOWNLOAD_KEY_LENGTH = 12
    private const val MIN_COMPACT_KEY_LENGTH = 8
    private val TAGS = Regex("""\[[^\]]*]|\([^)]*\)""")
    private val QUALITY = Regex("""(?i)\b\d{3,4}p\b|\b[xh]\.?26[45]\b|\b\d+bit\b|\bS\d+(?=E\d)""")
    private val NUMBERS = Regex("""(?<!\d)\d{1,4}(?!\d)""")
}
