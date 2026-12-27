package tachiyomi.source.local.io.anime

import com.hippo.unifile.UniFile
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.source.local.io.EntryFolders

actual class LocalAnimeSourceFileSystem(
    private val storageManager: StorageManager,
) {

    actual fun getFilesInBaseDirectory(): List<UniFile> {
        val local = storageManager.getLocalAnimeSourceDirectories().flatMap { it.listFiles().orEmpty().toList() }
        return local + storageManager.getEntryDirectories().flatMap { EntryFolders.find(it, EntryFolders.Kind.ANIME) }
    }

    actual fun getAnimeDirectory(name: String): UniFile? {
        return getAnimeDirectories(name).firstOrNull()
    }

    actual fun getAnimeDirectories(name: String): List<UniFile> {
        val entryDirectories = storageManager.getEntryDirectories()
        return (storageManager.getLocalAnimeSourceDirectories() + entryDirectories)
            .mapNotNull { base -> base.findFile(name)?.takeIf { it.isDirectory } } +
            // The files can also be directly in the folder that was chosen
            entryDirectories.filter { it.name == name }
    }

    actual fun getFilesInAnimeDirectory(name: String): List<UniFile> {
        val directories = getAnimeDirectories(name)
        val files = directories.flatMap { it.listFiles().orEmpty().toList() }
        return if (directories.size > 1) files.distinctBy { it.name } else files
    }

    actual fun findFile(path: String): UniFile? {
        val (name, file) = path.split('/', limit = 2)
        return getAnimeDirectories(name).firstNotNullOfOrNull { it.findFile(file) }
    }
}
