package tachiyomi.source.local.io.anime

import com.hippo.unifile.UniFile

/** The anime can be in several folders, and the files of one anime as well. */
expect class LocalAnimeSourceFileSystem {

    fun getFilesInBaseDirectory(): List<UniFile>

    /** @return the first of [getAnimeDirectories], for saving something that belongs to the anime. */
    fun getAnimeDirectory(name: String): UniFile?

    fun getAnimeDirectories(name: String): List<UniFile>

    fun getFilesInAnimeDirectory(name: String): List<UniFile>

    /** @param path starts with the name of the anime. */
    fun findFile(path: String): UniFile?
}
