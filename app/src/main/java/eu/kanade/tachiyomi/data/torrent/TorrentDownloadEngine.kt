package eu.kanade.tachiyomi.data.torrent

import android.content.Context
import android.system.Os
import aniyomi.core.common.torrent.TorrentServerFileOrder
import aniyomi.core.common.torrent.model.FileStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.AlertListener
import org.libtorrent4j.AnnounceEntry
import org.libtorrent4j.ErrorCode
import org.libtorrent4j.PeerInfo
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionHandle
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.TcpEndpoint
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.CacheFlushedAlert
import org.libtorrent4j.swig.error_code
import org.libtorrent4j.swig.libtorrent
import org.libtorrent4j.swig.load_torrent_limits
import org.libtorrent4j.swig.settings_pack.bool_types
import org.libtorrent4j.swig.settings_pack.int_types
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Downloads files of torrents, from all peers at once and in any order.
 *
 * The torrent server is made for watching: it only asks for the pieces that come next, so a download
 * waits whenever the few peers with those are slow, no matter how many others there are.
 */
class TorrentDownloadEngine(private val context: Context) {

    /** What to download, a magnet link or the content of a .torrent file. */
    sealed interface Source {
        data class Magnet(val link: String) : Source
        class TorrentFile(val content: ByteArray) : Source
    }

    data class Progress(val saved: Long, val length: Long, val bytesPerSecond: Long, val peers: Int)

    private class ActiveTorrent(@Volatile var handle: TorrentHandle, val directory: File) {
        /** Held while waiting for the metadata, after that [handle] doesn't change anymore. */
        val metadataMutex = Mutex()

        /** The files that are being downloaded, by who asked for them. */
        val files = mutableMapOf<Long, Int?>()

        /** Saved elsewhere, but still used to send pieces to others. */
        val finished = mutableListOf<File>()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Not in the cache, as Android may empty that while a download is paused. */
    private val root by lazy { File(context.noBackupFilesDir, "torrents") }

    private val mutex = Mutex()

    // Guarded by mutex
    private var session: SessionManager? = null
    private var isUtpEnabled = false
    private var users = 0
    private val torrents = mutableMapOf<String, ActiveTorrent>()

    /**
     * Downloads one file of a torrent, continuing from what an earlier attempt saved.
     *
     * @param id who the download is for. What was saved is kept until [cleanUp] is called without it.
     * @param trackers added to the ones of the torrent.
     * @param select picks the id of the file, from the files as the torrent server would list them.
     * @param onDownloaded gets the finished file, which is deleted some time later.
     * @throws TorrentStalledException if no peers have the torrent.
     * @throws TorrentSpaceException if there's no room for the file and a copy of it.
     */
    suspend fun download(
        id: Long,
        source: Source,
        trackers: List<String>,
        select: (List<FileStats>) -> Int?,
        onProgress: (Progress) -> Unit,
        onDownloaded: suspend (File) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val session = acquireSession()
        try {
            val (hash, torrent) = addTorrent(session, id, source, trackers)
            var saved = false
            try {
                val file = download(session, torrent, id, select, onProgress)
                flush(session, torrent.handle)
                onDownloaded(file)
                saved = true
            } finally {
                withContext(NonCancellable) { releaseTorrent(session, hash, torrent, id, saved) }
            }
        } finally {
            withContext(NonCancellable) { releaseSession() }
        }
    }

    /** Deletes what was saved for downloads that aren't in [ids], e.g. because they were cancelled. */
    suspend fun cleanUp(ids: Set<Long>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            root.listFiles().orEmpty().filter { it.name !in torrents }.forEach { directory ->
                val markers = File(directory, MARKERS)
                markers.listFiles().orEmpty().filter { it.name.toLongOrNull() !in ids }.forEach { it.delete() }
                if (markers.list().isNullOrEmpty()) directory.deleteRecursively()
            }
        }
    }

    private suspend fun download(
        session: SessionManager,
        torrent: ActiveTorrent,
        id: Long,
        select: (List<FileStats>) -> Int?,
        onProgress: (Progress) -> Unit,
    ): File {
        val start = TimeSource.Monotonic.markNow()
        torrent.metadataMutex.withLock { awaitMetadata(session, torrent, start, onProgress) }
        val handle = torrent.handle
        val files = handle.torrentFile().files()

        val index = selectFile(files, select) ?: throw IOException("The torrent has no files")
        val length = files.fileSize(index)
        val file = File(files.filePath(index, torrent.directory.absolutePath))

        // The video is copied when it's finished, so for a moment it takes twice the space
        val needed = length - file.allocatedBytes() + length + SPACE_MARGIN
        if (torrent.directory.usableSpace < needed) throw TorrentSpaceException()

        mutex.withLock { torrent.files[id] = index }
        handle.filePriority(index, Priority.DEFAULT)

        var last = -1L
        var lastProgress = TimeSource.Monotonic.markNow()
        while (true) {
            handle.throwIfFailed()
            val status = handle.status()
            val received = handle.fileProgress()[index]
            onProgress(
                Progress(
                    saved = received,
                    length = length,
                    bytesPerSecond = status.downloadPayloadRate().toLong(),
                    peers = status.numPeers(),
                ),
            )
            if (status.numPeers() < FEW_PEERS && start.elapsedNow() > UTP_DELAY) enableUtp(session)

            // Received pieces are checked before they count here
            val verified = handle.fileProgress(TorrentHandle.PIECE_GRANULARITY)[index]
            if (verified >= length) return file

            if (received != last) {
                last = received
                lastProgress = TimeSource.Monotonic.markNow()
            } else if (lastProgress.elapsedNow() > STALL_TIMEOUT) {
                throw TorrentStalledException(null)
            }
            delay(PROGRESS_INTERVAL)
        }
    }

    /** A magnet has no file list until a peer sent it. */
    private suspend fun awaitMetadata(
        session: SessionManager,
        torrent: ActiveTorrent,
        start: TimeSource.Monotonic.ValueTimeMark,
        onProgress: (Progress) -> Unit,
    ) {
        val handle = torrent.handle
        if (handle.status().hasMetadata()) return
        // The hashes that are known from the magnet
        val hadV2 = handle.status().infoHashes.hasV2()

        withTimeoutOrNull(METADATA_TIMEOUT) {
            while (!handle.status().hasMetadata()) {
                handle.throwIfFailed()
                onProgress(Progress(0, 0, 0, handle.status().numPeers()))
                if (start.elapsedNow() > UTP_DELAY) enableUtp(session)
                delay(METADATA_INTERVAL)
            }
        } ?: throw TorrentStalledException(null)

        if (!hadV2 && handle.torrentFile().hasV2()) reopen(session, torrent)
    }

    /**
     * Magnets usually only have the v1 hash, also when the torrent has a v2 one as well. The peers were
     * told that only v1 is used then, and disconnect when they're asked for v2 hashes, which libtorrent
     * does as soon as it has the metadata. They'd be ignored for a minute after that.
     */
    private suspend fun reopen(session: SessionManager, torrent: ActiveTorrent) = mutex.withLock {
        val old = torrent.handle
        val params = AddTorrentParams().apply {
            torrentInfo = old.torrentFile()
            savePath = torrent.directory.absolutePath
            trackers = old.trackers().map { it.url() }
            peers(old.peerInfo().mapNotNull { it.endpoint() })
        }
        SessionHandle(session.swig()).removeTorrent(old)
        torrent.handle = add(session, params)
    }

    /** The address looks like tcp://1.2.3.4:5 or tcp://[1::2]:5 */
    private fun PeerInfo.endpoint(): TcpEndpoint? {
        val address = ip().substringAfter("://")
        val port = address.substringAfterLast(':').toIntOrNull() ?: return null
        return try {
            TcpEndpoint(address.substringBeforeLast(':').removeSurrounding("[", "]"), port)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** Reaches the few peers that can't be connected to with TCP, when there aren't enough others. */
    private suspend fun enableUtp(session: SessionManager) = mutex.withLock {
        if (isUtpEnabled) return@withLock
        isUtpEnabled = true
        session.applySettings(SettingsPack().apply { set(bool_types.enable_outgoing_utp, true) })
    }

    private fun TorrentHandle.throwIfFailed() {
        if (!isValid) throw IOException("The torrent was removed")
        val error = status().errorCode()
        if (error.isError) throw IOException(error.message)
    }

    private fun selectFile(files: org.libtorrent4j.FileStorage, select: (List<FileStats>) -> Int?): Int? {
        val indices = (0 until files.numFiles()).toList()
        val sorted = TorrentServerFileOrder.sort(indices.map { files.filePath(it) })
        val stats = sorted.mapIndexed { position, index ->
            index to FileStats(position + 1, files.filePath(index), files.fileSize(index))
        }.filterNot { (index, _) -> files.padFileAt(index) }
        val selected = select(stats.map { it.second }) ?: return null
        return stats.first { it.second.id == selected }.first
    }

    private suspend fun addTorrent(
        session: SessionManager,
        id: Long,
        source: Source,
        trackers: List<String>,
    ): Pair<String, ActiveTorrent> = mutex.withLock {
        val params = readParams(source)
        val hash = params.infoHashes.best.toHex()

        // Other files of the same torrent may be downloading
        val torrent = torrents[hash] ?: run {
            val directory = File(root, hash)
            if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Failed to create $directory")
            params.savePath = directory.absolutePath
            val handle = add(session, params)

            // Only their own tracker may know about private torrents
            if (params.torrentInfo?.isPrivate != true) {
                val known = handle.trackers().map { it.url() }.toSet()
                trackers.filter { it !in known }.forEach { handle.addTracker(AnnounceEntry(it)) }
            }
            ActiveTorrent(handle, directory).also { torrents[hash] = it }
        }
        torrent.files.putIfAbsent(id, null)

        val markers = File(torrent.directory, MARKERS)
        markers.mkdirs()
        File(markers, id.toString()).createNewFile()

        hash to torrent
    }

    private fun add(session: SessionManager, params: AddTorrentParams): TorrentHandle {
        // Nothing is downloaded until the file was picked
        params.flags = params.flags
            .or_(TorrentFlags.DEFAULT_DONT_DOWNLOAD)
            .and_(TorrentFlags.AUTO_MANAGED.inv())
            .and_(TorrentFlags.PAUSED.inv())

        val error = ErrorCode(error_code())
        val handle = SessionHandle(session.swig()).addTorrent(params, error)
        if (error.isError) throw IOException(error.message)
        return handle
    }

    private fun readParams(source: Source): AddTorrentParams = when (source) {
        is Source.Magnet -> try {
            AddTorrentParams.parseMagnetUri(source.link)
        } catch (e: IllegalArgumentException) {
            throw InvalidTorrentException(e)
        }
        is Source.TorrentFile -> {
            root.mkdirs()
            val file = File.createTempFile("add", ".torrent", context.cacheDir)
            try {
                file.writeBytes(source.content)
                val error = error_code()
                val params = libtorrent.load_torrent_file(file.absolutePath, error, load_torrent_limits())
                if (error.failed()) throw InvalidTorrentException(IOException(error.message()))
                AddTorrentParams(params)
            } finally {
                file.delete()
            }
        }
    }

    private suspend fun releaseTorrent(
        session: SessionManager,
        hash: String,
        torrent: ActiveTorrent,
        id: Long,
        saved: Boolean,
    ) = mutex.withLock {
        val index = torrent.files.remove(id)
        if (saved && index != null) {
            val files = torrent.handle.torrentFile().files()
            torrent.finished += File(files.filePath(index, torrent.directory.absolutePath))
            File(torrent.directory, "$MARKERS/$id").delete()
        }

        if (torrent.files.isNotEmpty()) {
            if (index != null && index !in torrent.files.values) {
                torrent.handle.filePriority(index, Priority.IGNORE)
            }
            return@withLock
        }

        torrents.remove(hash)
        if (torrent.handle.isValid) SessionHandle(session.swig()).removeTorrent(torrent.handle)
        if (File(torrent.directory, MARKERS).list().isNullOrEmpty()) {
            torrent.directory.deleteRecursively()
        } else {
            torrent.finished.forEach { it.delete() }
        }
    }

    /** Waits until everything that was received is in the file. */
    private suspend fun flush(session: SessionManager, handle: TorrentHandle) {
        val flushed = Channel<Unit>(Channel.CONFLATED)
        val hash = handle.infoHash()
        val listener = object : AlertListener {
            override fun types() = intArrayOf(AlertType.CACHE_FLUSHED.swig())

            override fun alert(alert: Alert<*>) {
                if ((alert as CacheFlushedAlert).handle().infoHash() == hash) flushed.trySend(Unit)
            }
        }
        session.addListener(listener)
        try {
            handle.flushCache()
            withTimeoutOrNull(FLUSH_TIMEOUT) { flushed.receive() }
                ?: throw IOException("Failed to save the torrent")
        } finally {
            session.removeListener(listener)
        }
    }

    private suspend fun acquireSession(): SessionManager = mutex.withLock {
        val current = session ?: SessionManager().also {
            it.start(SessionParams(settings()))
            isUtpEnabled = false
            session = it
        }
        users++
        current
    }

    private suspend fun releaseSession() {
        mutex.withLock { users-- }
        scope.launch {
            // Starting again means finding the peers again, and the next episode is often about to start
            delay(STOP_DELAY)
            mutex.withLock {
                if (users > 0) return@withLock
                session?.stop()
                session = null
            }
        }
    }

    private fun settings() = SettingsPack().apply {
        listenInterfaces("0.0.0.0:0,[::]:0")

        // Peers are found as fast as possible, a download shouldn't take its time to get up to speed
        isEnableDht = true
        isEnableLsd = true
        set(bool_types.announce_to_all_trackers, true)
        set(bool_types.announce_to_all_tiers, true)
        set(int_types.connection_speed, 100)
        set(int_types.torrent_connect_boost, 100)
        set(int_types.peer_connect_timeout, 10)
        connectionsLimit(400)

        // uTP slows down for everything else that uses the connection, and when packets are lost.
        // It's only used when that's needed to find enough peers, see enableUtp.
        set(bool_types.enable_outgoing_utp, false)

        // Connections made before the file was picked are still needed
        set(bool_types.close_redundant_connections, false)

        // Enough requests on the way to use the whole bandwidth of fast peers
        set(int_types.max_out_request_queue, 1500)
        maxQueuedDiskBytes(16 * 1024 * 1024)

        // The last pieces are asked from several peers, so that a slow one doesn't hold up the rest
        set(bool_types.strict_end_game_mode, false)
    }

    private fun SettingsPack.set(type: bool_types, value: Boolean) = setBoolean(type.swigValue(), value)

    private fun SettingsPack.set(type: int_types, value: Int) = setInteger(type.swigValue(), value)

    /** How much of the disk the file takes, which is less than its length until it's finished. */
    private fun File.allocatedBytes(): Long = try {
        Os.stat(absolutePath).st_blocks * 512
    } catch (_: Exception) {
        0
    }

    companion object {
        private const val MARKERS = ".downloads"

        private const val SPACE_MARGIN = 200L * 1024 * 1024

        private val METADATA_TIMEOUT = 3.minutes
        private const val METADATA_INTERVAL = 100L
        private val STALL_TIMEOUT = 10.minutes
        private val UTP_DELAY = 20.seconds
        private const val FEW_PEERS = 10
        private const val PROGRESS_INTERVAL = 500L
        private val FLUSH_TIMEOUT = 60.seconds
        private val STOP_DELAY = 60.seconds

        /** Whether the library can be used on this device. */
        val isAvailable: Boolean by lazy {
            try {
                libtorrent.version()
                true
            } catch (e: Throwable) {
                logcat(LogPriority.ERROR, e) { "Can't use libtorrent" }
                false
            }
        }
    }
}

class InvalidTorrentException(cause: Throwable) : IOException(cause.message, cause)

class TorrentSpaceException : IOException("Not enough space for the torrent")
