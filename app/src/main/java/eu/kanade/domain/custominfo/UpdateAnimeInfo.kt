package eu.kanade.domain.custominfo

import android.app.Application
import eu.kanade.domain.entries.anime.interactor.UpdateAnime
import eu.kanade.tachiyomi.animesource.model.FetchType
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.data.cache.AnimeBackgroundCache
import eu.kanade.tachiyomi.data.cache.AnimeCoverCache
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.CancellationException
import logcat.LogPriority
import mihon.domain.source.interactor.UpdateAnimeFromRemote
import okhttp3.Headers
import tachiyomi.core.common.util.lang.withNonCancellableContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.category.anime.interactor.GetAnimeCategories
import tachiyomi.domain.category.anime.interactor.SetAnimeCategories
import tachiyomi.domain.custominfo.model.CustomEntryInfo
import tachiyomi.domain.custominfo.model.CustomItemInfo
import tachiyomi.domain.custominfo.repository.CustomAnimeInfoRepository
import tachiyomi.domain.custominfo.service.ItemMatcher
import tachiyomi.domain.entries.anime.interactor.GetAnime
import tachiyomi.domain.entries.anime.model.Anime
import tachiyomi.domain.entries.anime.model.AnimeUpdate
import tachiyomi.domain.entries.anime.model.NoSeasonsException
import tachiyomi.domain.items.episode.interactor.GetEpisodesByAnimeId
import tachiyomi.domain.items.episode.model.Episode
import tachiyomi.domain.items.episode.model.NoEpisodesException
import tachiyomi.domain.source.anime.service.AnimeSourceManager
import java.io.File
import java.time.Instant

/**
 * Copies the info of an anime of another source, to show it instead of the original one.
 * The anime, its episodes and its downloads aren't changed.
 */
class UpdateAnimeInfo(
    private val app: Application,
    private val repository: CustomAnimeInfoRepository,
    private val getAnime: GetAnime,
    private val getEpisodesByAnimeId: GetEpisodesByAnimeId,
    private val updateAnimeFromRemote: UpdateAnimeFromRemote,
    private val updateAnime: UpdateAnime,
    private val getCategories: GetAnimeCategories,
    private val setCategories: SetAnimeCategories,
    private val sourceManager: AnimeSourceManager,
    private val networkHelper: NetworkHelper,
    private val coverCache: AnimeCoverCache,
    private val backgroundCache: AnimeBackgroundCache,
) {

    /**
     * @param anime the anime whose info is replaced.
     * @param from the anime of the other source to copy the info from.
     */
    suspend fun await(anime: Anime, from: Anime, options: UpdateInfoOptions): UpdateInfoResult {
        fetch(from)
        val source = getAnime.await(from.id) ?: from

        val episodes = if (options.items) getEpisodesByAnimeId.await(anime.id) else emptyList()
        val items = if (options.items) matchEpisodes(anime, episodes, getEpisodesByAnimeId.await(from.id)) else null

        val info = (repository.getEntry(anime.id) ?: CustomEntryInfo(anime.id)).with(
            options = options,
            title = source.title,
            author = source.author,
            artist = source.artist,
            description = source.description,
            genre = source.genre,
            status = source.status,
        )

        // Keep the names from an earlier update if this source has none of the episodes
        repository.replace(info, items?.ifEmpty { null })

        if (options.categories) copyCategories(anime, from)
        val coverError = if (options.cover) copyImages(anime, source, info) else null

        CustomInfo.animes.reload(repository)
        // Also makes the library sort the anime again
        updateAnime.awaitUpdateCoverLastModified(anime.id)

        return UpdateInfoResult(
            matchedItems = items?.size ?: 0,
            totalItems = episodes.size,
            coverError = coverError,
        )
    }

    /** Shows the original info again. */
    suspend fun reset(anime: Anime) {
        withNonCancellableContext {
            val info = repository.getEntry(anime.id)
            repository.delete(anime.id)
            CustomInfo.animes.reload(repository)

            coverCache.getCustomCoverFile(anime.id).deleteIfCopied(info?.coverModified)
            backgroundCache.getCustomBackgroundFile(anime.id).deleteIfCopied(info?.backgroundModified)
            val now = Instant.now().toEpochMilli()
            updateAnime.await(AnimeUpdate(id = anime.id, coverLastModified = now, backgroundLastModified = now))
        }
    }

    private suspend fun fetch(anime: Anime) {
        val result = if (anime.fetchType == FetchType.Seasons) {
            updateAnimeFromRemote.awaitSeasonsUpdate(anime, fetchDetails = true)
        } else {
            updateAnimeFromRemote.awaitEpisodesUpdate(anime, fetchDetails = true, fetchEpisodes = true)
        }
        val error = result.exceptionOrNull() ?: return
        // The details are saved before the episodes, and are enough for anime without episodes
        if (error !is NoEpisodesException && error !is NoSeasonsException) throw error
    }

    private fun matchEpisodes(anime: Anime, episodes: List<Episode>, others: List<Episode>): List<CustomItemInfo> {
        fun Episode.toItem() = ItemMatcher.Item(id, name, episodeNumber)

        val othersById = others.associateBy { it.id }
        return ItemMatcher.match(anime.title, episodes.map { it.toItem() }, others.map { it.toItem() })
            .mapNotNull { (id, otherId) ->
                val other = othersById[otherId]?.takeIf { it.name.isNotBlank() } ?: return@mapNotNull null
                CustomItemInfo(
                    itemId = id,
                    name = other.name,
                    summary = other.summary?.ifBlank { null },
                    previewUrl = other.previewUrl?.ifBlank { null },
                )
            }
    }

    private suspend fun copyCategories(anime: Anime, from: Anime) {
        val current = getCategories.await(anime.id).map { it.id }
        val added = getCategories.await(from.id).map { it.id } - current.toSet()
        if (added.isNotEmpty()) setCategories.await(anime.id, current + added)
    }

    private suspend fun copyImages(anime: Anime, from: Anime, info: CustomEntryInfo): Throwable? {
        var updatedInfo = info
        val error = try {
            val file = coverCache.getCustomCoverFile(anime.id)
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

        // Few sources have backgrounds, so it isn't worth an error
        try {
            val file = backgroundCache.getCustomBackgroundFile(anime.id)
            if (copyImage(from, from.backgroundUrl, backgroundCache.getCustomBackgroundFile(from.id), file)) {
                updatedInfo = updatedInfo.copy(backgroundModified = file.lastModified())
                updateAnime.awaitUpdateBackgroundLastModified(anime.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to copy the background" }
        }

        if (updatedInfo != info) repository.replace(updatedInfo, null)
        return error
    }

    private suspend fun copyImage(from: Anime, url: String?, customFile: File, target: File): Boolean {
        val bytes = when {
            customFile.exists() -> customFile.readBytes()
            url.isNullOrBlank() -> return false
            else -> {
                val source = sourceManager.get(from.source) as? AnimeHttpSource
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
