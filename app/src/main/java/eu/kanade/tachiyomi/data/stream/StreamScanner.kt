package eu.kanade.tachiyomi.data.stream

import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import tachiyomi.domain.items.episode.service.EpisodeRecognition
import java.security.MessageDigest

class SharedAnime(
    val id: String,
    val title: String,
    /** The names of the folders it's in, starting below the shared one. */
    val path: List<String>,
    val cover: StreamNode?,
    val details: StreamNode?,
    val episodeDetails: StreamNode?,
    /** Sorted from the last to the first one, like the sources do. */
    val episodes: List<SharedEpisode>,
) {
    val modified: Long = episodes.maxOfOrNull { it.file.modified } ?: 0
}

class SharedEpisode(
    val id: String,
    val name: String,
    val number: Float,
    val file: StreamNode,
    val subtitles: List<StreamNode>,
)

/**
 * Finds the anime in shared folders. These layouts are understood, also when they're mixed or when a
 * folder above or below them is the shared one:
 * - local anime: `Anime/Episode.mkv` with `cover.jpg` and `details.json`, or `Anime/Season 1/Episode.mkv`
 * - downloads: `Source/Anime/Scanlator_Episode/Episode.mkv`
 * - what torrent apps and download managers leave: `[Group] Anime - 01 [1080p].mkv`, in a folder of its
 *   own or not. Those are put together by their title
 */
class StreamScanner(roots: List<StreamNode>) {

    private val roots = roots.distinctBy { it.key }
    private val rootKeys = roots.mapTo(mutableSetOf()) { it.key }

    /** @param onFound is called with the anime of a folder as soon as it was read. */
    fun scan(onFound: (SharedAnime) -> Unit = {}): List<SharedAnime> {
        val found = LinkedHashMap<String, SharedAnime>()
        roots.forEach { root ->
            val videos = Folder(root, emptyList(), null).read {
                if (found.putIfAbsent(it.id, it) == null) onFound(it)
            }
            groupLoose(root.key, videos) { if (found.putIfAbsent(it.id, it) == null) onFound(it) }
        }
        return found.values.sortedWith { a, b -> a.title.compareToCaseInsensitiveNaturalOrder(b.title) }
    }

    private class FoundVideo(val file: StreamNode, val subtitles: List<StreamNode>)

    /** For videos that are next to those of other anime. */
    private fun groupLoose(folderKey: String, videos: List<FoundVideo>, onFound: (SharedAnime) -> Unit) {
        videos.groupBy { looseTitle(it.file.name).lowercase() }.forEach { (key, episodes) ->
            val title = looseTitle(episodes.first().file.name)
            onFound(
                SharedAnime(
                    id = id(folderKey, "loose", key),
                    title = title,
                    path = emptyList(),
                    cover = null,
                    details = null,
                    episodeDetails = null,
                    episodes = episodes.toEpisodes(title),
                ),
            )
        }
    }

    /** Whether the folder is only a place for videos, and says nothing about them. */
    private fun isMixed(folder: StreamNode, videos: List<FoundVideo>): Boolean {
        if (folder.name.lowercase() in PLACES) return true
        return videos.all { it.file.name.startsWith('[') } &&
            videos.distinctBy { looseTitle(it.file.name).lowercase() }.size > 1
    }

    private inner class Folder(val node: StreamNode, val path: List<String>, val parent: Folder?) {

        var cover: StreamNode? = null

        /** @return the videos that belong to the folder above. */
        fun read(onFound: (SharedAnime) -> Unit): List<FoundVideo> {
            val children = node.children().filterNot { it.name.startsWith('.') || it.name.endsWith("_tmp") }
            val (folders, files) = children.partition { it.isDirectory }
            val subtitles = files.filter { it.extension in SUBTITLES }
            val ownVideos = files
                .filter { it.extension in VIDEOS && it.size > 0 }
                .map { video ->
                    FoundVideo(video, subtitles.filter { it.name.startsWith(video.nameWithoutExtension) })
                }
            cover = files.filter { it.extension in IMAGES }.let { images ->
                COVERS.firstNotNullOfOrNull { name ->
                    images.firstOrNull { it.nameWithoutExtension.equals(name, ignoreCase = true) }
                }
            }
            val details = files.firstOrNull { it.name == "details.json" }

            val videos = ownVideos +
                folders
                    .filter { path.size < MAX_DEPTH && it.key !in rootKeys }
                    .flatMap { Folder(it, path + it.name, this).read(onFound) }

            // What's directly in a shared folder has no folder that names it
            if (path.isEmpty()) return videos
            if (videos.isEmpty()) return emptyList()
            if (videos.size == 1 &&
                ownVideos.size == 1 &&
                cover == null &&
                details == null &&
                isEpisodeFolder(ownVideos.single().file)
            ) {
                return videos
            }
            if (cover == null && details == null && isMixed(node, videos)) {
                groupLoose(node.key, videos, onFound)
                return emptyList()
            }

            onFound(
                SharedAnime(
                    id = id(rootKey, *path.toTypedArray()),
                    title = title,
                    path = path,
                    cover = cover ?: parent?.cover,
                    details = details,
                    episodeDetails = files.firstOrNull { it.name == "episodes.json" },
                    episodes = videos.toEpisodes(title),
                ),
            )
            return emptyList()
        }

        private val rootKey: String get() = parent?.rootKey ?: node.key

        private val title: String
            get() {
                val own = if (node.name.startsWith('[')) cleanTitle(node.name) else node.name
                return if (path.size > 1 && SEASON.matches(node.name)) "${parent!!.title} - $own" else own
            }

        /** Whether the folder was only made for this episode, and the one above is the anime. */
        private fun isEpisodeFolder(video: StreamNode): Boolean {
            val folder = node.name
            val file = video.nameWithoutExtension
            // "Season 1/1.mkv", but there are also episodes that are called "Movie"
            if (SEASON.matches(folder) && folder != file) return false
            val isNamedLikeVideo = folder == file ||
                folder.endsWith("_$file") ||
                (file.length >= MIN_NAME_LENGTH && normalize(file).let { it != "" && normalize(folder).endsWith(it) })
            // A movie also is in a folder with its name, but there's no anime above that one
            return isNamedLikeVideo && (path.size > 1 || EPISODE_MARK.containsMatchIn(cleanName(file)))
        }
    }

    private fun List<FoundVideo>.toEpisodes(title: String): List<SharedEpisode> {
        val episodes = map { video ->
            val name = video.file.nameWithoutExtension
            SharedEpisode(
                id = id(video.file.key),
                name = name,
                number = EpisodeRecognition.parseEpisodeNumber(title, name).toFloat(),
                file = video.file,
                subtitles = video.subtitles,
            )
        }
        return episodes.sortedWith { a, b ->
            val order = b.number.compareTo(a.number)
            if (order == 0) b.name.compareToCaseInsensitiveNaturalOrder(a.name) else order
        }
    }

    companion object {
        private const val MAX_DEPTH = 6
        private const val MIN_NAME_LENGTH = 4
        private val PLACES = setOf("localanime", "downloads", "download", "torrents", "movies", "videos")

        val VIDEOS = setOf(
            "mkv", "mp4", "m4v", "webm", "avi", "mov", "ts", "m2ts", "flv", "wmv", "mpg", "mpeg", "ogm", "3gp",
        )
        private val SUBTITLES = setOf("ass", "ssa", "srt", "vtt", "sub")
        private val IMAGES = setOf("jpg", "jpeg", "png", "webp", "avif", "gif")
        private val COVERS = listOf("cover", "poster", "folder", "thumbnail")

        private val SEASON = Regex(
            """(season|cour|part|s)[ ._-]*\d+.*|\d+(st|nd|rd|th) season|specials?|ovas?|movies?|extras?""",
            RegexOption.IGNORE_CASE,
        )
        private val BRACKETS = Regex("""\[[^\[\]]*]|\([^()]*\)|\{[^{}]*\}""")

        /** Where the title ends and the number of the episode starts. */
        private val EPISODE_MARK = Regex(
            """[ -]+(S\d{1,2} ?E\d{1,4}|(episode|ep|e) ?\d{1,4})\b| -+ ?\d{1,4}(\.\d)?(v\d)?(?=$|[ -])| \d{2,3}(v\d)?$""",
            RegexOption.IGNORE_CASE,
        )

        private fun cleanName(name: String): String {
            // Dots only are spaces when there are none, "Vol. 1" has to stay
            val spaced = if (' ' in name) name else name.replace('.', ' ')
            return BRACKETS.replace(spaced.replace('_', ' '), " ").replace(Regex(" +"), " ").trim(' ', '-')
        }

        private fun cleanTitle(name: String) = cleanName(name).ifEmpty { name }

        /** The title of the anime in the name of a video that has no folder of its own. */
        fun looseTitle(fileName: String): String {
            val name = cleanTitle(fileName.substringBeforeLast('.'))
            val mark = EPISODE_MARK.find(name)?.range?.first ?: return name
            return name.substring(0, mark).trim(' ', '-').ifEmpty { name }
        }

        private fun normalize(name: String) = name.lowercase().filter { it.isLetterOrDigit() }

        private fun id(vararg parts: String): String {
            return MessageDigest.getInstance("SHA-256").digest(parts.joinToString("\n").toByteArray())
                .take(12)
                .joinToString("") { "%02x".format(it) }
        }

        private val StreamNode.extension get() = name.substringAfterLast('.', "").lowercase()
        private val StreamNode.nameWithoutExtension get() = name.substringBeforeLast('.')
    }
}
