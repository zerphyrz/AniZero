package eu.kanade.tachiyomi.data.torrent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Saves a file of a torrent, which the torrent server downloads from the peers while it's being read.
 *
 * The server sends nothing while no peer has the next piece, so a read that times out continues from
 * where it stopped instead of failing, until nothing arrived for [giveUpAfter].
 */
class TorrentFileTransfer(
    private val giveUpAfter: Duration = 10.minutes,
    readTimeout: Duration = 60.seconds,
    private val retryDelay: Duration = 3.seconds,
) {

    private val client = OkHttpClient.Builder()
        .readTimeout(readTimeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        .build()

    /**
     * @param url the file on the torrent server, asked for again before each retry.
     * @param length the size of the whole file.
     * @param offset how much of it was saved before.
     * @param openOutput opens the file to write to, to append to it or to start over.
     * @param beforeRetry called before the server is asked again, e.g. to add the torrent again.
     * @param onProgress called with how much of the file is saved.
     */
    suspend fun download(
        url: () -> String,
        length: Long,
        offset: Long,
        openOutput: (append: Boolean) -> OutputStream,
        beforeRetry: suspend () -> Unit = {},
        onProgress: (Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        var position = if (offset in 0..length) offset else 0
        onProgress(position)
        openOutput(position > 0).use { output ->
            var lastProgress = TimeSource.Monotonic.markNow()
            while (position < length) {
                ensureActive()
                val before = position
                val error = try {
                    copy(url(), position, length, output) {
                        position = it
                        onProgress(it)
                    }
                    IOException("The torrent server stopped at $position of $length")
                } catch (e: IOException) {
                    // Cancelling the request fails the read too
                    ensureActive()
                    e
                }
                if (position >= length) break
                if (position > before) lastProgress = TimeSource.Monotonic.markNow()
                if (lastProgress.elapsedNow() > giveUpAfter) throw TorrentStalledException(error)
                delay(retryDelay)
                try {
                    beforeRetry()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                }
            }
        }
    }

    private suspend fun copy(
        url: String,
        start: Long,
        length: Long,
        output: OutputStream,
        onProgress: (Long) -> Unit,
    ) = coroutineScope {
        val request = Request.Builder().url(url).header("Range", "bytes=$start-").build()
        val call = client.newCall(request)
        // Reading blocks, so being cancelled has to interrupt the request
        val cancellation = launch {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            call.execute().use { response ->
                val from = response.header("Content-Range")
                    ?.substringAfter("bytes ")
                    ?.substringBefore('-')
                    ?.toLongOrNull()
                if (response.code != 206 || from != start) {
                    throw IOException("The torrent server answered with HTTP ${response.code}")
                }
                val input = response.body.byteStream()
                val buffer = ByteArray(BUFFER_SIZE)
                var position = start
                while (position < length) {
                    val read = input.read(buffer, 0, minOf(buffer.size.toLong(), length - position).toInt())
                    if (read == -1) break
                    output.write(buffer, 0, read)
                    position += read
                    onProgress(position)
                }
            }
        } finally {
            cancellation.cancel()
        }
    }

    private companion object {
        const val BUFFER_SIZE = 256 * 1024
    }
}

/** No peer sent anything for a long time. */
class TorrentStalledException(cause: Throwable?) : IOException("No peers are sending this torrent", cause)
