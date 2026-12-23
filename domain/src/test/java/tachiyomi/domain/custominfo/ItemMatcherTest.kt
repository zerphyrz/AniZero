package tachiyomi.domain.custominfo

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.custominfo.service.ItemMatcher
import tachiyomi.domain.custominfo.service.ItemMatcher.Item
import tachiyomi.domain.custominfo.service.ReleaseName

class ItemMatcherTest {

    private val anilist = (1L..24L).map { Item(100 + it, "Ep. $it - Some name", it.toDouble()) }

    @Test
    fun `reads episode numbers of releases`() {
        mapOf(
            "[Erai-raws] Tougen Anki - 12 [1080p CR WEB-DL AVC AAC][MultiSub][12345678]" to 12.0,
            "(Erai-raws) Tougen Anki - 12 (1080p CR WEB-DL AVC AAC)(MultiSub)(12345678).mkv" to 12.0,
            "[SubsPlease] Tougen Anki - 07v2 (1080p) [ABCDEF12].mkv" to 7.0,
            "[SubsPlease] One Piece - 1122 (1080p) [ABCDEF12].mkv" to 1122.0,
            "[ASW] Some Show 2nd Season - 03 [1080p HEVC x265 10Bit][AAC]" to 3.0,
            "[Judas] Some Show - S02E05.mkv" to 5.0,
            "[ToonsHub] Some Show S01E12 1080p CR WEB-DL AAC2.0 H.264" to 12.0,
            "Some.Show.S01E12.1080p.WEB.H264-GROUP.mkv" to 12.0,
            "[Group]_Some_Show_-_04_[1080p].mkv" to 4.0,
            "[Group] Some Show - 11.5 [1080p].mkv" to 11.5,
            "[Batch] Some Show 📂 [Group] Some Show - 08 [1080p].mkv" to 8.0,
            "Season 1 📂 09.mkv" to 9.0,
            "[Group] Some Show 13 [720p].mkv" to 13.0,
            "[Group] Some Show - 01 ~ 12 [1080p][Batch]" to null,
            "[Group] Some Show - 01-12 [1080p][Batch]" to null,
            "[Group] Some Show S01 [1080p][Batch]" to null,
            "[Group] Some Movie [1080p].mkv" to null,
            "[Group] Some Show NCOP [1080p].mkv" to null,
        ).forEach { (name, number) ->
            (name to ReleaseName.parseEpisodeNumber(name)) shouldBe (name to number)
        }
    }

    @Test
    fun `gets the title to search for`() {
        mapOf(
            "[Erai-raws] Tougen Anki - 12 [1080p CR WEB-DL AVC AAC][MultiSub][12345678]" to "Tougen Anki",
            "[Group] Some Show - 01 ~ 12 [1080p][Batch]" to "Some Show",
            "[ToonsHub] Some Show S01E12 1080p CR WEB-DL AAC2.0 H.264" to "Some Show",
            "Some.Show.S01E12.1080p.WEB.H264-GROUP.mkv" to "Some Show",
            "[Group] Re:Zero kara Hajimeru - Break Time - 05 [1080p].mkv" to "Re:Zero kara Hajimeru - Break Time",
            "[Group] Some Show" to "Some Show",
            "86 - Eighty Six" to "86 - Eighty Six",
            "Mob Psycho 100 (2016)" to "Mob Psycho 100 (2016)",
            "[1080p]" to "[1080p]",
        ).forEach { (name, title) ->
            (name to ReleaseName.parseTitle(name)) shouldBe (name to title)
        }
    }

    @Test
    fun `matches a torrent of one episode`() {
        ItemMatcher.match(
            "[Erai-raws] Tougen Anki - 12 [1080p CR WEB-DL AVC AAC][MultiSub]",
            listOf(Item(1, "(Erai-raws) Tougen Anki - 12 (1080p CR WEB-DL AVC AAC)(MultiSub).mkv", 1.0)),
            anilist,
        ) shouldBe mapOf(1L to 112L)

        // The file name can be removed as it's the same as the title
        ItemMatcher.match(
            "[Erai-raws] Tougen Anki - 12 [1080p]",
            listOf(Item(1, "mkv", 1.0)),
            anilist,
        ) shouldBe mapOf(1L to 112L)
    }

    @Test
    fun `matches the files of a batch by their name`() {
        ItemMatcher.match(
            "[Group] Some Show - 01 ~ 03 [1080p]",
            listOf(
                Item(1, "[Group] Some Show - 02 [1080p].mkv", 1.0),
                Item(2, "[Group] Some Show - 01 [1080p].mkv", 2.0),
                Item(3, "[Group] Some Show NCOP [1080p].mkv", 3.0),
            ),
            anilist,
        ) shouldBe mapOf(1L to 102L, 2L to 101L)
    }

    @Test
    fun `matches other sources by the number of the source`() {
        ItemMatcher.match(
            "Some Manga",
            listOf(
                Item(1, "Chapter 5 - 3 days later", 5.0),
                Item(2, "Chapter 10.1", 10.1f.toDouble()),
                Item(3, "Extra", -1.0),
                Item(4, "Chapter 99", 99.0),
            ),
            listOf(Item(11, "a", 5.0), Item(12, "b", 5.0), Item(13, "c", 10.1), Item(14, "d", -1.0)),
        ) shouldBe mapOf(1L to 11L, 2L to 13L)
    }

    @Test
    fun `matches movies`() {
        val movie = listOf(Item(1, "[Group] Some Movie [1080p].mkv", 1.0))
        ItemMatcher.match("[Group] Some Movie [1080p]", movie, listOf(Item(11, "Movie", 1.0))) shouldBe
            mapOf(1L to 11L)
        ItemMatcher.match("[Group] Some Movie [1080p]", movie, anilist) shouldBe emptyMap()

        val episode = listOf(Item(1, "[Group] Some Show - 12 [1080p].mkv", 1.0))
        ItemMatcher.match("[Group] Some Show - 12 [1080p]", episode, listOf(Item(11, "Episode 1", 1.0))) shouldBe
            emptyMap()
    }
}
