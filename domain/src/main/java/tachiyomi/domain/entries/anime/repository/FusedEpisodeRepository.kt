package tachiyomi.domain.entries.anime.repository

import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.entries.anime.model.FusedEpisode

interface FusedEpisodeRepository {

    suspend fun getByAnimeId(animeId: Long): List<FusedEpisode>

    fun subscribeByAnimeId(animeId: Long): Flow<List<FusedEpisode>>

    suspend fun upsert(episodes: List<FusedEpisode>)

    /** Moves an episode to another anime, and adds it to its fused episodes. */
    suspend fun moveIn(episode: FusedEpisode, animeId: Long, name: String)

    /** Moves an episode to another anime with its original name and number. */
    suspend fun moveOut(episode: FusedEpisode, animeId: Long)
}
