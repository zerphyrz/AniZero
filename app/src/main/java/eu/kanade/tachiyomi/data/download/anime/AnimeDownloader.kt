package eu.kanade.tachiyomi.data.download.anime

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.core.net.toUri
import aniyomi.core.common.torrent.ProxyMode
import aniyomi.core.common.torrent.TorrentFileIndex
import aniyomi.core.common.torrent.TorrentFileSelector
import aniyomi.core.common.torrent.TorrentLink
import aniyomi.core.common.torrent.TorrentPreferences
import aniyomi.core.common.torrent.TorrentServerApi
import aniyomi.core.common.torrent.TorrentServerUtils
import aniyomi.core.common.torrent.model.Torrent
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.Level
import com.arthenica.ffmpegkit.LogCallback
import com.arthenica.ffmpegkit.LogRedirectionStrategy
import com.arthenica.ffmpegkit.StatisticsCallback
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.animesource.UnmeteredSource
import eu.kanade.tachiyomi.animesource.model.HttpServer
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.data.download.anime.model.AnimeDownload
import eu.kanade.tachiyomi.data.library.anime.AnimeLibraryUpdateNotifier
import eu.kanade.tachiyomi.data.notification.NotificationHandler
import eu.kanade.tachiyomi.data.torrent.InvalidTorrentException
import eu.kanade.tachiyomi.data.torrent.TorrentDownloadEngine
import eu.kanade.tachiyomi.data.torrent.TorrentFileTransfer
import eu.kanade.tachiyomi.data.torrent.TorrentSpaceException
import eu.kanade.tachiyomi.data.torrent.TorrentStalledException
import eu.kanade.tachiyomi.data.torrent.service.TorrentServerController
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.anime.isSourceForTorrents
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.player.loader.EpisodeLoader
import eu.kanade.tachiyomi.ui.player.loader.HosterLoader
import eu.kanade.tachiyomi.util.storage.DiskUtil
import eu.kanade.tachiyomi.util.storage.toFFmpegString
import eu.kanade.tachiyomi.util.system.copyToClipboard
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.suspendCancellableCoroutine
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.storage.extension
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.lang.withUIContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.entries.anime.model.Anime
import tachiyomi.domain.items.episode.model.Episode
import tachiyomi.domain.source.anime.service.AnimeSourceManager
import tachiyomi.i18n.aniyomi.AYMR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import uy.kohesive.injekt.injectLazy
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration.Companion.minutes

/**
 * This class is the one in charge of downloading episodes.
 *
 * Its queue contains the list of episodes to download. In order to download them, the downloader
 * subscription must be running and the list of episodes must be sent to them by [downloaderJob].
 *
 * The queue manipulation must be done in one thread (currently the main thread) to avoid unexpected
 * behavior, but it's safe to read it from multiple threads.
 */
class AnimeDownloader(
    private val context: Context,
    private val provider: AnimeDownloadProvider,
    private val cache: AnimeDownloadCache,
    private val sourceManager: AnimeSourceManager = Injekt.get(),
    private val torrentServerApi: TorrentServerApi = Injekt.get(),
    private val torrentServerUtils: TorrentServerUtils = Injekt.get(),
    private val torrentEngine: TorrentDownloadEngine = Injekt.get(),
    private val torrentPreferences: TorrentPreferences = Injekt.get(),
) {
    /**
     * Store for persisting downloads across restarts.
     */
    private val store = AnimeDownloadStore(context)

    /**
     * Queue where active downloads are kept.
     */
    private val _queueState = MutableStateFlow<List<AnimeDownload>>(emptyList())
    val queueState = _queueState.asStateFlow()

    /**
     * Notifier for the downloader state and progress.
     */
    private val notifier by lazy { AnimeDownloadNotifier(context) }

    /**
     * Coroutine scope used for download job scheduling
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Job object for download queue management
     */
    private var downloaderJob: Job? = null

    /** Completed when the queue has the downloads that were left when the app was closed. */
    val isRestored = CompletableDeferred<Unit>()

    /**
     * Preference for user's choice of external downloader
     */
    private val preferences: DownloadPreferences by injectLazy()

    /**
     * Whether the downloader is running.
     */
    val isRunning: Boolean
        get() = downloaderJob?.isActive ?: false

    init {
        scope.launch {
            // Waits for the sources
            addAllToQueue(store.restore())
            isRestored.complete(Unit)
        }
    }

    /**
     * Starts the downloader. It doesn't do anything if it's already running or there isn't anything
     * to download.
     *
     * @return true if the downloader is started, false otherwise.
     */
    fun start(): Boolean {
        if (isRunning || queueState.value.isEmpty()) {
            return false
        }

        val pending = queueState.value.filter { it.status != AnimeDownload.State.DOWNLOADED }
        pending.forEach { if (it.status != AnimeDownload.State.QUEUE) it.status = AnimeDownload.State.QUEUE }

        launchDownloaderJob()

        return pending.isNotEmpty()
    }

    /**
     * Stops the downloader.
     */
    fun stop(reason: String? = null) {
        cancelDownloaderJob()
        queueState.value
            .filter { it.status == AnimeDownload.State.DOWNLOADING }
            .forEach { it.status = AnimeDownload.State.ERROR }

        if (reason != null) {
            notifier.onWarning(reason)
            return
        }

        if (queueState.value.isNotEmpty()) {
            notifier.onPaused()
        } else {
            notifier.onComplete()
        }

        AnimeDownloadJob.stop(context)
    }

    /**
     * Pauses the downloader
     */
    fun pause() {
        cancelDownloaderJob()
        queueState.value
            .filter { it.status == AnimeDownload.State.DOWNLOADING }
            .forEach { it.status = AnimeDownload.State.QUEUE }
    }

    /**
     * Removes everything from the queue.
     */
    fun clearQueue() {
        cancelDownloaderJob()

        internalClearQueue()
        notifier.dismissProgress()
        cleanUpTorrents()
    }

    /**
     * Prepares the jobs to start downloading.
     */
    private fun launchDownloaderJob() {
        if (isRunning) return

        downloaderJob = scope.launch {
            val activeDownloadsFlow = combine(
                queueState,
                preferences.numberOfDownloads().changes(),
                ::Pair,
            ).transformLatest { (queue, slots) ->
                while (true) {
                    val activeDownloads = queue
                        .filter {
                            it.status.value <= AnimeDownload.State.DOWNLOADING.value
                        } // Ignore completed downloads, leave them in the queue
                        .take(slots.coerceAtLeast(1))
                    emit(activeDownloads)

                    if (activeDownloads.isEmpty()) break

                    // Suspend until a download enters the ERROR state
                    val activeDownloadsErroredFlow =
                        combine(activeDownloads.map(AnimeDownload::statusFlow)) { states ->
                            states.contains(AnimeDownload.State.ERROR)
                        }.filter { it }
                    activeDownloadsErroredFlow.first()
                }

                if (areAllAnimeDownloadsFinished()) stop()
            }.distinctUntilChanged()

            // Use supervisorScope to cancel child jobs when the downloader job is cancelled
            supervisorScope {
                val downloadJobs = mutableMapOf<AnimeDownload, Job>()

                activeDownloadsFlow.collectLatest { activeDownloads ->
                    val downloadJobsToStop = downloadJobs.filter { it.key !in activeDownloads }
                    downloadJobsToStop.forEach { (download, job) ->
                        job.cancel()
                        downloadJobs.remove(download)
                        // Fewer downloads allowed at once, or moved down the queue
                        if (download.status == AnimeDownload.State.DOWNLOADING) {
                            download.status = AnimeDownload.State.QUEUE
                        }
                    }

                    val downloadsToStart = activeDownloads.filter { it !in downloadJobs }
                    downloadsToStart.forEach { download ->
                        downloadJobs[download] = launchDownloadJob(download)
                    }
                }
            }
        }
    }

    /**
     * Launch the job responsible for download a single video
     */
    private fun CoroutineScope.launchDownloadJob(download: AnimeDownload) = launchIO {
        // This try-catch manages the job cancellation
        try {
            downloadEpisode(download)

            // Remove successful download from queue
            if (download.status == AnimeDownload.State.DOWNLOADED) {
                removeFromQueue(download)
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
            notifier.onError(e.message)
            stop()
        }
    }

    /**
     * Destroys the downloader subscriptions.
     */
    private fun cancelDownloaderJob() {
        downloaderJob?.cancel()
        downloaderJob = null
    }

    /**
     * Creates a download object for every episode and adds them to the downloads queue.
     *
     * @param anime the anime of the episodes to download.
     * @param episodes the list of episodes to download.
     * @param autoStart whether to start the downloader after enqueing the episodes.
     */
    fun queueEpisodes(
        anime: Anime,
        episodes: List<Episode>,
        autoStart: Boolean,
        changeDownloader: Boolean = false,
        video: Video? = null,
    ) {
        if (episodes.isEmpty()) return

        val source = sourceManager.get(anime.source) as? AnimeHttpSource ?: return

        val episodesToQueue = episodes.asSequence()
            // Filter out those already downloaded.
            .filter { provider.findEpisodeDir(it.name, it.scanlator, anime.title, source) == null }
            // Add episodes to queue from the start.
            .sortedByDescending { it.sourceOrder }
            // Filter out those already enqueued.
            .filter { episode -> queueState.value.none { it.episode.id == episode.id } }
            // Create a download for each one.
            .map { AnimeDownload(source, anime, it, changeDownloader, video) }
            .toList()

        if (episodesToQueue.isNotEmpty()) {
            addAllToQueue(episodesToQueue)

            // Start downloader if needed. Failed or interrupted downloads stay in the queue, so it may be
            // stopped even though the queue wasn't empty
            if (autoStart && !isRunning) {
                val queuedDownloads =
                    queueState.value.count { it: AnimeDownload -> it.source !is UnmeteredSource }
                val maxDownloadsFromSource = queueState.value
                    .groupBy { it.source }
                    .filterKeys { it !is UnmeteredSource }
                    .maxOfOrNull { it.value.size }
                    ?: 0
                // TODO: show warnings in stable
                if (
                    queuedDownloads > DOWNLOADS_QUEUED_WARNING_THRESHOLD ||
                    maxDownloadsFromSource > EPISODES_PER_SOURCE_QUEUE_WARNING_THRESHOLD
                ) {
                    notifier.onWarning(
                        context.stringResource(AYMR.strings.download_queue_size_warning),
                        WARNING_NOTIF_TIMEOUT_MS,
                        NotificationHandler.openUrl(
                            context,
                            AnimeLibraryUpdateNotifier.HELP_WARNING_URL,
                        ),
                    )
                }
                AnimeDownloadJob.start(context)
            }
        }
    }

    /**
     * Download the video associated with download object
     *
     * @param download the episode to be downloaded.
     */
    private suspend fun downloadEpisode(download: AnimeDownload) {
        val animeDir = provider.getAnimeDir(download.anime.title, download.source)

        val availSpace = DiskUtil.getAvailableStorageSpace(animeDir)
        if (availSpace != -1L && availSpace < MIN_DISK_SPACE) {
            fail(download, context.stringResource(AYMR.strings.download_insufficient_space))
            return
        }

        val episodeDirname = provider.getEpisodeDirName(download.episode.name, download.episode.scanlator)
        val tmpDir = animeDir.createDirectory(episodeDirname + TMP_DIR_SUFFIX)!!

        try {
            if (download.video == null) {
                // Pull video from network and add them to download object
                val hosters = if (isTorrentSource(download.source)) {
                    // These extensions may ask the torrent server what's in a torrent
                    TorrentServerController.use {
                        EpisodeLoader.getHosters(download.episode, download.anime, download.source)
                    }
                } else {
                    EpisodeLoader.getHosters(download.episode, download.anime, download.source)
                }
                if (hosters.isEmpty()) {
                    throw Exception(context.stringResource(AYMR.strings.video_list_empty_error))
                }
                val bestVideo = HosterLoader.getBestVideo(download.source, hosters)
                    ?: throw Exception(context.stringResource(AYMR.strings.video_list_empty_error))
                download.video = bestVideo
            }

            withIOContext {
                getOrDownloadVideoFile(download, tmpDir)
            }

            if (!isDownloadSuccessful(download, tmpDir)) {
                fail(download, context.stringResource(AYMR.strings.download_file_missing))
                return
            }

            val filename = DiskUtil.buildValidFilename("${download.anime.title} - ${download.episode.name}")
            tmpDir.findFile("${filename}_tmp.mkv")?.delete()
            tmpDir.renameTo(episodeDirname)

            cache.addEpisode(episodeDirname, animeDir, download.anime)

            DiskUtil.createNoMediaFile(tmpDir, context)
            download.externalInfo?.write(tmpDir)

            download.status = AnimeDownload.State.DOWNLOADED
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            // If the video threw, it will resume here
            logcat(LogPriority.ERROR, error)
            fail(download, error.reason())
        }
    }

    /**
     * Marks [download] as failed and says why. The notification is easy to miss or turned off, so it's
     * also shown on the screen and in the queue.
     */
    private suspend fun fail(download: AnimeDownload, reason: String) {
        download.error = reason
        notifier.onError(reason, download.episode.name, download.anime.title, download.anime.id)
        withUIContext { context.toast(reason, Toast.LENGTH_LONG) }
        // Last, as it frees the slot of this download, which cancels its job
        download.status = AnimeDownload.State.ERROR
    }

    private fun Throwable.reason(): String = message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName

    /**
     * Gets the video file if already downloaded, otherwise downloads it
     *
     * @param download the download of the video.
     * @param tmpDir the temporary directory of the download.
     */
    private suspend fun getOrDownloadVideoFile(
        download: AnimeDownload,
        tmpDir: UniFile,
    ) {
        val video = download.video!!

        video.status = Video.State.LOAD_VIDEO

        var progressJob: Job? = null
        var httpServer: HttpServer? = null

        // Get filename from download info
        val filename = DiskUtil.buildValidFilename(download.episode.name)

        // Delete temp file if it exists
        tmpDir.findFile("$filename.tmp")?.delete()

        // Try to find the video file
        val videoFile = tmpDir.listFiles()?.firstOrNull { it.name!!.startsWith("$filename.mkv") }

        try {
            // If the video is already downloaded, do nothing. Otherwise download from network
            val file = when {
                videoFile != null -> videoFile
                else -> {
                    notifier.onProgressChange(download)

                    download.status = AnimeDownload.State.DOWNLOADING
                    download.progress = 0
                    download.error = null

                    // If videoFile is not existing then download it
                    if (preferences.useExternalDownloader().get() == download.changeDownloader) {
                        progressJob = scope.launch {
                            while (download.status == AnimeDownload.State.DOWNLOADING) {
                                delay(500)
                                notifier.onProgressChange(download)
                            }
                        }

                        // Start and set http server if needed
                        if (video.usesHttpServer()) {
                            httpServer = download.source.createHttpServer()
                            httpServer?.start()
                            download.video = download.video?.copyHttpServer(httpServer?.listeningPort ?: 0)
                        }

                        downloadVideo(download, tmpDir, filename)
                    } else {
                        if (download.video!!.usesHttpServer()) {
                            val (success, port) = MainActivity.startHttpServerService(context, download.source.id)
                            if (!success) throw Exception("Failed to start server")
                            download.video = download.video!!.copyHttpServer(port)
                        }

                        val betterFileName = DiskUtil.buildValidFilename(
                            "${download.anime.title} - ${download.episode.name}",
                        )
                        // External downloaders save where they're set to, under a name of their own for
                        // torrents. Remember what they got, so the video can be found and played later
                        download.externalInfo = ExternalDownloadInfo.of(
                            videoUrl = download.video!!.videoUrl,
                            names = listOf(betterFileName, download.video!!.videoTitle),
                        )
                        downloadVideoExternal(
                            video = download.video!!,
                            source = download.source,
                            tmpDir = tmpDir,
                            filename = betterFileName,
                        )
                    }
                }
            }

            video.videoUrl = file.uri.path ?: ""
            download.progress = 100
            video.status = Video.State.READY
            httpServer?.stop()
            progressJob?.cancel()
        } catch (e: Exception) {
            httpServer?.stop()
            if (e is CancellationException) throw e
            video.status = Video.State.ERROR
            progressJob?.cancel()
            // Without this the caller only sees that the file is missing
            throw e
        }
    }

    /**
     * Define a retry routine in order to accommodate some errors that can be raised
     *
     * @param download the download reference
     * @param tmpDir the directory where placing the file
     * @param filename the name to give to download file
     */
    private suspend fun downloadVideo(
        download: AnimeDownload,
        tmpDir: UniFile,
        filename: String,
    ): UniFile {
        var connections = preferences.connectionsPerDownload().get()
        return flow {
            if (isTorrent(download.video)) {
                emit(torrentDownload(download, tmpDir, filename))
                return@flow
            }

            tmpDir.findFile("$filename.tmp")?.delete()
            val videoFile = tmpDir.createFile("$filename.tmp")!!
            try {
                ffmpegDownload(download, tmpDir, videoFile, filename, connections)
            } catch (e: Exception) {
                videoFile.delete()
                throw e
            }

            emit(videoFile)
        }
            // Retry 3 times, waiting 2, 4 and 8 seconds between attempts.
            .retryWhen { cause, attempt ->
                if (attempt < 3 && cause !is NoPeersException) {
                    // The host may not allow this many connections, so the last attempts use a single one
                    connections = if (attempt == 0L) (connections / 2).coerceAtLeast(1) else 1
                    delay((2L shl attempt.toInt()) * 1000)
                    true
                } else {
                    false
                }
            }
            .flowOn(Dispatchers.IO)
            .first()
    }

    private fun isTorrentSource(source: AnimeHttpSource): Boolean {
        return try {
            source.isSourceForTorrents()
        } catch (_: NullPointerException) {
            false // The extension was uninstalled
        }
    }

    private fun isTorrent(video: Video?): Boolean = video != null && TorrentLink.parse(video.videoUrl) != null

    /**
     * Saves the video from the peers of its torrent. What was downloaded is kept when the download is
     * paused or fails, and continues from there the next time.
     */
    private suspend fun torrentDownload(download: AnimeDownload, tmpDir: UniFile, filename: String): UniFile {
        val video = download.video!!
        val link = TorrentLink.parse(video.videoUrl)!!
        download.isTorrent = true

        // Only the server can use the proxy
        if (torrentPreferences.torrServerProxyMode().get() == ProxyMode.None && TorrentDownloadEngine.isAvailable) {
            try {
                return engineDownload(download, link, tmpDir, filename)
            } catch (_: TorrentSpaceException) {
                logcat(LogPriority.WARN) { "Not enough space to copy the video, saving it while it's downloaded" }
            } catch (_: TorrentStalledException) {
                throw NoPeersException(context.stringResource(AYMR.strings.torrent_error_no_peers))
            } catch (_: InvalidTorrentException) {
                throw IOException(context.stringResource(AYMR.strings.torrent_error_invalid))
            } finally {
                download.bytesPerSecond = 0
                download.peers = 0
            }
        }
        return TorrentServerController.use { serverDownload(download, link, tmpDir, filename) }
    }

    private suspend fun engineDownload(
        download: AnimeDownload,
        link: TorrentLink,
        tmpDir: UniFile,
        filename: String,
    ): UniFile {
        val video = download.video!!
        val source = if (link.isFile) {
            // With the source's client, as its website may need the app's cookies
            val request = GET(link.url, video.headers ?: download.source.headers)
            download.source.client.newCall(request).awaitSuccess().use {
                TorrentDownloadEngine.Source.TorrentFile(it.body.bytes())
            }
        } else {
            TorrentDownloadEngine.Source.Magnet(link.url)
        }

        torrentEngine.cleanUp(queueState.value.mapTo(mutableSetOf()) { it.episode.id })

        val partialName = "$filename.part.tmp"
        torrentEngine.download(
            id = download.episode.id,
            source = source,
            trackers = torrentPreferences.trackers(),
            select = { TorrentFileSelector.select(it, TorrentFileIndex.ServerId(link.index), video.videoTitle) },
            onProgress = {
                download.savedBytes = it.saved
                download.peers = it.peers
                download.bytesPerSecond = it.bytesPerSecond
                if (it.length > 0) download.update(it.saved, it.length, false)
            },
            onDownloaded = { file ->
                download.bytesPerSecond = 0
                tmpDir.findFile(partialName)?.delete()
                val partial = tmpDir.createFile(partialName) ?: throw IOException("Failed to create $partialName")
                file.inputStream().use { input ->
                    partial.openOutputStream().use { output ->
                        val buffer = ByteArray(COPY_BUFFER_SIZE)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                        }
                    }
                }
                if (partial.length() != file.length()) {
                    partial.delete()
                    throw IOException("Failed to save the whole video")
                }
                if (!partial.renameTo("$filename.mkv")) throw IOException("Failed to save $filename.mkv")
                tmpDir.listFiles()?.filter { it.extension == "tmp" }?.forEach { it.delete() }
            },
        )
        return tmpDir.findFile("$filename.mkv") ?: throw IOException("Failed to save $filename.mkv")
    }

    /**
     * Saves the video while the torrent server sends it from start to end. Slower than [engineDownload],
     * but it needs no space for a second copy.
     */
    private suspend fun serverDownload(
        download: AnimeDownload,
        link: TorrentLink,
        tmpDir: UniFile,
        filename: String,
    ): UniFile {
        val video = download.video!!

        suspend fun addTorrent(): Torrent {
            if (link.isFile) {
                try {
                    // With the source's client, as its website may need the app's cookies
                    val request = GET(link.url, video.headers ?: download.source.headers)
                    return download.source.client.newCall(request).awaitSuccess().use {
                        torrentServerApi.uploadTorrent(it.body.byteStream(), video.videoTitle)
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    logcat(LogPriority.WARN, e) { "Failed to get the torrent file, leaving it to the server" }
                }
            }
            return torrentServerApi.addTorrent(link.url, video.videoTitle, "", "", false)
        }

        val torrent = addTorrent()
        val hash = torrent.hash ?: throw IOException(context.stringResource(AYMR.strings.torrent_error_invalid))
        val monitor = scope.launch { monitorTorrent(download, hash) }
        try {
            val file = torrentServerUtils.findTorrentFile(hash, link.index, video.videoTitle)
                ?: throw NoPeersException(context.stringResource(AYMR.strings.torrent_error_no_peers))

            val partialName = "${hash.take(8)}-${file.id}.tmp"
            val partial = tmpDir.findFile(partialName)
                ?: tmpDir.createFile(partialName)
                ?: throw IOException("Failed to create $partialName")
            try {
                TorrentFileTransfer().download(
                    url = { torrentServerUtils.getTorrentPlayLink(torrent.copy(fileStats = listOf(file)), file.id!!) },
                    length = file.length,
                    offset = partial.length(),
                    openOutput = { append -> partial.openOutputStream(append) },
                    beforeRetry = {
                        TorrentServerController.ensureRunning()
                        if (torrentServerApi.getTorrent(hash) == null) addTorrent()
                    },
                ) { saved ->
                    download.savedBytes = saved
                    download.update(saved, file.length, saved == file.length)
                }
            } catch (_: TorrentStalledException) {
                throw NoPeersException(context.stringResource(AYMR.strings.torrent_error_no_peers))
            }

            if (partial.length() != file.length) {
                partial.delete()
                throw IOException("Failed to save the whole video")
            }
            if (!partial.renameTo("$filename.mkv")) throw IOException("Failed to save $filename.mkv")
            tmpDir.listFiles()?.filter { it.extension == "tmp" }?.forEach { it.delete() }
            return partial
        } finally {
            monitor.cancel()
            download.bytesPerSecond = 0
            download.peers = 0
        }
    }

    private suspend fun monitorTorrent(download: AnimeDownload, hash: String) {
        var last = -1L
        while (true) {
            download.peers = try {
                torrentServerApi.getTorrent(hash)?.activePeers ?: 0
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                0
            }
            delay(SPEED_INTERVAL_MS)
            val saved = download.savedBytes
            // The first change is what an earlier attempt already saved
            val current = if (last > 0) (saved - last).coerceAtLeast(0) * 1000 / SPEED_INTERVAL_MS else 0
            download.bytesPerSecond = (download.bytesPerSecond + current) / 2
            last = saved
        }
    }

    // ffmpeg is always on safe mode
    private suspend fun ffmpegDownload(
        download: AnimeDownload,
        tmpDir: UniFile,
        videoFile: UniFile,
        filename: String,
        connections: Int,
    ) {
        val video = download.video!!
        val relay = DownloadStreamRelay(
            client = download.source.client,
            headers = video.headers ?: download.source.headers,
            connections = connections,
        ).open()
        val speedJob = scope.launch { trackSpeed(download, relay) }
        try {
            ffmpegDownload(download, tmpDir, videoFile, filename, relay)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // FFmpeg's error is a consequence of the request the relay gave up on
            throw relay.failure ?: e
        } finally {
            speedJob.cancel()
            download.bytesPerSecond = 0
            relay.stop()
        }
    }

    private suspend fun trackSpeed(download: AnimeDownload, relay: DownloadStreamRelay) {
        var last = relay.bytesReceived
        while (true) {
            delay(SPEED_INTERVAL_MS)
            val received = relay.bytesReceived
            val current = (received - last) * 1000 / SPEED_INTERVAL_MS
            // Smoothed, as segments and chunks arrive in bursts
            download.bytesPerSecond = (download.bytesPerSecond + current) / 2
            last = received
        }
    }

    /** Downloads with FFmpeg, which reads the video's network inputs through [relay]. */
    private suspend fun ffmpegDownload(
        download: AnimeDownload,
        tmpDir: UniFile,
        videoFile: UniFile,
        filename: String,
        relay: DownloadStreamRelay,
    ) {
        val video = download.video!!

        val ffmpegFilename = { videoFile.uri.toFFmpegString(context) }

        FFmpegKitConfig.setLogRedirectionStrategy(LogRedirectionStrategy.ALWAYS_PRINT_LOGS)

        var duration = 0L

        val logCallback = LogCallback { log ->
            if (log.level <= Level.AV_LOG_WARNING) {
                log.message?.let {
                    logcat(LogPriority.ERROR) { it }
                }
            }
        }

        val probe = try {
            val command = "${SourceProbe.FFPROBE_ARGS} \"${relay.relayUrl(video.videoUrl)}\""
            SourceProbe.parse(runFFprobe(context.cacheDir, FFmpegKitConfig.parseArguments(command)))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.WARN, e) { "ffprobe failed for ${download.episode.name}" }
            SourceProbe(durationSeconds = null, variantProgramId = null)
        }
        duration = probe.durationSeconds?.toLong() ?: 0L
        relay.clearFailure()
        relay.readAhead = true
        val ffmpegOptions = getFFmpegOptions(video, relay, ffmpegFilename(), probe)

        // FFmpeg keeps running while a host stalls, which would hold the queue indefinitely
        withProgressTimeout(STALL_TIMEOUT) { onProgress ->
            var lastTime = 0.0
            var lastSize = 0L
            val statCallback = StatisticsCallback { s ->
                val time = s.time.toDouble()
                if (time > lastTime || s.size > lastSize) onProgress()
                lastTime = maxOf(lastTime, time)
                lastSize = maxOf(lastSize, s.size)

                val outTime = (time / 1000.0).toLong()
                if (duration != 0L && outTime > 0) {
                    download.progress = (100 * outTime / duration).toInt().coerceAtMost(100)
                }
            }

            runFFmpeg(ffmpegOptions, relay, logCallback, statCallback)
        }
        relay.failure?.let { throw it }

        // FFmpeg skips HLS segments it can't read and still succeeds, leaving a short file
        val output = tmpDir.findFile("$filename.tmp") ?: throw IOException("Downloaded video is missing")
        if (output.length() == 0L) throw IOException("Downloaded video is empty")
        if (duration > 0) {
            val downloadedDuration = try {
                val command = "-v quiet -show_entries format=duration -of default=noprint_wrappers=1:nokey=1 " +
                    "\"${output.uri.toFFmpegString(context)}\""
                runFFprobe(context.cacheDir, FFmpegKitConfig.parseArguments(command)).trim().toFloatOrNull()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                null
            }
            if (downloadedDuration != null && downloadedDuration < duration * MIN_DURATION_RATIO) {
                throw IOException("Downloaded video is incomplete")
            }
        }
        if (!output.renameTo("$filename.mkv")) throw IOException("Failed to save $filename.mkv")
    }

    private suspend fun runFFmpeg(
        ffmpegOptions: Array<String>,
        relay: DownloadStreamRelay,
        logCallback: LogCallback,
        statCallback: StatisticsCallback,
    ) {
        suspendCancellableCoroutine { continuation ->
            val session = FFmpegKit.executeWithArgumentsAsync(
                ffmpegOptions,
                {
                    if (it.returnCode.isValueSuccess) {
                        continuation.resume(it)
                    } else {
                        continuation.resumeWithException(Exception("Error in ffmpeg!"))
                    }
                },
                logCallback,
                statCallback,
            )
            // Stop right away instead of downloading the rest of an episode that will be thrown away
            relay.onFailure = { session.cancel() }
            continuation.invokeOnCancellation {
                session.cancel()
            }
        }
    }

    private fun getFFmpegOptions(
        video: Video,
        relay: DownloadStreamRelay,
        ffmpegFilename: String,
        probe: SourceProbe,
    ): Array<String> {
        fun formatInputs(tracks: List<Track>) = tracks.joinToString(" ", postfix = " ") {
            "-i \"${relay.relayUrl(it.url)}\""
        }

        fun formatMaps(tracks: List<Track>, type: String, offset: Int = 0) = tracks.indices.joinToString(" ") {
            "-map ${it + 1 + offset}:$type"
        }

        fun formatMetadata(tracks: List<Track>, type: String) = tracks.mapIndexed { i, track ->
            "-metadata:s:$type:$i \"title=${track.lang}\""
        }.joinToString(" ")

        val subtitleInputs = formatInputs(video.subtitleTracks)
        val subtitleMaps = formatMaps(video.subtitleTracks, "s")
        val subtitleMetadata = formatMetadata(video.subtitleTracks, "s")

        val audioInputs = formatInputs(video.audioTracks)
        val audioMaps = formatMaps(video.audioTracks, "a", video.subtitleTracks.size)
        val audioMetadata = formatMetadata(video.audioTracks, "a")

        val sourceStreamOptions = video.ffmpegStreamArgs.joinToString(" ") { (key, value) ->
            "-$key \"$value\""
        }
        val sourceVideoOptions = video.ffmpegVideoArgs.joinToString(" ") { (key, value) ->
            "-$key \"$value\""
        }

        val videoInput = buildList {
            add(sourceStreamOptions)
            add("-i")
            add("\"${relay.relayUrl(video.videoUrl)}\"")
        }.joinToString(" ")

        // Without this, every quality of an HLS master playlist would be downloaded into the file
        val videoSource = probe.variantProgramId?.let { "0:p:$it" } ?: "0"
        val command = listOf(
            videoInput, subtitleInputs, audioInputs,
            "-map $videoSource:v", audioMaps, "-map $videoSource:a?", subtitleMaps, "-map 0:s? -map 0:t?",
            "-f matroska -c:a copy -c:v copy -c:s copy",
            subtitleMetadata, audioMetadata, sourceVideoOptions,
            "\"$ffmpegFilename\" -y",
        )
            .filter(String::isNotBlank)
            .joinToString(" ")

        return FFmpegKitConfig.parseArguments(command)
    }

    /**
     * Returns the observable which downloads the video with an external downloader.
     *
     * @param video the video to download.
     * @param source the source of the video.
     * @param tmpDir the temporary directory of the download.
     * @param filename the filename of the video.
     */
    private suspend fun downloadVideoExternal(
        video: Video,
        source: AnimeHttpSource,
        tmpDir: UniFile,
        filename: String,
    ): UniFile {
        try {
            val file = tmpDir.createFile("${filename}_tmp.mkv")!!
            withUIContext {
                context.copyToClipboard("Episode download location", tmpDir.filePath!!.substringBeforeLast("_tmp"))
            }

            // TODO: support other file formats!!
            // start download with intent
            val pm = context.packageManager
            val pkgName = preferences.externalDownloaderSelection().get()
            val intent: Intent
            if (pkgName.isNotEmpty()) {
                intent = pm.getLaunchIntentForPackage(pkgName) ?: throw Exception(
                    "Launch intent not found",
                )
                when {
                    // 1DM
                    pkgName.startsWith("idm.internet.download.manager") -> {
                        val headers = (video.headers ?: source.headers).toMap()
                        val bundle = Bundle()
                        for ((key, value) in headers) {
                            bundle.putString(key, value)
                        }

                        intent.apply {
                            component = ComponentName(
                                pkgName,
                                "idm.internet.download.manager.Downloader",
                            )
                            action = Intent.ACTION_VIEW
                            data = video.videoUrl.toUri()

                            putExtra("extra_filename", "$filename.mkv")
                            putExtra("extra_headers", bundle)
                        }
                    }
                    // ADM
                    pkgName.startsWith("com.dv.adm") -> {
                        val headers = (video.headers ?: source.headers).toList()
                        val bundle = Bundle()
                        headers.forEach { a ->
                            bundle.putString(
                                a.first,
                                a.second.replace("http", "h_ttp"),
                            )
                        }

                        intent.apply {
                            component = ComponentName(pkgName, "$pkgName.AEditor")
                            action = Intent.ACTION_VIEW
                            putExtra(
                                "com.dv.get.ACTION_LIST_ADD",
                                "${video.videoUrl.toUri()}<info>$filename.mkv",
                            )
                            putExtra(
                                "com.dv.get.ACTION_LIST_PATH",
                                tmpDir.filePath!!.substringBeforeLast("_"),
                            )
                            putExtra("android.media.intent.extra.HTTP_HEADERS", bundle)
                        }
                        file.delete()
                        tmpDir.delete()
                        queueState.value.find { anime -> anime.video == video }?.let { download ->
                            download.status = AnimeDownload.State.DOWNLOADED
                            // Delete successful downloads from queue
                            if (download.status == AnimeDownload.State.DOWNLOADED) {
                                // Remove downloaded episode from queue
                                removeFromQueue(download)
                            }
                            if (areAllAnimeDownloadsFinished()) {
                                stop()
                            }
                        }
                    }
                }
            } else {
                intent = Intent(Intent.ACTION_VIEW).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    setDataAndType(video.videoUrl.toUri(), "video/*")
                    putExtra("extra_filename", filename)
                }
            }
            context.startActivity(intent)
            return file
        } catch (e: Exception) {
            tmpDir.findFile("${filename}_tmp.mkv")?.delete()
            throw e
        }
    }

    /**
     * Checks if the download was successful.
     *
     * @param download the download to check.
     * @param tmpDir the directory where the download is currently stored.
     */
    private fun isDownloadSuccessful(
        download: AnimeDownload,
        tmpDir: UniFile,
    ): Boolean {
        val downloadedVideo = tmpDir.listFiles().orEmpty().filterNot { it.extension == "tmp" }
        return downloadedVideo.size == 1
    }

    /**
     * Checks if the download was successful.
     *
     * @param download the download to check.
     * @param animeDir the anime directory of the download.
     * @param tmpDir the directory where the download is currently stored.
     * @param dirname the real (non temporary) directory name of the download.
     */
    private suspend fun ensureSuccessfulAnimeDownload(
        download: AnimeDownload,
        animeDir: UniFile,
        tmpDir: UniFile,
        dirname: String,
    ) {
        // Ensure that the episode folder has the full video
        val downloadedVideo = tmpDir.listFiles().orEmpty().filterNot { it.extension == "tmp" }

        download.status = if (downloadedVideo.size == 1) {
            // Only rename the directory if it's downloaded
            val filename = DiskUtil.buildValidFilename("${download.anime.title} - ${download.episode.name}")
            tmpDir.findFile("${filename}_tmp.mkv")?.delete()
            tmpDir.renameTo(dirname)

            cache.addEpisode(dirname, animeDir, download.anime)

            DiskUtil.createNoMediaFile(tmpDir, context)
            AnimeDownload.State.DOWNLOADED
        } else {
            throw Exception("Unable to finalize download")
        }
    }

    /**
     * Returns true if all the queued downloads are in DOWNLOADED or ERROR state.
     */
    private fun areAllAnimeDownloadsFinished(): Boolean {
        return queueState.value.none { it.status.value <= AnimeDownload.State.DOWNLOADING.value }
    }

    private fun addAllToQueue(downloads: List<AnimeDownload>) {
        _queueState.update {
            downloads.forEach { download ->
                download.status = AnimeDownload.State.QUEUE
            }
            store.addAll(downloads)
            it + downloads
        }
    }

    private fun removeFromQueue(download: AnimeDownload) {
        _queueState.update {
            store.remove(download)
            if (download.status == AnimeDownload.State.DOWNLOADING || download.status == AnimeDownload.State.QUEUE) {
                download.status = AnimeDownload.State.NOT_DOWNLOADED
            }
            it - download
        }
    }

    private inline fun removeFromQueueIf(predicate: (AnimeDownload) -> Boolean) {
        _queueState.update { queue ->
            val downloads = queue.filter { predicate(it) }
            store.removeAll(downloads)
            downloads.forEach { download ->
                if (download.status == AnimeDownload.State.DOWNLOADING ||
                    download.status == AnimeDownload.State.QUEUE
                ) {
                    download.status = AnimeDownload.State.NOT_DOWNLOADED
                }
            }
            queue - downloads.toSet()
        }
        cleanUpTorrents()
    }

    /** Deletes what was saved of torrents that aren't in the queue anymore. */
    private fun cleanUpTorrents() {
        scope.launch {
            // Cancelled downloads have to stop first
            delay(TORRENT_CLEAN_UP_DELAY_MS)
            torrentEngine.cleanUp(queueState.value.mapTo(mutableSetOf()) { it.episode.id })
        }
    }

    fun removeFromQueue(episodes: List<Episode>) {
        val episodeIds = episodes.map { it.id }
        removeFromQueueIf { it.episode.id in episodeIds }
    }

    fun removeFromQueue(anime: Anime) {
        removeFromQueueIf { it.anime.id == anime.id }
    }

    private fun internalClearQueue() {
        _queueState.update {
            it.forEach { download ->
                if (download.status == AnimeDownload.State.DOWNLOADING ||
                    download.status == AnimeDownload.State.QUEUE
                ) {
                    download.status = AnimeDownload.State.NOT_DOWNLOADED
                }
            }
            store.clear()
            emptyList()
        }
    }

    fun updateQueue(downloads: List<AnimeDownload>) {
        if (queueState == downloads) return

        if (downloads.isEmpty()) {
            clearQueue()
            stop()
            return
        }

        val wasRunning = isRunning

        pause()
        internalClearQueue()
        addAllToQueue(downloads)

        if (wasRunning) {
            start()
        }
    }

    companion object {
        const val TMP_DIR_SUFFIX = "_tmp"
        const val WARNING_NOTIF_TIMEOUT_MS = 30_000L
        const val EPISODES_PER_SOURCE_QUEUE_WARNING_THRESHOLD = 10
        private const val DOWNLOADS_QUEUED_WARNING_THRESHOLD = 20
    }
}

// Arbitrary minimum required space to start a download: 200 MB
private const val MIN_DISK_SPACE = 200L * 1024 * 1024

// An FFmpeg attempt that makes no progress for this long fails and is retried
private val STALL_TIMEOUT = 3.minutes
private const val MIN_DURATION_RATIO = 0.9f
private const val SPEED_INTERVAL_MS = 1000L

private const val TORRENT_CLEAN_UP_DELAY_MS = 5000L

private const val COPY_BUFFER_SIZE = 1024 * 1024

private class NoPeersException(message: String) : IOException(message)
