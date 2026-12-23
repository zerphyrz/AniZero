package tachiyomi.data.entries.anime

import kotlinx.coroutines.flow.Flow
import tachiyomi.data.handlers.anime.AnimeDatabaseHandler
import tachiyomi.domain.entries.anime.model.FusedEpisode
import tachiyomi.domain.entries.anime.repository.FusedEpisodeRepository
import tachiyomi.mi.data.AnimeDatabase

class FusedEpisodeRepositoryImpl(
    private val handler: AnimeDatabaseHandler,
) : FusedEpisodeRepository {

    override suspend fun getByAnimeId(animeId: Long): List<FusedEpisode> {
        return handler.awaitList { fused_episodesQueries.getByAnimeId(animeId, ::FusedEpisode) }
    }

    override fun subscribeByAnimeId(animeId: Long): Flow<List<FusedEpisode>> {
        return handler.subscribeToList { fused_episodesQueries.getByAnimeId(animeId, ::FusedEpisode) }
    }

    override suspend fun upsert(episodes: List<FusedEpisode>) {
        handler.await(inTransaction = true) {
            episodes.forEach { upsert(it) }
        }
    }

    override suspend fun moveIn(episode: FusedEpisode, animeId: Long, name: String) {
        handler.await(inTransaction = true) {
            moveEpisode(episode.episodeId, animeId, name, episode.number)
            upsert(episode)
        }
    }

    override suspend fun moveOut(episode: FusedEpisode, animeId: Long) {
        handler.await(inTransaction = true) {
            moveEpisode(episode.episodeId, animeId, episode.originalName, episode.originalNumber)
            fused_episodesQueries.delete(episode.episodeId)
        }
    }

    private fun AnimeDatabase.upsert(episode: FusedEpisode) {
        fused_episodesQueries.upsert(
            episodeId = episode.episodeId,
            number = episode.number,
            animeUrl = episode.animeUrl,
            animeTitle = episode.animeTitle,
            originalName = episode.originalName,
            originalNumber = episode.originalNumber,
        )
    }

    private fun AnimeDatabase.moveEpisode(episodeId: Long, animeId: Long, name: String, number: Double) {
        episodesQueries.update(
            episodeId = episodeId,
            animeId = animeId,
            name = name,
            episodeNumber = number,
            url = null,
            scanlator = null,
            seen = null,
            bookmark = null,
            lastSecondSeen = null,
            totalSeconds = null,
            sourceOrder = null,
            dateFetch = null,
            dateUpload = null,
            version = null,
            isSyncing = null,
            summary = null,
            previewUrl = null,
            fillermark = null,
            memo = null,
        )
    }
}
