package eu.kanade.tachiyomi.data.stream

import eu.kanade.tachiyomi.data.stream.StreamClient.PairResult
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.runBlocking
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.InputStream
import kotlin.random.Random

class StreamServerTest {

    @TempDir
    lateinit var folder: File

    private val video = Random(1).nextBytes(300_000)
    private val store = object : StreamAccess.Store {
        override var pin = "0123"
        override var tokens = emptySet<String>()
    }
    private var time = 0L

    @Volatile
    private var uses = 0
    private val access = StreamAccess(store) { time }
    private val servers = mutableListOf<StreamServer>()
    private lateinit var server: StreamServer
    private val http = OkHttpClient.Builder().followRedirects(false).build()

    @BeforeEach
    fun beforeEach() {
        File(folder, "A & <b>").mkdirs()
        File(folder, "A & <b>/Episode #1 ü.mkv").writeBytes(video)
        File(folder, "A & <b>/Episode #1 ü.ass").writeText("subtitle")
        server = startServer("one")
    }

    @AfterEach
    fun afterEach() = servers.forEach { it.stop() }

    private fun startServer(id: String): StreamServer {
        val texts = StreamWebPages.Texts("pin", "open", "wrong", "locked", "empty", "playlist", "hint", "back")
        return StreamServer(0, { StreamInfo(id, "Phone", STREAM_APP) }, access, library, texts) { uses++ }.also {
            it.start(5000, true)
            servers += it
        }
    }

    private val library = object : StreamServer.Library {
        private fun animes() = StreamScanner(listOf(FileStreamNode(folder))).scan()
        private fun SharedAnime.item() = StreamAnimeItem(id, title)
        override fun list() = animes().map { it.item() }
        override fun details(id: String) = animes().find { it.id == id }?.let { anime ->
            StreamAnimeDetails(
                anime.item(),
                anime.episodes.map { StreamEpisodeItem(it.id, it.name, it.number, it.file.name) },
            )
        }
        override fun find(animeId: String, episodeId: String) =
            animes().find { it.id == animeId }?.episodes?.find { it.id == episodeId }
        override fun openCover(id: String): Pair<InputStream, Long>? = null
    }

    private fun address(server: StreamServer = this.server) = StreamAddress("127.0.0.1", server.listeningPort)

    private fun get(path: String, block: Request.Builder.() -> Unit = {}): Response {
        val url = "http://127.0.0.1:${server.listeningPort}$path"
        return http.newCall(Request.Builder().url(url).apply(block).build()).execute()
    }

    private fun pair() = runBlocking { StreamClient(http).pair(address(), "0123") }
        .shouldBeInstanceOf<PairResult.Success>().token

    private fun videoPath() = library.list().single().let {
        StreamServer.videoPath(it.id, library.details(it.id)!!.episodes.single())
    }

    @Test
    fun `sends the parts of a video that are asked for`() {
        val path = "${videoPath()}?t=${pair()}"

        get(path).use {
            it.code shouldBe 200
            it.header("Accept-Ranges") shouldBe "bytes"
            it.body.bytes() shouldBe video
        }
        get(path) { header("Range", "bytes=1000-1999") }.use {
            it.code shouldBe 206
            it.header("Content-Range") shouldBe "bytes 1000-1999/300000"
            it.body.bytes() shouldBe video.copyOfRange(1000, 2000)
        }
        get(path) { header("Range", "bytes=299000-") }.use {
            it.body.bytes() shouldBe
                video.copyOfRange(299_000, 300_000)
        }
        get(path) { header("Range", "bytes=-10") }.use { it.body.bytes() shouldBe video.copyOfRange(299_990, 300_000) }
        get(path) { header("Range", "bytes=300000-") }.use {
            it.code shouldBe 416
            it.header("Content-Range") shouldBe "bytes */300000"
        }
        get(path) { head() }.use {
            it.code shouldBe 200
            it.header("Content-Length") shouldBe "300000"
        }
    }

    @Test
    fun `is in use as long as a video is sent`() {
        val path = "${videoPath()}?t=${pair()}"
        uses = 0
        get(path) { head() }.close()
        uses shouldBe 1

        uses = 0
        get(path).use { it.body.bytes() }
        // The request, and at least a few parts of the file
        uses shouldBeGreaterThan 3
    }

    @Test
    fun `only answers who is it without a token`() {
        val anime = library.list().single()
        val paths = listOf("/api/anime", "/api/anime/${anime.id}", videoPath(), "/cover/${anime.id}", "/playlist.m3u")
        paths.forEach { path ->
            get(path).use { it.code shouldBe 401 }
            get("$path?t=wrong").use { it.code shouldBe 401 }
        }
        get("/").use { response -> response.body.string().let { it shouldNotContain anime.id } }
        get("/anime/${anime.id}").use { it.code shouldBe 303 }
        runBlocking { StreamClient(http).info(address()) } shouldBe StreamInfo("one", "Phone", STREAM_APP)
    }

    @Test
    fun `forgets everyone with a new PIN`() {
        val token = pair()
        get("/api/anime?t=$token").use { it.code shouldBe 200 }
        access.newPin()
        get("/api/anime?t=$token").use { it.code shouldBe 401 }
    }

    @Test
    fun `locks after wrong PINs`() = runBlocking {
        val client = StreamClient(http)
        repeat(5) { client.pair(address(), "9999") shouldBe PairResult.WrongPin }
        client.pair(address(), "0123") shouldBe PairResult.Locked(31)
        time += 30_001
        client.pair(address(), "0123").shouldBeInstanceOf<PairResult.Success>()
        Unit
    }

    @Test
    fun `can't be used to read other files`() {
        val token = pair()
        val anime = library.list().single()
        listOf(
            "/video/${anime.id}/..%2F..%2Fetc%2Fpasswd",
            "/video/../../etc/passwd",
            "/subtitle/${anime.id}/x/0",
            "/cover/..%2F..",
        ).forEach { path -> get("$path?t=$token").use { it.code shouldBe 404 } }
    }

    @Test
    fun `works in a browser`() {
        val form = FormBody.Builder().add("pin", "0123").build()
        val cookie = get("/pin") { post(form) }.use {
            it.code shouldBe 303
            it.header("Set-Cookie")!!.substringBefore(';')
        }
        val anime = library.list().single()
        get("/") { header("Cookie", cookie) }.use { response ->
            val page = response.body.string()
            page shouldContain "A &amp; &lt;b&gt;"
            page shouldNotContain "<b>"
        }
        val link = get("/anime/${anime.id}") { header("Cookie", cookie) }.use { response ->
            Regex("""class="episode" href="([^"]+)"""").find(response.body.string())!!.groupValues[1]
        }
        get(link).use { it.body.bytes() shouldBe video }
        val playlist = get("/playlist.m3u?anime=${anime.id}") { header("Cookie", cookie) }.use { it.body.string() }
        playlist shouldContain "http://127.0.0.1:${server.listeningPort}$link"
    }

    @Test
    fun `finds the device again when its address changed`() {
        val token = pair()
        val other = startServer("two")
        var located = 0
        fun client(address: StreamAddress, newAddress: StreamAddress?) = OkHttpClient.Builder()
            .addInterceptor(
                AddressInterceptor("one", { address }, { token }) {
                    located++
                    newAddress
                },
            )
            .build()
        val request = Request.Builder().url("http://one.stream.invalid/api/anime").build()

        client(address(), null).newCall(request).execute().use { it.code shouldBe 200 }
        located shouldBe 0
        // Someone else has the old address
        client(address(other), address()).newCall(request).execute().use { it.header(STREAM_ID_HEADER) shouldBe "one" }
        // Nobody has it
        client(StreamAddress("127.0.0.1", 1), address()).newCall(request).execute().use { it.code shouldBe 200 }
        located shouldBe 2
        assertThrows<StreamUnreachableException> {
            client(StreamAddress("127.0.0.1", 1), null).newCall(request).execute()
        }
    }

    @Test
    fun `understands addresses`() {
        StreamAddress.parse(" 192.168.1.5 ") shouldBe StreamAddress("192.168.1.5", STREAM_PORT)
        StreamAddress.parse("http://192.168.1.5:9000/") shouldBe StreamAddress("192.168.1.5", 9000)
        StreamAddress.parse("").shouldBeNull()
        StreamAddress.parse("a b").shouldBeNull()
        StreamAddress.parse("192.168.1.5:99999").shouldBeNull()
    }

    @Test
    fun `writes the hotspot like cameras expect it`() {
        StreamHotspot.qrText("""My;Wi"Fi""", """a\b:c""") shouldBe """WIFI:T:WPA;S:My\;Wi\"Fi;P:a\\b\:c;;"""
    }
}
