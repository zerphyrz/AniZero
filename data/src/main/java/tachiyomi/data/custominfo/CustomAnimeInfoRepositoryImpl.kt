package tachiyomi.data.custominfo

import kotlinx.coroutines.flow.Flow
import tachiyomi.data.StringListColumnAdapter
import tachiyomi.data.handlers.anime.AnimeDatabaseHandler
import tachiyomi.domain.custominfo.model.CustomEntryInfo
import tachiyomi.domain.custominfo.model.CustomItemInfo
import tachiyomi.domain.custominfo.repository.CustomAnimeInfoRepository

class CustomAnimeInfoRepositoryImpl(
    private val handler: AnimeDatabaseHandler,
) : CustomAnimeInfoRepository {

    override suspend fun getEntries(): List<CustomEntryInfo> {
        return handler.awaitList { custom_anime_infoQueries.getAll(::mapCustomEntryInfo) }
    }

    override suspend fun getItems(): List<CustomItemInfo> {
        return handler.awaitList { custom_episode_infoQueries.getAll(::CustomItemInfo) }
    }

    override suspend fun getEntry(entryId: Long): CustomEntryInfo? {
        return handler.awaitOneOrNull { custom_anime_infoQueries.getByAnimeId(entryId, ::mapCustomEntryInfo) }
    }

    override suspend fun getItemsByEntryId(entryId: Long): List<CustomItemInfo> {
        return handler.awaitList { custom_episode_infoQueries.getByAnimeId(entryId, ::CustomItemInfo) }
    }

    override fun subscribeEntries(): Flow<List<CustomEntryInfo>> {
        return handler.subscribeToList { custom_anime_infoQueries.getAll(::mapCustomEntryInfo) }
    }

    override fun subscribeItems(): Flow<List<CustomItemInfo>> {
        return handler.subscribeToList { custom_episode_infoQueries.getAll(::CustomItemInfo) }
    }

    override suspend fun replace(entry: CustomEntryInfo, items: List<CustomItemInfo>?) {
        handler.await(inTransaction = true) {
            custom_anime_infoQueries.upsert(
                animeId = entry.entryId,
                title = entry.title,
                author = entry.author,
                artist = entry.artist,
                description = entry.description,
                genre = entry.genre?.let(StringListColumnAdapter::encode),
                status = entry.status,
                coverModified = entry.coverModified,
                backgroundModified = entry.backgroundModified,
            )
            if (items != null) {
                custom_episode_infoQueries.deleteByAnimeId(entry.entryId)
                items.forEach {
                    custom_episode_infoQueries.upsert(
                        episodeId = it.itemId,
                        name = it.name,
                        summary = it.summary,
                        previewUrl = it.previewUrl,
                    )
                }
            }
        }
    }

    override suspend fun delete(entryId: Long) {
        handler.await(inTransaction = true) {
            custom_anime_infoQueries.deleteByAnimeId(entryId)
            custom_episode_infoQueries.deleteByAnimeId(entryId)
        }
    }
}
