package tachiyomi.source.local.image.anime

import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.animesource.model.SEpisode

/** The thumbnails in the folder of an anime, [files] are by their name without extension. */
class LocalEpisodeThumbnails(files: Map<String, UniFile>) {

    private val files = files.mapKeys { (name, _) -> name.lowercase() }

    fun find(episode: SEpisode): UniFile? {
        return files[nameOf(episode).lowercase()]
            // They were named after the title before, which can come from episodes.json
            ?: files["${episode.name}$SUFFIX".lowercase()]
    }

    companion object {
        const val SUFFIX = "-thumbnail"

        /** Its video has the name already, so it's always a valid one. */
        fun nameOf(episode: SEpisode): String {
            return episode.url.substringAfterLast('/').substringBeforeLast('.') + SUFFIX
        }
    }
}
