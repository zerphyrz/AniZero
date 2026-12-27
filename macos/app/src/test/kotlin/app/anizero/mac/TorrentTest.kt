package app.anizero.mac

import android.content.ContextWrapper
import eu.kanade.tachiyomi.data.torrent.TorrentDownloadEngine
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.TorrentBuilder
import org.libtorrent4j.TorrentInfo
import java.io.File
import java.net.ServerSocket
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds

class TorrentTest {
    @Test
    fun `one episode of a torrent is downloaded from another computer`(@TempDir folder: File) = runBlocking<Unit> {
        val library = File(System.getProperty("torrent.library")).walk().first { it.extension in setOf("so", "dylib") }
        System.setProperty("libtorrent4j.jni.path", library.path)

        val show = File(folder, "seed/Show").apply { mkdirs() }
        val episodes = List(3) { number ->
            File(show, "Show - 0${number + 1}.mkv").apply { writeBytes(Random(number).nextBytes(5_000_000)) }
        }
        val torrent = TorrentInfo(TorrentBuilder().path(show).generate().entry().bencode())
        val port = ServerSocket(0).use { it.localPort }
        val seeder = SessionManager()
        seeder.start(SessionParams(SettingsPack().listenInterfaces("127.0.0.1:$port")))
        try {
            seeder.download(torrent, show.parentFile)

            val context = object : ContextWrapper(null) {
                override fun getNoBackupFilesDir() = File(folder, "app").apply { mkdirs() }
                override fun getCacheDir() = noBackupFilesDir
            }
            val progress = mutableListOf<TorrentDownloadEngine.Progress>()
            var result: ByteArray? = null
            withTimeout(60.seconds) {
                delay(1.seconds)
                TorrentDownloadEngine(context).download(
                    id = 1,
                    source = TorrentDownloadEngine.Source.Magnet(
                        "magnet:?xt=urn:btih:${torrent.infoHash()}&x.pe=127.0.0.1:$port",
                    ),
                    trackers = emptyList(),
                    select = { files -> files.first { it.path.endsWith("02.mkv") }.id },
                    onProgress = progress::add,
                    onDownloaded = { result = it.readBytes() },
                )
            }
            result!!.contentEquals(episodes[1].readBytes()) shouldBe true
            progress.shouldNotBeEmpty()
        } finally {
            seeder.stop()
        }
    }
}
