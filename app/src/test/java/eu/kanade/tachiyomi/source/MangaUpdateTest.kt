package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.concurrent.ConcurrentHashMap

class MangaUpdateTest {

    private val manga = SManga.create().apply {
        url = "/series/1"
        title = "Centuria"
    }
    private val chapter = SChapter.create().apply {
        url = "/chapter/1"
        name = "Chapter 1"
    }

    /** Refuses a second call like the extensions do. */
    private inner class GuardedSource : MangaSource {
        override val id = 1L
        override val name = "Guarded"
        private val running = ConcurrentHashMap<String, Boolean>()

        override suspend fun getMangaUpdate(
            manga: SManga,
            chapters: List<SChapter>,
            fetchDetails: Boolean,
            fetchChapters: Boolean,
        ): SMangaUpdate {
            check(running.putIfAbsent(manga.url, true) == null) { "must not be called concurrently for same manga" }
            try {
                delay(100)
                return SMangaUpdate(manga, listOf(chapter))
            } finally {
                running.remove(manga.url)
            }
        }
    }

    private inner class OldSource : MangaSource {
        override val id = 2L
        override val name = "Old"

        override suspend fun getMangaDetails(manga: SManga): SManga {
            delay(100)
            return manga.apply { title = "Changed" }
        }

        override suspend fun getChapterList(manga: SManga): List<SChapter> {
            delay(100)
            assertEquals("Centuria", manga.title)
            return listOf(chapter)
        }
    }

    @Test
    fun `calls an extension once at a time for a manga`() = runTest {
        val source = GuardedSource()
        val chapters = List(5) { async { source.fetchChapterListUpdate(manga) } }.awaitAll()
        val update = async { source.fetchMangaUpdate(manga, fetchDetails = true, fetchChapters = true) }
        val details = async { source.fetchMangaDetailsUpdate(manga) }
        assertEquals(List(5) { listOf(chapter) }, chapters)
        assertEquals("Centuria", details.await().title)
        assertEquals(listOf(chapter), update.await().chapters())
    }

    @Test
    fun `fetches both at the same time with older extensions`() = runTest {
        val update = OldSource().fetchMangaUpdate(manga, fetchDetails = true, fetchChapters = true)
        val details = async { update.manga() }
        val chapters = async { update.chapters() }
        assertEquals("Changed", details.await().title)
        assertEquals(listOf(chapter), chapters.await())
        assertEquals(100, currentTime)
    }
}
