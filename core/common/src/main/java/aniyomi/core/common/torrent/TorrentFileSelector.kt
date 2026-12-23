package aniyomi.core.common.torrent

import aniyomi.core.common.torrent.model.FileStats
import java.io.File

/**
 * Where a link's `index` points, which depends on who built the link.
 */
sealed interface TorrentFileIndex {

    /** A TorrServer file id: 1-based, files sorted by path. */
    data class ServerId(val id: Int) : TorrentFileIndex

    /** Position in the torrent's original file order, 0-based (Stremio's and Torrentio's `fileIdx`). */
    data class OriginalOrder(val position: Int) : TorrentFileIndex

    /** Id to request when the torrent's file list is unavailable. */
    val fallbackId: Int
        get() = when (this) {
            is ServerId -> id
            is OriginalOrder -> 1
        }
}

/**
 * Picks the file of a torrent to play. From Animetail (https://github.com/Animetailapp/Animetail).
 *
 * Torrentio and Stremio put the file name in the video title, so a file named there wins over any
 * index.
 */
object TorrentFileSelector {

    /**
     * @param files the torrent's files as TorrServer lists them.
     * @param index the `index` the link carried, if any.
     * @param videoTitle the title the extension gave the video.
     * @return the TorrServer id of the file to play, or null when the torrent lists no files.
     */
    fun select(files: List<FileStats>, index: TorrentFileIndex?, videoTitle: String): Int? {
        val identified = files.filter { it.id != null }
        if (identified.isEmpty()) return null
        return namedInTitle(identified, videoTitle)?.id
            ?: (index as? TorrentFileIndex.ServerId)?.let { serverId ->
                identified.firstOrNull { it.id == serverId.id }?.id
            }
            ?: identified.maxBy { it.length }.id
    }

    private fun namedInTitle(files: List<FileStats>, videoTitle: String): FileStats? {
        val titleLines = videoTitle.lines().map { it.comparable() }.filter { it.isNotEmpty() }
        // The server puts the name of the torrent before the path of each file, extensions don't
        return files.filter { it.path.substringAfter('/').comparable() in titleLines }.singleOrNull()
            // Two files with the same name in different folders can't be told apart by the title.
            ?: files.filter { File(it.path).name.comparable() in titleLines }.singleOrNull()
    }

    /** Extensions change the punctuation of file names, e.g. Nyaa's turns "[1080p]" into "(1080p)". */
    private fun String.comparable(): String = filter { it.isLetterOrDigit() }.lowercase()
}
