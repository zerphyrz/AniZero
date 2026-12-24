package eu.kanade.domain.items.episode.interactor

import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.model.SEpisode
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import tachiyomi.domain.entries.anime.model.Anime
import tachiyomi.domain.entries.anime.model.FusedEpisode
import tachiyomi.domain.entries.anime.repository.FusedEpisodeRepository
import tachiyomi.domain.items.episode.interactor.GetEpisodesByAnimeId
import tachiyomi.domain.items.episode.interactor.ShouldUpdateDbEpisode
import tachiyomi.domain.items.episode.model.Episode
import tachiyomi.domain.items.episode.repository.EpisodeRepository
import tachiyomi.domain.library.service.LibraryPreferences

class SyncFusedEpisodesTest {

    private val anime = Anime.create().copy(id = 1L, title = "[Group] Show - 10 [1080p]", fetchInterval = 1)
    private val own = Episode.create().copy(id = 1L, animeId = 1L, url = "own", name = "Show.mkv", episodeNumber = 10.0)
    private val moved = own.copy(id = 2L, url = "moved", episodeNumber = 11.0)

    private val repository = mockk<EpisodeRepository>(relaxed = true) {
        coEvery { addAllEpisodes(any()) } answers { firstArg() }
    }

    private suspend fun sync(fused: List<FusedEpisode>, vararg fromSource: SEpisode): List<Episode> {
        return SyncEpisodesWithSource(
            downloadManager = mockk(relaxed = true),
            downloadProvider = mockk(relaxed = true),
            episodeRepository = repository,
            shouldUpdateDbEpisode = ShouldUpdateDbEpisode(),
            updateAnime = mockk(relaxed = true),
            updateEpisode = mockk(relaxed = true),
            getEpisodesByAnimeId = mockk<GetEpisodesByAnimeId> {
                coEvery { await(any()) } returns listOf(own, moved)
            },
            libraryPreferences = mockk<LibraryPreferences> {
                every { markDuplicateSeenEpisodeAsSeen().get() } returns emptySet()
            },
            fusedEpisodeRepository = mockk<FusedEpisodeRepository> {
                coEvery { getByAnimeId(1L) } returns fused
            },
        ).await(fromSource.toList(), anime, mockk<AnimeSource>(relaxed = true))
    }

    private val fused = listOf(
        FusedEpisode(1L, 10.0, null, null, "Show.mkv", 1.0),
        FusedEpisode(2L, 11.0, "/view/2", "[Group] Show - 11 [1080p]", "Show.mkv", 1.0),
    )

    private fun sEpisode(url: String) = SEpisode.create().apply {
        this.url = url
        name = "Show.mkv"
        episode_number = 1F
        date_upload = 1L
    }

    @Test
    fun `refreshing keeps episodes that were fused into the anime`() = runTest {
        sync(fused, sEpisode("own")) shouldBe emptyList()

        coVerify(exactly = 0) { repository.removeEpisodesWithIds(any()) }
    }

    @Test
    fun `refreshing still removes episodes that weren't fused`() = runTest {
        sync(emptyList(), sEpisode("own"))

        coVerify { repository.removeEpisodesWithIds(listOf(2L)) }
    }

    @Test
    fun `an episode with a changed link keeps the number of its release`() = runTest {
        sync(fused, sEpisode("new-link"))

        coVerify { repository.removeEpisodesWithIds(listOf(1L)) }
        coVerify { repository.addAllEpisodes(match { it.map(Episode::episodeNumber) == listOf(10.0) }) }
    }
}
