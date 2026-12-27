package tachiyomi.source.local.io

import com.hippo.unifile.UniFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import tachiyomi.core.common.storage.extension
import tachiyomi.domain.storage.service.StorageManager
import java.util.concurrent.ConcurrentHashMap

/**
 * Finds the anime and manga in folders that aren't only for one of them, and which may have others in
 * them that are neither.
 */
object EntryFolders {
    enum class Kind { ANIME, MANGA }

    // A folder that's empty now may get something later, so only those with something in them are remembered
    private val kinds = ConcurrentHashMap<String, Kind>()

    /** @return the folders in [root], and [root] itself if the files are directly in there. */
    fun find(root: UniFile, kind: Kind): List<UniFile> {
        val children = root.listFiles().orEmpty().filter {
            val name = it.name
            !name.isNullOrBlank() && !name.startsWith('.') && name !in StorageManager.DIRECTORIES
        }
        val files = children.filter { kindOf(it) != null }
        val own = root.takeIf { kindOf(files) == kind }
        val folders = runBlocking(Dispatchers.IO) {
            (children - files.toSet())
                .map { async { it.takeIf { kindOfFolder(it) == kind } } }
                .awaitAll()
        }
        return listOfNotNull(own) + folders.filterNotNull()
    }

    private fun kindOfFolder(folder: UniFile): Kind? {
        val key = folder.uri.toString()
        kinds[key]?.let { return it }

        val children = folder.listFiles()?.toList() ?: return null
        val kind = kindOf(children) ?: run {
            // Seasons of an anime, or chapters that are folders of images
            val folders = children.asSequence()
                .filter { it.name?.startsWith('.') == false && !it.isImage() }
                .take(MAX_CHECKED_FILES)
                .mapNotNull { it.listFiles()?.toList() }
                .take(MAX_CHECKED_FOLDERS)
                .toList()
            kindOf(folders.flatten()) ?: Kind.MANGA.takeIf { folders.any { files -> files.any { it.isImage() } } }
        }
        return kind?.also { kinds[key] = it }
    }

    private fun kindOf(files: List<UniFile>): Kind? {
        val found = files.mapNotNullTo(mutableSetOf(), ::kindOf)
        return if (Kind.ANIME in found) Kind.ANIME else found.firstOrNull()
    }

    private fun kindOf(file: UniFile): Kind? = when {
        file.name?.startsWith('.') != false -> null
        ArchiveAnime.isSupported(file) -> Kind.ANIME
        ArchiveManga.isSupported(file) || file.extension.equals("epub", ignoreCase = true) -> Kind.MANGA
        else -> null
    }

    private fun UniFile.isImage() = extension?.lowercase() in IMAGES

    private val IMAGES = setOf("jpg", "jpeg", "png", "webp", "avif", "gif", "heif", "jxl")
    private const val MAX_CHECKED_FILES = 20
    private const val MAX_CHECKED_FOLDERS = 3
}
