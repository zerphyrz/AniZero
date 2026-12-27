package tachiyomi.source.local.io.manga

import com.hippo.unifile.UniFile
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.source.local.io.EntryFolders

actual class LocalMangaSourceFileSystem(
    private val storageManager: StorageManager,
) {

    actual fun getFilesInBaseDirectory(): List<UniFile> {
        val local = storageManager.getLocalMangaSourceDirectories().flatMap { it.listFiles().orEmpty().toList() }
        return local + storageManager.getEntryDirectories().flatMap { EntryFolders.find(it, EntryFolders.Kind.MANGA) }
    }

    actual fun getMangaDirectory(name: String): UniFile? {
        return getMangaDirectories(name).firstOrNull()
    }

    actual fun getMangaDirectories(name: String): List<UniFile> {
        val entryDirectories = storageManager.getEntryDirectories()
        return (storageManager.getLocalMangaSourceDirectories() + entryDirectories)
            .mapNotNull { base -> base.findFile(name)?.takeIf { it.isDirectory } } +
            // The files can also be directly in the folder that was chosen
            entryDirectories.filter { it.name == name }
    }

    actual fun getFilesInMangaDirectory(name: String): List<UniFile> {
        val directories = getMangaDirectories(name)
        val files = directories.flatMap { it.listFiles().orEmpty().toList() }
        return if (directories.size > 1) files.distinctBy { it.name } else files
    }

    actual fun findFile(path: String): UniFile? {
        val (name, file) = path.split('/', limit = 2)
        return getMangaDirectories(name).firstNotNullOfOrNull { it.findFile(file) }
    }
}
