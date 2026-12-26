package eu.kanade.tachiyomi.data.stream

import android.content.Context
import androidx.core.net.toUri
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.FFprobeKit
import eu.kanade.tachiyomi.data.cache.AnimeCoverCache
import eu.kanade.tachiyomi.data.download.anime.AnimeDownloadProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.decodeFromStream
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.core.metadata.tachiyomi.AnimeDetails
import tachiyomi.core.metadata.tachiyomi.EpisodeDetails
import tachiyomi.domain.entries.anime.interactor.GetLibraryAnime
import tachiyomi.domain.entries.anime.model.Anime
import tachiyomi.domain.storage.service.StorageManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds

/** The anime this device shares: the chosen folders, the local anime and the downloads. */
class StreamLibrary(
    private val context: Context,
    private val scope: CoroutineScope,
    private val preferences: StreamPreferences = Injekt.get(),
    private val storageManager: StorageManager = Injekt.get(),
    private val downloadProvider: AnimeDownloadProvider = Injekt.get(),
    private val coverCache: AnimeCoverCache = Injekt.get(),
    private val getLibraryAnime: GetLibraryAnime = Injekt.get(),
) : StreamServer.Library {

    data class State(val isScanning: Boolean = false, val animes: Int = 0, val episodes: Int = 0)

    private class Entry(val shared: SharedAnime, val item: StreamAnimeItem, val cover: File?)

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    @Volatile
    private var entries = emptyMap<String, Entry>()

    @Volatile
    private var lastScan = 0L
    private var job: Job? = null

    private val thumbnails = File(context.cacheDir, "stream_covers")
    private val failedThumbnails = ConcurrentHashMap.newKeySet<String>()

    /** Looks for changes, unless that's already happening. */
    @Synchronized
    fun refresh(restart: Boolean = false) {
        if (job?.isActive == true) {
            if (!restart) return
            job?.cancel()
        }
        _state.update { it.copy(isScanning = true) }
        job = scope.launch(Dispatchers.IO) {
            try {
                scan(coroutineContext[Job]!!)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to look for the shared anime" }
            }
            lastScan = System.currentTimeMillis()
            _state.update { it.copy(isScanning = false) }
        }
    }

    private suspend fun scan(job: Job) {
        val base = storageManager.getBaseDirectory()?.uri?.let { StreamNode.of(context, it) }
        val baseFolders = base?.children().orEmpty().filter { it.isDirectory }
        val downloads = baseFolders.find { it.name == "downloads" }
        val chosen = preferences.folders().get().mapNotNull { StreamNode.of(context, it.toUri()) }
        val roots = listOfNotNull(baseFolders.find { it.name == "localanime" }, downloads) + chosen

        // Downloads have no information in their folders, but the app knows them
        val known = getLibraryAnime.await().map { it.anime }
            .associateBy { downloadProvider.getAnimeDirName(it.title) }

        val isFirst = lastScan == 0L
        val found = LinkedHashMap<String, Entry>()
        val animes = StreamScanner(roots).scan { shared ->
            if (!job.isActive) throw CancellationException()
            found[shared.id] = entry(shared, known)
            // There's nothing to show yet, and this can take a while
            if (isFirst) publish(found.toMap())
        }
        failedThumbnails.clear()
        publish(animes.mapNotNull { found[it.id] }.associateBy { it.shared.id })
    }

    private fun publish(new: Map<String, Entry>) {
        entries = new
        _state.update { it.copy(animes = new.size, episodes = new.values.sumOf { it.shared.episodes.size }) }
    }

    private fun entry(shared: SharedAnime, known: Map<String, Anime>): Entry {
        val details = shared.details?.let { readJson<AnimeDetails>(it) }
        val anime = shared.path.lastOrNull()?.let(known::get)
        return Entry(
            shared = shared,
            item = StreamAnimeItem(
                id = shared.id,
                title = details?.title ?: shared.title.takeIf {
                    shared.details != null
                } ?: anime?.title ?: shared.title,
                modified = maxOf(shared.modified, shared.cover?.modified ?: 0, anime?.coverLastModified ?: 0),
                author = details?.author ?: anime?.author,
                artist = details?.artist ?: anime?.artist,
                description = details?.description ?: anime?.description,
                genre = (details?.genre ?: anime?.genre)?.joinToString(),
                status = details?.status ?: anime?.status?.toInt() ?: 0,
            ),
            cover = anime?.let {
                coverCache.getCustomCoverFile(it.id).takeIf(File::exists)
                    ?: coverCache.getCoverFile(it.thumbnailUrl)?.takeIf(File::exists)
            },
        )
    }

    private inline fun <reified T> readJson(file: StreamNode): T? = try {
        file.open().use { streamJson.decodeFromStream<T>(it) }
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "Failed to read ${file.name}" }
        null
    }

    override fun list(): List<StreamAnimeItem> {
        if (lastScan == 0L) {
            // Whoever asks waits a bit for the first scan, and gets what was found so far if it takes longer
            val running = synchronized(this) { job }
            runBlocking { withTimeoutOrNull(FIRST_SCAN_TIMEOUT) { running?.join() } }
        } else if (System.currentTimeMillis() - lastScan > REFRESH_INTERVAL) {
            refresh()
        }
        return entries.values.map { it.item }
    }

    override fun details(id: String): StreamAnimeDetails? {
        val entry = entries[id] ?: return null
        val names = entry.shared.episodeDetails?.let { readJson<List<EpisodeDetails>>(it) }.orEmpty()
        return StreamAnimeDetails(
            anime = entry.item,
            episodes = entry.shared.episodes.map { episode ->
                val info = names.find { abs(it.episode_number - episode.number) < 0.0001 }
                StreamEpisodeItem(
                    id = episode.id,
                    name = info?.name ?: episode.name,
                    number = episode.number,
                    fileName = episode.file.name,
                    modified = episode.file.modified,
                    scanlator = info?.scanlator,
                    summary = info?.summary,
                )
            },
        )
    }

    override fun find(animeId: String, episodeId: String): SharedEpisode? {
        return entries[animeId]?.shared?.episodes?.find { it.id == episodeId }
    }

    override fun openCover(id: String): Pair<InputStream, Long>? {
        val entry = entries[id] ?: return null
        entry.shared.cover?.let {
            try {
                val stream = it.open()
                return stream to stream.channel.size()
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Failed to open a cover" }
            }
        }
        val file = entry.cover?.takeIf(File::exists) ?: thumbnail(entry.shared) ?: return null
        return file.inputStream() to file.length()
    }

    /** A frame of the first episode. One at a time, it takes all the processor can do. */
    private fun thumbnail(anime: SharedAnime): File? {
        val file = File(thumbnails, "${anime.id}.jpg")
        if (file.length() > 0) return file
        if (anime.id in failedThumbnails) return null
        return synchronized(thumbnails) {
            if (file.length() > 0) return file
            thumbnails.mkdirs()
            val temporary = File(thumbnails, "${anime.id}.tmp.jpg")
            try {
                val video = anime.episodes.last().file
                val duration = FFprobeKit.executeWithArguments(
                    arrayOf(
                        "-v",
                        "error",
                        "-show_entries",
                        "format=duration",
                        "-of",
                        "default=noprint_wrappers=1:nokey=1",
                        video.ffmpegInput(),
                    ),
                ).allLogsAsString.trim().toDoubleOrNull() ?: 0.0
                FFmpegKit.executeWithArguments(
                    arrayOf(
                        "-ss", "${(duration / 3).toInt()}", "-i", video.ffmpegInput(), "-frames:v", "1",
                        "-vf", "scale=-2:480,crop=min(iw\\,320):480", "-update", "true", "-y", temporary.path,
                    ),
                )
                if (temporary.length() > 0 && temporary.renameTo(file)) return file
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Failed to create a cover" }
            }
            temporary.delete()
            failedThumbnails += anime.id
            null
        }
    }

    private fun StreamNode.ffmpegInput(): String = when (this) {
        is FileStreamNode -> key
        else -> FFmpegKitConfig.getSafParameterForRead(context, (this as DocumentStreamNode).uri)
    }

    private companion object {
        val FIRST_SCAN_TIMEOUT = 40.seconds
        const val REFRESH_INTERVAL = 30_000L
    }
}
