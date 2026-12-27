package aniyomi.core.common.torrent.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What the torrent server knows about a torrent it's working on. */
@Serializable
data class TorrentStatus(
    val hash: String,
    val name: String? = null,
    val title: String? = null,
    /** Added, getting its metadata, preloading, working, closed or only saved. */
    @SerialName("stat")
    val state: Int = 0,
    @SerialName("active_peers")
    val activePeers: Int = 0,
    @SerialName("connected_seeders")
    val connectedSeeders: Int = 0,
    /** Empty until the metadata of a magnet link was received from a peer. */
    @SerialName("file_stats")
    val fileStats: List<FileStats> = emptyList(),
) {
    /** The files without the padding some torrent creators put between them. */
    val files: List<FileStats>
        get() = fileStats.filterNot { "/.pad/" in "/${it.path}" }

    companion object {
        const val LAST_ACTIVE_STATE = 3
    }
}
