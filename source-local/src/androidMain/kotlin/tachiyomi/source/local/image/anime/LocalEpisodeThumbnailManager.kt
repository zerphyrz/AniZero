package tachiyomi.source.local.image.anime

import android.content.Context
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.util.storage.DiskUtil
import tachiyomi.core.common.storage.nameWithoutExtension
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.source.local.io.anime.LocalAnimeSourceFileSystem
import java.io.InputStream

actual class LocalEpisodeThumbnailManager(
    private val context: Context,
    private val fileSystem: LocalAnimeSourceFileSystem,
) {

    actual fun findAll(files: List<UniFile>): LocalEpisodeThumbnails {
        val thumbnails = files.mapNotNull { file ->
            val name = file.nameWithoutExtension ?: return@mapNotNull null
            if (!name.endsWith(LocalEpisodeThumbnails.SUFFIX, ignoreCase = true)) return@mapNotNull null
            if (!ImageUtil.isImage(file.name) { file.openInputStream() }) return@mapNotNull null
            name to file
        }
        return LocalEpisodeThumbnails(thumbnails.toMap())
    }

    actual fun update(anime: SAnime, episode: SEpisode, inputStream: InputStream): UniFile? {
        val directory = fileSystem.getAnimeDirectory(anime.url)
        if (directory == null) {
            inputStream.close()
            return null
        }

        val targetFile = findAll(fileSystem.getFilesInAnimeDirectory(anime.url)).find(episode)
            ?: directory.createFile("${LocalEpisodeThumbnails.nameOf(episode)}.jpg")!!

        inputStream.use { input ->
            targetFile.openOutputStream().use { output ->
                input.copyTo(output)
            }
        }

        DiskUtil.createNoMediaFile(directory, context)

        episode.preview_url = targetFile.uri.toString()
        return targetFile
    }
}
