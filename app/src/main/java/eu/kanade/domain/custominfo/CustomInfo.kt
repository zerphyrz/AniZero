package eu.kanade.domain.custominfo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import eu.kanade.domain.custominfo.CustomInfo.animes
import eu.kanade.domain.custominfo.CustomInfo.mangas
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import tachiyomi.domain.custominfo.model.CustomEntryInfo
import tachiyomi.domain.custominfo.model.CustomItemInfo
import tachiyomi.domain.custominfo.repository.CustomInfoRepository
import tachiyomi.domain.entries.anime.model.Anime
import tachiyomi.domain.entries.manga.model.Manga
import tachiyomi.domain.history.anime.model.AnimeHistoryWithRelations
import tachiyomi.domain.history.manga.model.MangaHistoryWithRelations
import tachiyomi.domain.items.chapter.model.Chapter
import tachiyomi.domain.items.episode.model.Episode
import tachiyomi.domain.updates.anime.model.AnimeUpdatesWithRelations
import tachiyomi.domain.updates.manga.model.MangaUpdatesWithRelations
import eu.kanade.tachiyomi.data.database.models.anime.Episode as DbEpisode
import eu.kanade.tachiyomi.data.database.models.manga.Chapter as DbChapter

/**
 * The info that was copied from other sources, see [UpdateAnimeInfo] and [UpdateMangaInfo].
 *
 * It must only be used for what is shown to the user. Sources, downloads and trackers need the original info,
 * which is what the database and the models have.
 *
 * Composables that read it are updated when it changes.
 */
object CustomInfo {
    val animes = CustomInfoState()
    val mangas = CustomInfoState()
}

class CustomInfoState {

    var entries: Map<Long, CustomEntryInfo> by mutableStateOf(emptyMap())
        private set

    var items: Map<Long, CustomItemInfo> by mutableStateOf(emptyMap())
        private set

    fun observe(repository: CustomInfoRepository, scope: CoroutineScope) {
        repository.subscribeEntries()
            .conflate()
            .map { list -> list.associateBy { it.entryId } }
            .distinctUntilChanged()
            .onEach { entries = it }
            .launchIn(scope)
        repository.subscribeItems()
            .conflate()
            .map { list -> list.associateBy { it.itemId } }
            .distinctUntilChanged()
            .onEach { items = it }
            .launchIn(scope)
    }

    /** For when the changes are needed right away. */
    suspend fun reload(repository: CustomInfoRepository) {
        entries = repository.getEntries().associateBy { it.entryId }
        items = repository.getItems().associateBy { it.itemId }
    }
}

val Anime.displayTitle: String
    get() = animes.entries[id]?.title ?: title

val Manga.displayTitle: String
    get() = mangas.entries[id]?.title ?: title

/** Only for showing it, the result must not be saved or be used for downloads. */
fun Anime.withCustomInfo(): Anime {
    val info = animes.entries[id] ?: return this
    return copy(
        title = info.title ?: title,
        author = info.author ?: author,
        artist = info.artist ?: artist,
        description = info.description ?: description,
        genre = info.genre ?: genre,
        status = info.status ?: status,
    )
}

/** Only for showing it, the result must not be saved or be used for downloads. */
fun Manga.withCustomInfo(): Manga {
    val info = mangas.entries[id] ?: return this
    return copy(
        title = info.title ?: title,
        author = info.author ?: author,
        artist = info.artist ?: artist,
        description = info.description ?: description,
        genre = info.genre ?: genre,
        status = info.status ?: status,
    )
}

val Episode.displayName: String
    get() = animes.items[id]?.name ?: name

val Episode.displaySummary: String?
    get() = animes.items[id]?.summary ?: summary

val Episode.displayPreviewUrl: String?
    get() = animes.items[id]?.previewUrl ?: previewUrl

val DbEpisode.displayName: String
    get() = animes.items[id]?.name ?: name

val Chapter.displayName: String
    get() = mangas.items[id]?.name ?: name

val DbChapter.displayName: String
    get() = mangas.items[id]?.name ?: name

val AnimeUpdatesWithRelations.displayTitle: String
    get() = animes.entries[animeId]?.title ?: animeTitle

val AnimeUpdatesWithRelations.displayName: String
    get() = animes.items[episodeId]?.name ?: episodeName

val MangaUpdatesWithRelations.displayTitle: String
    get() = mangas.entries[mangaId]?.title ?: mangaTitle

val MangaUpdatesWithRelations.displayName: String
    get() = mangas.items[chapterId]?.name ?: chapterName

val AnimeHistoryWithRelations.displayTitle: String
    get() = animes.entries[animeId]?.title ?: title

val MangaHistoryWithRelations.displayTitle: String
    get() = mangas.entries[mangaId]?.title ?: title
