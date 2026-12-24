package eu.kanade.domain.entries.anime.interactor

import eu.kanade.domain.custominfo.CustomInfo
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.model.FetchType
import eu.kanade.tachiyomi.data.download.anime.AnimeDownloadManager
import eu.kanade.tachiyomi.data.download.anime.model.AnimeDownload
import mihon.domain.source.interactor.UpdateAnimeFromRemote
import tachiyomi.domain.category.anime.interactor.GetAnimeCategories
import tachiyomi.domain.category.anime.interactor.SetAnimeCategories
import tachiyomi.domain.custominfo.model.CustomEntryInfo
import tachiyomi.domain.custominfo.repository.CustomAnimeInfoRepository
import tachiyomi.domain.custominfo.service.ItemMatcher
import tachiyomi.domain.custominfo.service.ReleaseName
import tachiyomi.domain.entries.anime.interactor.GetAnimeByUrlAndSourceId
import tachiyomi.domain.entries.anime.interactor.NetworkToLocalAnime
import tachiyomi.domain.entries.anime.model.Anime
import tachiyomi.domain.entries.anime.model.AnimeUpdate
import tachiyomi.domain.entries.anime.model.FusedEpisode
import tachiyomi.domain.entries.anime.repository.FusedEpisodeRepository
import tachiyomi.domain.items.episode.interactor.GetEpisodesByAnimeId
import tachiyomi.domain.items.episode.model.Episode
import tachiyomi.domain.items.episode.model.EpisodeUpdate
import tachiyomi.domain.items.episode.repository.EpisodeRepository
import tachiyomi.domain.source.anime.service.AnimeSourceManager
import tachiyomi.domain.track.anime.interactor.GetAnimeTracks
import tachiyomi.domain.track.anime.interactor.InsertAnimeTrack
import tachiyomi.source.local.entries.anime.isLocal

/**
 * Puts the episodes of several anime into one of them, with their downloads.
 * Torrent sources have an anime for every episode.
 */
class FuseAnime(
    private val fusedEpisodeRepository: FusedEpisodeRepository,
    private val episodeRepository: EpisodeRepository,
    private val customInfoRepository: CustomAnimeInfoRepository,
    private val getEpisodesByAnimeId: GetEpisodesByAnimeId,
    private val networkToLocalAnime: NetworkToLocalAnime,
    private val updateAnimeFromRemote: UpdateAnimeFromRemote,
    private val updateAnime: UpdateAnime,
    private val getCategories: GetAnimeCategories,
    private val setCategories: SetAnimeCategories,
    private val getTracks: GetAnimeTracks,
    private val insertTrack: InsertAnimeTrack,
    private val sourceManager: AnimeSourceManager,
    private val downloadManager: AnimeDownloadManager,
    private val getAnimeByUrlAndSourceId: GetAnimeByUrlAndSourceId,
) {

    enum class Error {
        /** The anime can't be fused, like those of different sources. */
        Unsupported,
        Downloading,
        MoveFailed,
    }

    class FuseException(val error: Error) : Exception(error.name)

    /**
     * @return the anime that has all the episodes.
     */
    suspend fun fuse(animes: List<Anime>): Anime {
        if (!canFuse(animes)) throw FuseException(Error.Unsupported)

        val source = sourceManager.getOrStub(animes.first().source)
        val episodes = animes.associate { it.id to getEpisodes(it) }
        checkNotDownloading(episodes.values.flatten())

        val fused = animes.associate { anime ->
            anime.id to fusedEpisodeRepository.getByAnimeId(anime.id).associateBy { it.episodeId }
        }
        val numbers = animes.flatMap { anime ->
            val items = episodes.getValue(anime.id)
            items.map { episode ->
                val item = ItemMatcher.Item(episode.id, episode.name, episode.episodeNumber)
                val number = fused.getValue(anime.id)[episode.id]?.number
                    ?: ItemMatcher.getNumber(anime.title, item, isSingle = items.size == 1)
                    ?: episode.episodeNumber
                episode.id to number
            }
        }.toMap()

        // Prefer the one that others were already fused into, or that has nicer info
        val target = animes.minWith(
            compareBy(
                { fused.getValue(it.id).isEmpty() },
                { it.id !in CustomInfo.animes.entries },
                { anime -> episodes.getValue(anime.id).minOfOrNull { numbers.getValue(it.id) } ?: Double.MAX_VALUE },
            ),
        )

        // The number has to be kept when the source is refreshed
        val ownEpisodes = episodes.getValue(target.id).filter { it.id !in fused.getValue(target.id) }
        fusedEpisodeRepository.upsert(
            ownEpisodes.map {
                FusedEpisode(it.id, numbers.getValue(it.id), null, null, it.name, it.episodeNumber)
            },
        )
        ownEpisodes.forEach {
            episodeRepository.updateEpisode(EpisodeUpdate(it.id, episodeNumber = numbers.getValue(it.id)))
        }
        updateAnime.await(
            AnimeUpdate(
                id = target.id,
                episodeFlags = target.episodeFlags and Anime.EPISODE_SORTING_MASK.inv() or
                    Anime.EPISODE_SORTING_NUMBER,
            ),
        )
        setTitle(target)

        val names = episodes.getValue(target.id).mapTo(mutableSetOf()) { it.name to it.scanlator }
        animes.filter { it.id != target.id }.forEach { anime ->
            episodes.getValue(anime.id).forEach { episode ->
                // Downloads are found by the name, so it has to be unique
                val name = sequenceOf(episode.name, anime.title)
                    .plus(generateSequence(2) { it + 1 }.map { "${anime.title} ($it)" })
                    .first { names.add(it to episode.scanlator) }
                if (!downloadManager.moveEpisode(source, episode, anime, target, name)) {
                    throw FuseException(Error.MoveFailed)
                }
                val previous = fused.getValue(anime.id)[episode.id]
                fusedEpisodeRepository.moveIn(
                    FusedEpisode(
                        episodeId = episode.id,
                        number = numbers.getValue(episode.id),
                        animeUrl = previous?.animeUrl ?: anime.url,
                        animeTitle = previous?.animeTitle ?: anime.title,
                        originalName = previous?.originalName ?: episode.name,
                        originalNumber = previous?.originalNumber ?: episode.episodeNumber,
                    ),
                    animeId = target.id,
                    name = name,
                )
            }
            copyCategoriesAndTracks(anime, target)
            if (anime.title != target.title) downloadManager.deleteAnimeDirIfEmpty(anime, source)
            updateAnime.awaitUpdateFavorite(anime.id, favorite = false)
        }
        return target
    }

    /** Puts the episodes and their downloads back into the anime they are from. */
    suspend fun unfuse(anime: Anime) {
        val source = sourceManager.getOrStub(anime.source)
        val fused = fusedEpisodeRepository.getByAnimeId(anime.id)
        val episodes = getEpisodesByAnimeId.await(anime.id).associateBy { it.id }
        checkNotDownloading(episodes.values)

        fused.filter { it.animeUrl != null }.groupBy { it.animeUrl!! }.forEach { (url, fusedEpisodes) ->
            val original = getOriginal(url, fusedEpisodes.first().animeTitle.orEmpty(), anime.source)
            // It has the episodes again if it was opened
            val urls = fusedEpisodes.mapNotNull { episodes[it.episodeId]?.url }
            val duplicates = getEpisodesByAnimeId.await(original.id).filter { it.url in urls }
            checkNotDownloading(duplicates)
            episodeRepository.removeEpisodesWithIds(duplicates.map { it.id })

            fusedEpisodes.forEach { fusedEpisode ->
                moveOut(source, episodes[fusedEpisode.episodeId] ?: return@forEach, fusedEpisode, anime, original)
            }
            updateAnime.awaitUpdateFavorite(original.id, favorite = true)
            setCategories.await(original.id, getCategories.await(anime.id).map { it.id })
        }
        fused.filter { it.animeUrl == null }.forEach { fusedEpisode ->
            val episode = episodes[fusedEpisode.episodeId] ?: return@forEach
            // The source could have changed the name
            fusedEpisodeRepository.moveOut(fusedEpisode.copy(originalName = episode.name), anime.id)
        }

        val info = customInfoRepository.getEntry(anime.id)
        if (info != null && info == CustomEntryInfo(anime.id, title = ReleaseName.parseTitle(anime.title))) {
            customInfoRepository.delete(anime.id)
        }
    }

    private suspend fun moveOut(
        source: AnimeSource,
        episode: Episode,
        fusedEpisode: FusedEpisode,
        anime: Anime,
        original: Anime,
    ) {
        if (!downloadManager.moveEpisode(source, episode, anime, original, fusedEpisode.originalName)) {
            throw FuseException(Error.MoveFailed)
        }
        fusedEpisodeRepository.moveOut(fusedEpisode, original.id)
    }

    /** The anime could have been deleted from the database, as it wasn't in the library. */
    private suspend fun getOriginal(url: String, title: String, sourceId: Long): Anime {
        return getAnimeByUrlAndSourceId.await(url, sourceId)
            ?: networkToLocalAnime.await(Anime.create().copy(url = url, title = title, source = sourceId))
    }

    private suspend fun getEpisodes(anime: Anime): List<Episode> {
        val episodes = getEpisodesByAnimeId.await(anime.id)
        if (episodes.isNotEmpty()) return episodes
        updateAnimeFromRemote.awaitEpisodesUpdate(anime, fetchDetails = true, fetchEpisodes = true).getOrThrow()
        return getEpisodesByAnimeId.await(anime.id)
    }

    private fun checkNotDownloading(episodes: Collection<Episode>) {
        val (failed, active) = episodes.mapNotNull { downloadManager.getQueuedDownloadOrNull(it.id) }
            .partition { it.status == AnimeDownload.State.ERROR }
        if (active.isNotEmpty()) throw FuseException(Error.Downloading)
        // They stay in the queue, and would be downloaded to the wrong anime
        if (failed.isNotEmpty()) downloadManager.cancelQueuedDownloads(failed)
    }

    /** The title of a torrent has the number of its episode, which isn't right for all of them. */
    private suspend fun setTitle(anime: Anime) {
        val info = customInfoRepository.getEntry(anime.id) ?: CustomEntryInfo(anime.id)
        val title = ReleaseName.parseTitle(anime.title)
        if (info.title != null || title == anime.title) return
        customInfoRepository.replace(info.copy(title = title), null)
    }

    private suspend fun copyCategoriesAndTracks(from: Anime, to: Anime) {
        val current = getCategories.await(to.id).map { it.id }
        val added = getCategories.await(from.id).map { it.id } - current.toSet()
        if (added.isNotEmpty()) setCategories.await(to.id, current + added)

        val trackers = getTracks.await(to.id).map { it.trackerId }
        val tracks = getTracks.await(from.id).filter { it.trackerId !in trackers }
        if (tracks.isNotEmpty()) insertTrack.awaitAll(tracks.map { it.copy(animeId = to.id) })
    }

    companion object {
        fun canFuse(animes: List<Anime>): Boolean {
            return animes.size > 1 &&
                animes.distinctBy { it.source }.size == 1 &&
                animes.all { it.fetchType == FetchType.Episodes && !it.isLocal() }
        }
    }
}
