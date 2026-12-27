package eu.kanade.tachiyomi.data.download.anime

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import app.anizero.mac.MacDirs
import com.hippo.unifile.UniFile
import kotlinx.serialization.json.Json
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.storage.service.StorageManager
import java.io.File

/** Finds videos that were downloaded with another app, which saves them where it wants to. */
class ExternalVideoFinder(
    @Suppress("UNUSED_PARAMETER") context: Context,
    private val storageManager: StorageManager,
) {
    /** Remembers what the other app was asked to download, as the anime and episode may be renamed. */
    fun save(episodeDir: UniFile, video: ExternalVideo) {
        try {
            val file = episodeDir.createFile(INFO_FILE) ?: return
            file.openOutputStream().use { it.write(Json.encodeToString(video).toByteArray()) }
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Failed to save the info of an external download" }
        }
    }

    /** @param default used for downloads that were started before there was a file with the info. */
    fun find(episodeDir: UniFile, default: ExternalVideo): Uri? {
        val matcher = ExternalVideoMatcher(read(episodeDir) ?: default)
        return try {
            // Some apps let the user choose the folder of the episode, and make another one in there
            val inEpisode = list(episodeDir, "", MAX_DEPTH) { true }
            inEpisode.firstOrNull { it.isVideo }?.value
                ?: matcher.find(listStorage(matcher))
                ?: matcher.find(listMediaStore())
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to look for an external download" }
            null
        }
    }

    private fun read(episodeDir: UniFile): ExternalVideo? = try {
        episodeDir.findFile(INFO_FILE)?.openInputStream()?.use {
            Json.decodeFromString<ExternalVideo>(it.readBytes().decodeToString())
        }
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "Failed to read the info of an external download" }
        null
    }

    /** The folders of the app, which can be used without a permission. */
    private fun listStorage(matcher: ExternalVideoMatcher): List<ExternalVideoMatcher.Candidate<Uri>> {
        val (folders, files) = storageManager.getBaseDirectories()
            .flatMap { it.listFiles().orEmpty().toList() }
            .partition { it.isDirectory }
        return files.mapNotNull { it.candidate("") } +
            folders.filter { it.name !in StorageManager.APP_DIRECTORIES }
                .flatMap { list(it, "", MAX_DEPTH, matcher::mayContain) }
    }

    private fun list(
        folder: UniFile,
        path: String,
        depth: Int,
        filter: (String) -> Boolean,
    ): List<ExternalVideoMatcher.Candidate<Uri>> = folder.listFiles().orEmpty().flatMap { file ->
        val name = file.name ?: return@flatMap emptyList()
        when {
            !file.isDirectory -> listOfNotNull(file.candidate(path))
            // Everything in the folder of a torrent belongs to it
            depth > 1 && filter(name) -> list(file, "$path$name/", depth - 1) { true }
            else -> emptyList()
        }
    }

    private fun UniFile.candidate(path: String) =
        name?.let { ExternalVideoMatcher.Candidate(path + it, uri) { length() } }

    /** Where browsers and other apps save downloads. */
    private fun listMediaStore(): List<ExternalVideoMatcher.Candidate<Uri>> =
        listOf("Downloads", "Movies").map { File(MacDirs.home, it) }.flatMap { folder ->
            folder.walk().maxDepth(MAX_DEPTH).filter { it.isFile }.map { file ->
                ExternalVideoMatcher.Candidate(file.path.trimStart('/'), file.toUri()) { file.length() }
            }
        }

    companion object {
        private const val INFO_FILE = "external.json"
        private const val MAX_DEPTH = 3
    }
}
