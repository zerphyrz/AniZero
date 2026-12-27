package tachiyomi.source.local.image.manga

import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.model.SManga
import java.io.InputStream

expect class LocalMangaCoverManager {

    fun find(mangaUrl: String): UniFile?

    /** Looks for it in the [files] of the manga, which were already listed. */
    fun find(files: List<UniFile>): UniFile?

    fun update(manga: SManga, inputStream: InputStream): UniFile?
}
