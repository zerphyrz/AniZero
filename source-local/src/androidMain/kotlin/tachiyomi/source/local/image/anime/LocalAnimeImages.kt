package tachiyomi.source.local.image.anime

import android.content.Context
import android.os.PowerManager
import androidx.core.content.getSystemService
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.util.storage.toFFmpegString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority
import tachiyomi.core.common.storage.extension
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.source.local.io.anime.LocalAnimeSourceFileSystem
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Makes the images that a local anime doesn't have from its videos. That takes seconds for each video, so
 * it's done one after the other while the anime is shown, and only once: they're saved next to the videos.
 */
class LocalAnimeImages(
    private val context: Context,
    private val fileSystem: LocalAnimeSourceFileSystem,
    private val coverManager: LocalAnimeCoverManager,
    private val backgroundManager: LocalAnimeBackgroundManager,
    private val thumbnailManager: LocalEpisodeThumbnailManager,
) {

    private val mutex = Mutex()

    // Broken videos aren't tried again until the app restarts
    private val failed = ConcurrentHashMap.newKeySet<String>()

    /**
     * @param episodes in the order they get their thumbnail. The first one is also used for the anime.
     * @param onAnimeImages called when [anime] has got a cover or background.
     * @param onThumbnail called when an episode has got its thumbnail.
     */
    suspend fun createMissing(
        anime: SAnime,
        episodes: List<SEpisode>,
        onAnimeImages: suspend (SAnime) -> Unit,
        onThumbnail: suspend (SEpisode) -> Unit,
    ) = withIOContext {
        mutex.withLock {
            val files = fileSystem.getFilesInAnimeDirectory(anime.url)
            val videos = files.associateBy { "${anime.url}/${it.name}" }
            val thumbnails = thumbnailManager.findAll(files)
            var needsCover = coverManager.find(files) == null
            var needsBackground = backgroundManager.find(files) == null

            for (episode in episodes) {
                val video = videos[episode.url] ?: continue
                val existing = thumbnails.find(episode)?.uri?.toString()
                if (existing != null && existing != episode.preview_url) {
                    episode.preview_url = existing
                    onThumbnail(episode)
                }
                val needsThumbnail = existing == null
                if (!needsThumbnail && !needsCover && !needsBackground) continue
                if (video.extension == "torrent" || episode.url in failed) continue

                // The battery matters more then, but the anime shouldn't be without a cover
                val savesPower = context.getSystemService<PowerManager>()?.isPowerSaveMode == true
                if (savesPower && !needsCover && !needsBackground) return@withLock

                val image = File.createTempFile("thumbnail", ".jpg", context.cacheDir)
                try {
                    if (!extractImage(video, image)) {
                        failed += episode.url
                        continue
                    }
                    if (needsCover || needsBackground) {
                        if (needsCover) coverManager.update(anime, image.inputStream())
                        if (needsBackground) backgroundManager.update(anime, image.inputStream())
                        needsCover = false
                        needsBackground = false
                        onAnimeImages(anime)
                    }
                    if (needsThumbnail) {
                        thumbnailManager.update(anime, episode, image.inputStream())
                        onThumbnail(episode)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed += episode.url
                    logcat(LogPriority.ERROR, e) { "Couldn't make an image from ${episode.name}" }
                } finally {
                    image.delete()
                }
            }
        }
    }

    private suspend fun extractImage(video: UniFile, image: File): Boolean {
        val probe = FFprobeKit.executeWithArguments(
            arrayOf(
                "-v",
                "error",
                "-show_entries",
                "format=duration",
                "-of",
                "default=noprint_wrappers=1:nokey=1",
                video.toFFmpegString(context),
            ),
        )
        val duration = probe.allLogsAsString.trim().toFloatOrNull() ?: 0f

        // Decoding only a key frame takes a tenth of the work, but some videos don't have any after the start
        return extractImage(video, image, duration.toInt() / 2, onlyKeyFrames = true) ||
            extractImage(video, image, duration.toInt() / 2, onlyKeyFrames = false)
    }

    private suspend fun extractImage(video: UniFile, image: File, second: Int, onlyKeyFrames: Boolean): Boolean {
        val arguments = listOf("-skip_frame", "nokey", "-noaccurate_seek").filter { onlyKeyFrames } +
            listOf(
                "-ss", "$second",
                "-threads", "1",
                "-i", video.toFFmpegString(context),
                "-an", "-sn", "-dn",
                "-frames:v", "1",
                "-vf", "scale='min($MAX_WIDTH,iw)':-2",
                "-update", "true",
                "-y", image.path,
            )
        suspendCancellableCoroutine { continuation ->
            val session = FFmpegKit.executeWithArgumentsAsync(arguments.toTypedArray()) { continuation.resume(Unit) }
            continuation.invokeOnCancellation { FFmpegKit.cancel(session.sessionId) }
        }
        return image.length() > 0
    }

    private companion object {
        const val MAX_WIDTH = 1280
    }
}
