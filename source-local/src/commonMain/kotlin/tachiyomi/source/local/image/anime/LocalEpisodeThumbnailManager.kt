package tachiyomi.source.local.image.anime

import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import java.io.InputStream

expect class LocalEpisodeThumbnailManager {

    /** Finds the thumbnails in the [files] of an anime, which were already listed. */
    fun findAll(files: List<UniFile>): LocalEpisodeThumbnails

    fun update(anime: SAnime, episode: SEpisode, inputStream: InputStream): UniFile?
}
