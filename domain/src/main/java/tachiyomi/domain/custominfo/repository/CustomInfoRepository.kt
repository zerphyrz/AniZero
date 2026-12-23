package tachiyomi.domain.custominfo.repository

import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.custominfo.model.CustomEntryInfo
import tachiyomi.domain.custominfo.model.CustomItemInfo

interface CustomInfoRepository {

    suspend fun getEntries(): List<CustomEntryInfo>

    suspend fun getItems(): List<CustomItemInfo>

    suspend fun getEntry(entryId: Long): CustomEntryInfo?

    suspend fun getItemsByEntryId(entryId: Long): List<CustomItemInfo>

    fun subscribeEntries(): Flow<List<CustomEntryInfo>>

    fun subscribeItems(): Flow<List<CustomItemInfo>>

    /**
     * Replaces the info of the entry and, if [items] isn't null, of all of its episodes or chapters.
     */
    suspend fun replace(entry: CustomEntryInfo, items: List<CustomItemInfo>?)

    suspend fun delete(entryId: Long)
}

interface CustomAnimeInfoRepository : CustomInfoRepository

interface CustomMangaInfoRepository : CustomInfoRepository
