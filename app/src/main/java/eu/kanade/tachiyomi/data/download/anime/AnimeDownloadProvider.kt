package eu.kanade.tachiyomi.data.download.anime

import android.content.Context
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.util.storage.DiskUtil
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.storage.displayablePath
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.entries.anime.model.Anime
import tachiyomi.domain.items.episode.model.Episode
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.i18n.MR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * This class is used to provide the directories where the downloads should be saved.
 * It uses the following path scheme: /<root downloads dir>/<source name>/<anime>/<episode>
 *
 * @param context the application context.
 */
class AnimeDownloadProvider(
    private val context: Context,
    private val storageManager: StorageManager = Injekt.get(),
) {

    private val downloadsDir: UniFile?
        get() = storageManager.getDownloadsDirectory()

    /**
     * Returns the download directory for an anime. For internal use only.
     *
     * @param animeTitle the title of the anime to query.
     * @param source the source of the anime.
     */
    @Synchronized // Two episodes that start at once would create the directory twice
    internal fun getAnimeDir(animeTitle: String, source: AnimeSource): UniFile {
        try {
            return downloadsDir!!
                .createDirectory(getSourceDirName(source))!!
                .createDirectory(getAnimeDirName(animeTitle))!!
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, e) { "Invalid download directory" }
            throw Exception(
                context.stringResource(
                    MR.strings.invalid_location,
                    downloadsDir?.displayablePath ?: "",
                ),
            )
        }
    }

    /** The same as [getAnimeDir], but in a directory from [findSourceDirs]. */
    @Synchronized
    internal fun createAnimeDir(animeTitle: String, sourceDir: UniFile): UniFile? {
        return sourceDir.createDirectory(getAnimeDirName(animeTitle))
    }

    /**
     * Returns the download directories for a source that exist, there can be one in every storage folder.
     *
     * @param source the source to query.
     */
    fun findSourceDirs(source: AnimeSource): List<UniFile> {
        val name = getSourceDirName(source)
        return storageManager.getDownloadsDirectories().mapNotNull { it.findFile(name) }
    }

    /**
     * Returns the download directories for an anime that exist, there can be one in every storage folder.
     *
     * @param animeTitle the title of the anime to query.
     * @param source the source of the anime.
     */
    fun findAnimeDirs(animeTitle: String, source: AnimeSource): List<UniFile> {
        val name = getAnimeDirName(animeTitle)
        return findSourceDirs(source).mapNotNull { it.findFile(name) }
    }

    /**
     * Returns the download directory for an episode if it exists.
     *
     * @param episodeName the name of the episode to query.
     * @param episodeScanlator scanlator of the episode to query
     * @param animeTitle the title of the anime to query.
     * @param source the source of the episode.
     */
    fun findEpisodeDir(
        episodeName: String,
        episodeScanlator: String?,
        animeTitle: String,
        source: AnimeSource,
    ): UniFile? {
        return findEpisode(episodeName, episodeScanlator, animeTitle, source)?.episodeDir
    }

    /** A downloaded episode, and the directories it's in. */
    class FoundEpisode(val sourceDir: UniFile, val animeDir: UniFile, val episodeDir: UniFile)

    /** The same as [findEpisodeDir], but also tells which of the directories of the anime it's in. */
    fun findEpisode(
        episodeName: String,
        episodeScanlator: String?,
        animeTitle: String,
        source: AnimeSource,
    ): FoundEpisode? {
        val animeName = getAnimeDirName(animeTitle)
        val names = getValidEpisodeDirNames(episodeName, episodeScanlator).distinct()
        return findSourceDirs(source).firstNotNullOfOrNull { sourceDir ->
            sourceDir.findFile(animeName)?.let { animeDir ->
                names.firstNotNullOfOrNull(animeDir::findFile)?.let { FoundEpisode(sourceDir, animeDir, it) }
            }
        }
    }

    /**
     * Returns the directories of the anime, and those of the episodes that exist. If an episode is in several
     * storage folders, all of them are returned.
     *
     * @param episodes the episodes to query.
     * @param anime the anime of the episode.
     * @param source the source of the episode.
     */
    fun findEpisodeDirs(
        episodes: List<Episode>,
        anime: Anime,
        source: AnimeSource,
    ): Pair<List<UniFile>, List<UniFile>> {
        val animeDirs = findAnimeDirs(anime.title, source)
        return animeDirs to episodes.flatMap { episode ->
            val names = getValidEpisodeDirNames(episode.name, episode.scanlator).distinct()
            animeDirs.mapNotNull { animeDir -> names.firstNotNullOfOrNull(animeDir::findFile) }
        }
    }

    /**
     * Returns the download directory name for a source.
     *
     * @param source the source to query.
     */
    fun getSourceDirName(source: AnimeSource): String {
        return DiskUtil.buildValidFilename(source.toString())
    }

    /**
     * Returns the download directory name for an anime.
     *
     * @param animeTitle the title of the anime to query.
     */
    fun getAnimeDirName(animeTitle: String): String {
        return DiskUtil.buildValidFilename(animeTitle)
    }

    /**
     * Returns the episode directory name for an episode.
     *
     * @param episodeName the name of the episode to query.
     * @param episodeScanlator scanlator of the episode to query
     */
    fun getEpisodeDirName(episodeName: String, episodeScanlator: String?): String {
        val newEpisodeName = sanitizeEpisodeName(episodeName)
        return DiskUtil.buildValidFilename(
            when {
                !episodeScanlator.isNullOrBlank() -> "${episodeScanlator}_$newEpisodeName"
                else -> newEpisodeName
            },
        )
    }

    /**
     * Return the new name for the episode (in case it's empty or blank)
     *
     * @param episodeName the name of the episode
     */
    private fun sanitizeEpisodeName(episodeName: String): String {
        return episodeName.ifBlank {
            "Episode"
        }
    }

    /**
     * Returns the episode directory name for an episode.
     *
     * @param episodeName the name of the episode to query.
     * @param episodeScanlator scanlator of the episode to query
     */
    fun getOldEpisodeDirName(episodeName: String, episodeScanlator: String?): String {
        return DiskUtil.buildValidFilename(
            when {
                episodeScanlator != null -> "${episodeScanlator}_$episodeName"
                else -> episodeName
            },
        )
    }

    fun isEpisodeDirNameChanged(oldEpisode: Episode, newEpisode: Episode): Boolean {
        return oldEpisode.name != newEpisode.name ||
            oldEpisode.scanlator?.takeIf { it.isNotBlank() } != newEpisode.scanlator?.takeIf { it.isNotBlank() }
    }

    /**
     * Returns valid downloaded episode directory names.
     *
     * @param episodeName the name of the episode to query.
     * @param episodeScanlator scanlator of the episode to query
     */
    fun getValidEpisodeDirNames(episodeName: String, episodeScanlator: String?): List<String> {
        val episodeDirName = getEpisodeDirName(episodeName, episodeScanlator)
        val oldEpisodeDirName = getOldEpisodeDirName(episodeName, episodeScanlator)
        return listOf(episodeDirName, oldEpisodeDirName)
    }
}
