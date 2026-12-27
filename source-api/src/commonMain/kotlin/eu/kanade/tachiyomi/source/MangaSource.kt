package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.util.awaitSingle
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import rx.Observable
import java.util.concurrent.ConcurrentHashMap

/**
 * A basic interface for creating a source. It could be an online source, a local source, etc.
 */
interface MangaSource {

    /**
     * ID for the source. Must be unique.
     */
    val id: Long

    /**
     * Name of the source.
     */
    val name: String

    val lang: String
        get() = ""

    /**
     * Get the updated details and/or chapters for a manga.
     *
     * This is the only entry point the app uses. Extensions built with extensions-lib 1.6 and newer
     * override it, for older ones it falls back to [getMangaDetails] and [getChapterList].
     *
     * @since extensions-lib 1.6
     * @param manga the manga to update.
     * @param chapters the already known chapters of the manga.
     * @param fetchDetails whether to fetch the manga details.
     * @param fetchChapters whether to fetch the available chapters.
     */
    suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        // Both can be fetched at the same time, and some sources change the manga they're given
        val mangaOfChapters = manga.copy()
        return SMangaUpdate(
            manga = { if (fetchDetails) getMangaDetails(manga) else manga },
            chapters = { if (fetchChapters) getChapterList(mangaOfChapters) else chapters },
        )
    }

    /**
     * Get the updated details for a manga.
     *
     * @since extensions-lib 1.5
     * @param manga the manga to update.
     * @return the updated manga.
     */
    @Suppress("DEPRECATION")
    suspend fun getMangaDetails(manga: SManga): SManga {
        return fetchMangaDetails(manga).awaitSingle()
    }

    /**
     * Get all the available chapters for a manga.
     *
     * @since extensions-lib 1.5
     * @param manga the manga to update.
     * @return the chapters for the manga.
     */
    @Suppress("DEPRECATION")
    suspend fun getChapterList(manga: SManga): List<SChapter> {
        return fetchChapterList(manga).awaitSingle()
    }

    /**
     * Get the list of pages a chapter has. Pages should be returned
     * in the expected order; the index is ignored.
     *
     * @since extensions-lib 1.5
     * @param chapter the chapter.
     * @return the pages for the chapter.
     */
    @Suppress("DEPRECATION")
    suspend fun getPageList(chapter: SChapter): List<Page> {
        return fetchPageList(chapter).awaitSingle()
    }

    @Deprecated(
        "Use the non-RxJava API instead",
        ReplaceWith("getMangaDetails"),
    )
    fun fetchMangaDetails(manga: SManga): Observable<SManga> =
        throw IllegalStateException("Not used")

    @Deprecated(
        "Use the non-RxJava API instead",
        ReplaceWith("getChapterList"),
    )
    fun fetchChapterList(manga: SManga): Observable<List<SChapter>> =
        throw IllegalStateException("Not used")

    @Deprecated(
        "Use the non-RxJava API instead",
        ReplaceWith("getPageList"),
    )
    fun fetchPageList(chapter: SChapter): Observable<List<Page>> =
        throw IllegalStateException("Not used")
}

private val updateLocks = ConcurrentHashMap<String, Mutex>()

/**
 * Calls [MangaSource.getMangaUpdate], but never twice at the same time for the same [manga], which newer
 * extensions refuse with an error. What's in the returned update can be fetched at the same time.
 */
suspend fun MangaSource.fetchMangaUpdate(
    manga: SManga,
    fetchDetails: Boolean,
    fetchChapters: Boolean,
): SMangaUpdate {
    return updateLocks.getOrPut("$id/${manga.url}") { Mutex() }.withLock {
        getMangaUpdate(manga, emptyList(), fetchDetails, fetchChapters)
    }
}

/**
 * Fetches only the updated details of the [manga].
 */
suspend fun MangaSource.fetchMangaDetailsUpdate(manga: SManga): SManga {
    return fetchMangaUpdate(manga, fetchDetails = true, fetchChapters = false).manga()
}

/**
 * Fetches only the available chapters of the [manga].
 */
suspend fun MangaSource.fetchChapterListUpdate(manga: SManga): List<SChapter> {
    return fetchMangaUpdate(manga, fetchDetails = false, fetchChapters = true).chapters()
}
