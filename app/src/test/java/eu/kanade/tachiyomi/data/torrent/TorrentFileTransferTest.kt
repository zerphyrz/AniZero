package eu.kanade.tachiyomi.data.torrent

import fi.iki.elonen.NanoHTTPD
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Collections
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

class TorrentFileTransferTest {

    private val video = Random(1).nextBytes(1024 * 1024)
    private val server = FakeTorrentServer(video)
    private val output = ByteArrayOutputStream()

    @BeforeEach
    fun beforeEach() = server.start()

    @AfterEach
    fun afterEach() = server.stop()

    private suspend fun download(transfer: TorrentFileTransfer, offset: Long = 0) = transfer.download(
        url = { "http://127.0.0.1:${server.listeningPort}/stream" },
        length = video.size.toLong(),
        offset = offset,
        openOutput = { append -> output.also { if (!append) it.reset() } },
        onProgress = {},
    )

    @Test
    fun `continues where peers stopped sending`() = runBlocking {
        server.stallAt = 300_000
        download(TorrentFileTransfer(readTimeout = 300.milliseconds, retryDelay = 10.milliseconds))

        output.toByteArray().contentEquals(video) shouldBe true
        server.ranges shouldBe listOf("bytes=0-", "bytes=300000-")
    }

    @Test
    fun `continues what an earlier download saved`() = runBlocking {
        output.write(video, 0, 500_000)
        download(TorrentFileTransfer(), offset = 500_000)

        output.toByteArray().contentEquals(video) shouldBe true
        server.ranges shouldBe listOf("bytes=500000-")
    }

    @Test
    fun `gives up when no peer sends anything`() {
        server.stop()
        assertThrows<TorrentStalledException> {
            runBlocking {
                download(TorrentFileTransfer(giveUpAfter = 100.milliseconds, retryDelay = 30.milliseconds))
            }
        }
    }

    @Test
    fun `pausing doesn't wait for peers`() = runBlocking {
        server.stallAt = 0
        val job = launch { download(TorrentFileTransfer()) }
        delay(500)
        (measureTime { job.cancelAndJoin() } < 2.seconds) shouldBe true
    }

    private class FakeTorrentServer(private val video: ByteArray) : NanoHTTPD("127.0.0.1", 0) {
        val ranges: MutableList<String?> = Collections.synchronizedList(mutableListOf<String?>())

        /** Where the first response stops sending without ending. */
        var stallAt = -1

        override fun serve(session: IHTTPSession): Response {
            val range = session.headers["range"]
            ranges += range
            val start = range!!.removePrefix("bytes=").removeSuffix("-").toInt()
            val stall = if (ranges.size == 1) stallAt else -1
            val body = object : InputStream() {
                private val input = ByteArrayInputStream(video, start, video.size - start)
                private var position = start

                override fun read() = error("Unused")

                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (position == stall) Thread.sleep(5000)
                    val limit = if (stall > position) minOf(len, stall - position) else len
                    return input.read(b, off, limit).also { position += it }
                }
            }
            return newFixedLengthResponse(
                Response.Status.PARTIAL_CONTENT,
                "video/x-matroska",
                body,
                (video.size - start).toLong(),
            ).apply { addHeader("Content-Range", "bytes $start-${video.size - 1}/${video.size}") }
        }
    }
}
