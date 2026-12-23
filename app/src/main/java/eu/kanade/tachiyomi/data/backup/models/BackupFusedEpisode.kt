package eu.kanade.tachiyomi.data.backup.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import tachiyomi.domain.entries.anime.model.FusedEpisode

@Serializable
class BackupFusedEpisode(
    @ProtoNumber(1) var url: String,
    @ProtoNumber(2) var number: Double,
    @ProtoNumber(3) var animeUrl: String? = null,
    @ProtoNumber(4) var animeTitle: String? = null,
    @ProtoNumber(5) var originalName: String = "",
    @ProtoNumber(6) var originalNumber: Double = -1.0,
) {
    fun toFusedEpisode(episodeId: Long) = FusedEpisode(
        episodeId = episodeId,
        number = number,
        animeUrl = animeUrl,
        animeTitle = animeTitle,
        originalName = originalName,
        originalNumber = originalNumber,
    )

    companion object {
        fun create(url: String, episode: FusedEpisode) = BackupFusedEpisode(
            url = url,
            number = episode.number,
            animeUrl = episode.animeUrl,
            animeTitle = episode.animeTitle,
            originalName = episode.originalName,
            originalNumber = episode.originalNumber,
        )
    }
}
