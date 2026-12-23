package tachiyomi.data.custominfo

import kotlinx.coroutines.flow.Flow
import tachiyomi.data.StringListColumnAdapter
import tachiyomi.data.handlers.manga.MangaDatabaseHandler
import tachiyomi.domain.custominfo.model.CustomEntryInfo
import tachiyomi.domain.custominfo.model.CustomItemInfo
import tachiyomi.domain.custominfo.repository.CustomMangaInfoRepository

class CustomMangaInfoRepositoryImpl(
    private val handler: MangaDatabaseHandler,
) : CustomMangaInfoRepository {

    override suspend fun getEntries(): List<CustomEntryInfo> {
        return handler.awaitList { custom_manga_infoQueries.getAll(::mapCustomEntryInfo) }
    }

    override suspend fun getItems(): List<CustomItemInfo> {
        return handler.awaitList { custom_chapter_infoQueries.getAll(::CustomItemInfo) }
    }

    override suspend fun getEntry(entryId: Long): CustomEntryInfo? {
        return handler.awaitOneOrNull { custom_manga_infoQueries.getByMangaId(entryId, ::mapCustomEntryInfo) }
    }

    override suspend fun getItemsByEntryId(entryId: Long): List<CustomItemInfo> {
        return handler.awaitList { custom_chapter_infoQueries.getByMangaId(entryId, ::CustomItemInfo) }
    }

    override fun subscribeEntries(): Flow<List<CustomEntryInfo>> {
        return handler.subscribeToList { custom_manga_infoQueries.getAll(::mapCustomEntryInfo) }
    }

    override fun subscribeItems(): Flow<List<CustomItemInfo>> {
        return handler.subscribeToList { custom_chapter_infoQueries.getAll(::CustomItemInfo) }
    }

    override suspend fun replace(entry: CustomEntryInfo, items: List<CustomItemInfo>?) {
        handler.await(inTransaction = true) {
            custom_manga_infoQueries.upsert(
                mangaId = entry.entryId,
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
                custom_chapter_infoQueries.deleteByMangaId(entry.entryId)
                items.forEach {
                    custom_chapter_infoQueries.upsert(
                        chapterId = it.itemId,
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
            custom_manga_infoQueries.deleteByMangaId(entryId)
            custom_chapter_infoQueries.deleteByMangaId(entryId)
        }
    }
}
