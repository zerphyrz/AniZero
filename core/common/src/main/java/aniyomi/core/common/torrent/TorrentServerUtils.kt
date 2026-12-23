package aniyomi.core.common.torrent

import aniyomi.core.common.torrent.model.FileStats
import aniyomi.core.common.torrent.model.Torrent
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import xyz.secozzi.torrserver.TorrServer
import java.io.File
import java.net.URLEncoder
import kotlin.text.split
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

class TorrentServerUtils(
    preferences: TorrentPreferences,
    private val api: TorrentServerApi,
) {
    private val animeTrackers = preferences.torrServerTrackers().get()
        .split("\n")
        .joinToString(",\n")

    fun setTrackersList() {
        TorrServer.addTrackers(animeTrackers)
    }

    fun getTorrentPlayLink(torr: Torrent, index: Int): String {
        val file = torr.fileStats?.firstOrNull {
            it.id == index
        }
        val name = file?.let { File(it.path).name } ?: torr.title
        return "http://127.0.0.1:${api.getPort()}/stream/${name.urlEncode()}?link=${torr.hash}&index=$index&play"
    }

    /**
     * The file that [videoTitle] or [index] points to, else the largest one. Waits for the file list,
     * as a magnet that was just added has none until a peer sent it.
     *
     * @return null if no peer sent the file list within [timeout].
     */
    suspend fun findTorrentFile(
        hash: String,
        index: Int,
        videoTitle: String,
        timeout: Duration = 3.minutes,
    ): FileStats? = withTimeoutOrNull(timeout) {
        var files = api.getTorrent(hash)?.files.orEmpty()
        while (files.isEmpty()) {
            delay(500)
            files = api.getTorrent(hash)?.files.orEmpty()
        }
        val id = TorrentFileSelector.select(files, TorrentFileIndex.ServerId(index), videoTitle)
        files.firstOrNull { it.id == id }
    }

    private fun String.urlEncode(): String = URLEncoder.encode(this, "utf8")
}
