package tachiyomi.source.local.io.manga

import com.hippo.unifile.UniFile

/** The manga can be in several folders, and the files of one manga as well. */
expect class LocalMangaSourceFileSystem {

    fun getFilesInBaseDirectory(): List<UniFile>

    /** @return the first of [getMangaDirectories], for saving something that belongs to the manga. */
    fun getMangaDirectory(name: String): UniFile?

    fun getMangaDirectories(name: String): List<UniFile>

    fun getFilesInMangaDirectory(name: String): List<UniFile>

    /** @param path starts with the name of the manga. */
    fun findFile(path: String): UniFile?
}
