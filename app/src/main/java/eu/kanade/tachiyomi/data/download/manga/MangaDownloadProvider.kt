package eu.kanade.tachiyomi.data.download.manga

import android.content.Context
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.MangaSource
import eu.kanade.tachiyomi.util.storage.DiskUtil
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.storage.displayablePath
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.entries.manga.model.Manga
import tachiyomi.domain.items.chapter.model.Chapter
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.i18n.MR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * This class is used to provide the directories where the downloads should be saved.
 * It uses the following path scheme: /<root downloads dir>/<source name>/<manga>/<chapter>
 *
 * @param context the application context.
 */
class MangaDownloadProvider(
    private val context: Context,
    private val storageManager: StorageManager = Injekt.get(),
) {

    private val downloadsDir: UniFile?
        get() = storageManager.getDownloadsDirectory()

    /**
     * Returns the download directory for a manga. For internal use only.
     *
     * @param mangaTitle the title of the manga to query.
     * @param source the source of the manga.
     */
    internal fun getMangaDir(mangaTitle: String, source: MangaSource): UniFile {
        try {
            return downloadsDir!!
                .createDirectory(getSourceDirName(source))!!
                .createDirectory(getMangaDirName(mangaTitle))!!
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

    /**
     * Returns the download directories for a source that exist, there can be one in every storage folder.
     *
     * @param source the source to query.
     */
    fun findSourceDirs(source: MangaSource): List<UniFile> {
        val name = getSourceDirName(source)
        return storageManager.getDownloadsDirectories().mapNotNull { it.findFile(name) }
    }

    /**
     * Returns the download directories for a manga that exist, there can be one in every storage folder.
     *
     * @param mangaTitle the title of the manga to query.
     * @param source the source of the manga.
     */
    fun findMangaDirs(mangaTitle: String, source: MangaSource): List<UniFile> {
        val name = getMangaDirName(mangaTitle)
        return findSourceDirs(source).mapNotNull { it.findFile(name) }
    }

    /**
     * Returns the download directory for a chapter if it exists.
     *
     * @param chapterName the name of the chapter to query.
     * @param chapterScanlator scanlator of the chapter to query
     * @param mangaTitle the title of the manga to query.
     * @param source the source of the chapter.
     */
    fun findChapterDir(
        chapterName: String,
        chapterScanlator: String?,
        mangaTitle: String,
        source: MangaSource,
    ): UniFile? {
        return findChapter(chapterName, chapterScanlator, mangaTitle, source)?.chapterDir
    }

    /** A downloaded chapter, and the directories it's in. */
    class FoundChapter(val sourceDir: UniFile, val mangaDir: UniFile, val chapterDir: UniFile)

    /** The same as [findChapterDir], but also tells which of the directories of the manga it's in. */
    fun findChapter(
        chapterName: String,
        chapterScanlator: String?,
        mangaTitle: String,
        source: MangaSource,
    ): FoundChapter? {
        val mangaName = getMangaDirName(mangaTitle)
        val names = getValidChapterDirNames(chapterName, chapterScanlator).distinct()
        return findSourceDirs(source).firstNotNullOfOrNull { sourceDir ->
            sourceDir.findFile(mangaName)?.let { mangaDir ->
                names.firstNotNullOfOrNull(mangaDir::findFile)?.let { FoundChapter(sourceDir, mangaDir, it) }
            }
        }
    }

    /**
     * Returns the directories of the manga, and those of the chapters that exist. If a chapter is in several
     * storage folders, all of them are returned.
     *
     * @param chapters the chapters to query.
     * @param manga the manga of the chapter.
     * @param source the source of the chapter.
     */
    fun findChapterDirs(
        chapters: List<Chapter>,
        manga: Manga,
        source: MangaSource,
    ): Pair<List<UniFile>, List<UniFile>> {
        val mangaDirs = findMangaDirs(manga.title, source)
        return mangaDirs to chapters.flatMap { chapter ->
            val names = getValidChapterDirNames(chapter.name, chapter.scanlator).distinct()
            mangaDirs.mapNotNull { mangaDir -> names.firstNotNullOfOrNull(mangaDir::findFile) }
        }
    }

    /**
     * Returns the download directory name for a source.
     *
     * @param source the source to query.
     */
    fun getSourceDirName(source: MangaSource): String {
        return DiskUtil.buildValidFilename(source.toString())
    }

    /**
     * Returns the download directory name for a manga.
     *
     * @param mangaTitle the title of the manga to query.
     */
    fun getMangaDirName(mangaTitle: String): String {
        return DiskUtil.buildValidFilename(mangaTitle)
    }

    /**
     * Returns the chapter directory name for a chapter.
     *
     * @param chapterName the name of the chapter to query.
     * @param chapterScanlator scanlator of the chapter to query
     */
    fun getChapterDirName(chapterName: String, chapterScanlator: String?): String {
        val newChapterName = sanitizeChapterName(chapterName)
        return DiskUtil.buildValidFilename(
            when {
                !chapterScanlator.isNullOrBlank() -> "${chapterScanlator}_$newChapterName"
                else -> newChapterName
            },
        )
    }

    /**
     * Return the new name for the chapter (in case it's empty or blank)
     *
     * @param chapterName the name of the chapter
     */
    private fun sanitizeChapterName(chapterName: String): String {
        return chapterName.ifBlank {
            "Chapter"
        }
    }

    fun isChapterDirNameChanged(oldChapter: Chapter, newChapter: Chapter): Boolean {
        return oldChapter.name != newChapter.name ||
            oldChapter.scanlator?.takeIf { it.isNotBlank() } != newChapter.scanlator?.takeIf { it.isNotBlank() }
    }

    /**
     * Returns valid downloaded chapter directory names.
     *
     * @param chapterName the name of the chapter to query.
     * @param chapterScanlator scanlator of the chapter to query
     */
    fun getValidChapterDirNames(chapterName: String, chapterScanlator: String?): List<String> {
        val chapterDirName = getChapterDirName(chapterName, chapterScanlator)
        return buildList(2) {
            // Folder of images
            add(chapterDirName)

            // Archived chapters
            add("$chapterDirName.cbz")
        }
    }
}
