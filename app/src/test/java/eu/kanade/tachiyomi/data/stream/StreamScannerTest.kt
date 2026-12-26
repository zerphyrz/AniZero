package eu.kanade.tachiyomi.data.stream

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class StreamScannerTest {

    @TempDir
    lateinit var folder: File

    private fun file(path: String, content: String = "video") =
        File(folder, path).apply { parentFile!!.mkdirs() }.writeText(content)

    private fun scan(vararg roots: String = arrayOf("")) =
        StreamScanner(roots.map { FileStreamNode(File(folder, it)) }).scan()

    private fun List<SharedAnime>.summary() =
        associate { anime -> anime.title to anime.episodes.asReversed().map { it.name } }

    @Test
    fun `reads local anime with seasons`() {
        file("Bocchi/Bocchi 1.mkv")
        file("Bocchi/Bocchi 2.mkv")
        file("Bocchi/Bocchi 10.mkv")
        file("Bocchi/Bocchi 1.en.ass")
        file("Bocchi/cover.jpg")
        file("Bocchi/details.json", "{}")
        file("Ao Ashi/cover.png")
        file("Ao Ashi/Season 1/01.mkv")
        file("Ao Ashi/Season 2/01.mkv")
        file("Your Name/Your Name.mkv")
        file(".hidden/1.mkv")
        file("Empty/readme.txt")

        val animes = scan()

        animes.summary() shouldBe mapOf(
            "Ao Ashi - Season 1" to listOf("01"),
            "Ao Ashi - Season 2" to listOf("01"),
            "Bocchi" to listOf("Bocchi 1", "Bocchi 2", "Bocchi 10"),
            "Your Name" to listOf("Your Name"),
        )
        animes[0].cover?.name shouldBe "cover.png"
        animes[2].cover?.name shouldBe "cover.jpg"
        animes[2].details?.name shouldBe "details.json"
        animes[2].episodes.last().subtitles.map { it.name } shouldContainExactly listOf("Bocchi 1.en.ass")
    }

    @Test
    fun `reads downloads, no matter which folder was chosen`() {
        file("downloads/Nyaa (Torrent) (ALL)/Tougen Anki/28.6 MB_Episode 1/Episode 1.mkv")
        file("downloads/Nyaa (Torrent) (ALL)/Tougen Anki/28.6 MB_Episode 2/Episode 2.mkv")
        file("downloads/Nyaa (Torrent) (ALL)/Tougen Anki/Episode 3_tmp/Episode 3.mkv")
        file("downloads/Nyaa (Torrent) (ALL)/Tougen Anki/Episode 4/external.json")
        file("downloads/Other (EN)/Your Name/Movie/Movie.mp4")

        val expected = mapOf("Tougen Anki" to listOf("Episode 1", "Episode 2"), "Your Name" to listOf("Movie"))
        scan().summary() shouldBe expected
        scan("downloads").summary() shouldBe expected
        scan("downloads/Nyaa (Torrent) (ALL)").summary() shouldBe expected - "Your Name"
        scan("downloads").first().path.last() shouldBe "Tougen Anki"
    }

    @Test
    fun `puts loose files of download managers together`() {
        file("[Doomdos] - Ao Ashi - S02E01 [1080p IQIYI WEB-DL] [Aoashi].mkv")
        file("[Doomdos] - Ao Ashi - S02E02 [1080p IQIYI WEB-DL] [Aoashi].mkv")
        file("[Erai-raws] One Piece - 1071 [1080p][MultiSub].mkv")
        file("[SubsPlease] Kaiju No. 8 - 05 (1080p) [ABCD]/[SubsPlease] Kaiju No. 8 - 05 (1080p) [ABCD].mkv")
        file("The.Cold.S01E03.1080p.WEB-DL.mkv")
        file("[Group] Pack Show [BD]/[Group] Pack Show - 01.mkv")
        file("[Group] Pack Show [BD]/[Group] Pack Show - 02.mkv")

        scan().map { it.title to it.episodes.size } shouldContainExactly listOf(
            "Ao Ashi" to 2,
            "Kaiju No. 8" to 1,
            "One Piece" to 1,
            "Pack Show" to 2,
            "The Cold" to 1,
        )
    }

    @Test
    fun `puts loose files together in folders that are only places`() {
        file("Anime/localanime/[Doomdos] - Ao Ashi - S02E01 [1080p].mkv")
        file("Anime/localanime/[Doomdos] - Ao Ashi - S02E02 [1080p].mkv")
        file("Anime/localanime/Bocchi/1.mkv")
        file("Anime/Stuff/[A] One - 01.mkv")
        file("Anime/Stuff/[A] Two - 01.mkv")

        scan("Anime").map { it.title } shouldContainExactly listOf("Ao Ashi", "Bocchi", "One", "Two")
    }

    @Test
    fun `doesn't list a folder twice that is in another shared one`() {
        file("anime/localanime/Bocchi/1.mkv")
        file("anime/More/Other/1.mkv")

        val animes = scan("anime/localanime", "anime", "anime/localanime")

        animes.map { it.title } shouldContainExactly listOf("Bocchi", "Other")
    }

    @Test
    fun `keeps the same IDs when something is added`() {
        file("Bocchi/1.mkv")
        val before = scan().single()
        file("Bocchi/2.mkv")
        file("Another/1.mkv")
        val after = scan().last()

        after.id shouldBe before.id
        after.episodes.last().id shouldBe before.episodes.single().id
    }
}
