package eu.kanade.domain.custominfo

import android.app.Application
import eu.kanade.domain.entries.manga.interactor.UpdateManga
import eu.kanade.domain.entries.manga.model.toSManga
import eu.kanade.domain.items.chapter.interactor.SyncChaptersWithSource
import eu.kanade.tachiyomi.data.cache.MangaCoverCache
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.source.fetchChapterListUpdate
import eu.kanade.tachiyomi.source.fetchMangaDetailsUpdate
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CancellationException
import logcat.LogPriority
import okhttp3.Headers
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.lang.withNonCancellableContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.category.manga.interactor.GetMangaCategories
import tachiyomi.domain.category.manga.interactor.SetMangaCategories
import tachiyomi.domain.custominfo.model.CustomEntryInfo
import tachiyomi.domain.custominfo.model.CustomItemInfo
import tachiyomi.domain.custominfo.repository.CustomMangaInfoRepository
import tachiyomi.domain.custominfo.service.ItemMatcher
import tachiyomi.domain.entries.manga.interactor.GetManga
import tachiyomi.domain.entries.manga.model.Manga
import tachiyomi.domain.items.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.items.chapter.model.Chapter
import tachiyomi.domain.items.chapter.model.NoChaptersException
import tachiyomi.domain.source.manga.service.MangaSourceManager
import java.io.File

/**
 * Copies the info of an manga of another source, to show it instead of the original one.
 * The manga, its chapters and its downloads aren't changed.
 */
class UpdateMangaInfo(
    private val app: Application,
    private val repository: CustomMangaInfoRepository,
    private val getManga: GetManga,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val syncChaptersWithSource: SyncChaptersWithSource,
    private val updateManga: UpdateManga,
    private val getCategories: GetMangaCategories,
    private val setCategories: SetMangaCategories,
    private val sourceManager: MangaSourceManager,
    private val networkHelper: NetworkHelper,
    private val coverCache: MangaCoverCache,
) {

    /**
     * @param manga the manga whose info is replaced.
     * @param from the manga of the other source to copy the info from.
     */
    suspend fun await(manga: Manga, from: Manga, options: UpdateInfoOptions): UpdateInfoResult {
        fetch(from, fetchChapters = options.items)
        val source = getManga.await(from.id) ?: from

        val chapters = if (options.items) getChaptersByMangaId.await(manga.id) else emptyList()
        val items = if (options.items) matchChapters(manga, chapters, getChaptersByMangaId.await(from.id)) else null

        val info = (repository.getEntry(manga.id) ?: CustomEntryInfo(manga.id)).with(
            options = options,
            title = source.title,
            author = source.author,
            artist = source.artist,
            description = source.description,
            genre = source.genre,
            status = source.status,
        )

        // Keep the names from an earlier update if this source has none of the chapters
        repository.replace(info, items?.ifEmpty { null })

        if (options.categories) copyCategories(manga, from)
        val coverError = if (options.cover) copyCover(manga, source, info) else null

        CustomInfo.mangas.reload(repository)
        // Also makes the library sort the manga again
        updateManga.awaitUpdateCoverLastModified(manga.id)

        return UpdateInfoResult(
            matchedItems = items?.size ?: 0,
            totalItems = chapters.size,
            coverError = coverError,
        )
    }

    /** Shows the original info again. */
    suspend fun reset(manga: Manga) {
        withNonCancellableContext {
            val info = repository.getEntry(manga.id)
            repository.delete(manga.id)
            CustomInfo.mangas.reload(repository)

            coverCache.getCustomCoverFile(manga.id).deleteIfCopied(info?.coverModified)
            updateManga.awaitUpdateCoverLastModified(manga.id)
        }
    }

    private suspend fun fetch(manga: Manga, fetchChapters: Boolean) {
        withIOContext {
            val source = sourceManager.getOrStub(manga.source)
            updateManga.awaitUpdateFromSource(
                localManga = manga,
                remoteManga = source.fetchMangaDetailsUpdate(manga.toSManga()),
                manualFetch = false,
            )
            if (!fetchChapters) return@withIOContext
            try {
                syncChaptersWithSource.await(source.fetchChapterListUpdate(manga.toSManga()), manga, source)
            } catch (_: NoChaptersException) {
                // The details are enough for manga without chapters
            }
        }
    }

    private fun matchChapters(manga: Manga, chapters: List<Chapter>, others: List<Chapter>): List<CustomItemInfo> {
        fun Chapter.toItem() = ItemMatcher.Item(id, name, chapterNumber)

        val othersById = others.associateBy { it.id }
        return ItemMatcher.match(manga.title, chapters.map { it.toItem() }, others.map { it.toItem() })
            .mapNotNull { (id, otherId) ->
                val other = othersById[otherId]?.takeIf { it.name.isNotBlank() } ?: return@mapNotNull null
                CustomItemInfo(
                    itemId = id,
                    name = other.name,
                )
            }
    }

    private suspend fun copyCategories(manga: Manga, from: Manga) {
        val current = getCategories.await(manga.id).map { it.id }
        val added = getCategories.await(from.id).map { it.id } - current.toSet()
        if (added.isNotEmpty()) setCategories.await(manga.id, current + added)
    }

    private suspend fun copyCover(manga: Manga, from: Manga, info: CustomEntryInfo): Throwable? {
        var updatedInfo = info
        val error = try {
            val file = coverCache.getCustomCoverFile(manga.id)
            if (copyImage(from, from.thumbnailUrl, coverCache.getCustomCoverFile(from.id), file)) {
                updatedInfo = updatedInfo.copy(coverModified = file.lastModified())
            }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to copy the cover" }
            e
        }

        if (updatedInfo != info) repository.replace(updatedInfo, null)
        return error
    }

    private suspend fun copyImage(from: Manga, url: String?, customFile: File, target: File): Boolean {
        val bytes = when {
            customFile.exists() -> customFile.readBytes()
            url.isNullOrBlank() -> return false
            else -> {
                val source = sourceManager.get(from.source) as? HttpSource
                loadImage(
                    app,
                    url,
                    source?.client ?: networkHelper.client,
                    source?.headers ?: Headers.Builder().build(),
                )
            }
        }
        target.writeBytes(bytes)
        return true
    }
}
