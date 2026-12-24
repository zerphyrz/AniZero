package eu.kanade.tachiyomi.data.download.anime

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExternalDownloadMatcherTest {

    private val hash = "b5cb545da2a27f1d6a65d2ffd0a2d84376458b2b"
    private val nyaaTitle = "[Doomdos] - Ao Ashi - S02E02 [1080p IQIYI WEB-DL] [Aoashi]"

    @Test
    fun `a torrent saved by 1DM+ under its own name is found by the title of the Nyaa entry`() {
        val keys = ExternalDownloadMatcher.keys(
            fromDownload = listOf(hash, "$nyaaTitle - Episode 1", "1080p"),
            fromEntry = listOf("$nyaaTitle - Episode 1", nyaaTitle),
        )

        val match = ExternalDownloadMatcher.match("$nyaaTitle.mkv", keys)

        assertNotNull(match)
        assertTrue(match!!.isSure)
        assertNull(ExternalDownloadMatcher.match("[Erai-raws] Yomi no Tsugai - 23 [1080p].mkv", keys))
    }

    @Test
    fun `short video titles aren't used as names`() {
        val keys = ExternalDownloadMatcher.keys(fromDownload = listOf("1080p", "Torrent"), fromEntry = emptyList())

        assertTrue(keys.isEmpty())
    }

    @Test
    fun `a file named after the info hash is the download`() {
        val keys = ExternalDownloadMatcher.keys(fromDownload = listOf(hash), fromEntry = listOf("Ao Ashi"))

        assertEquals(true, ExternalDownloadMatcher.match(hash, keys)?.fromDownload)
        assertEquals(true, ExternalDownloadMatcher.match(hash.uppercase(), keys)?.isSure)
    }

    @Test
    fun `the name of one episode isn't found in the name of a later one`() {
        val keys = ExternalDownloadMatcher.keys(fromDownload = listOf("Ao Ashi - Episode 1"), fromEntry = emptyList())

        assertNull(ExternalDownloadMatcher.match("Ao Ashi - Episode 10.mkv", keys))
        assertNotNull(ExternalDownloadMatcher.match("Ao Ashi - Episode 1.mkv", keys))
        assertNotNull(ExternalDownloadMatcher.match("Ao Ashi - Episode 1 (1).mkv", keys))
    }

    @Test
    fun `files with only the anime's title need the episode's number when there are several`() {
        val keys = ExternalDownloadMatcher.keys(fromDownload = emptyList(), fromEntry = listOf("Yomi no Tsugai"))
        val files = listOf(
            "[Erai-raws] Yomi no Tsugai - 22 [1080p CR WEBRip HEVC AAC][MultiSub][78B6249E].mkv",
            "[Erai-raws] Yomi no Tsugai - 23 [1080p CR WEBRip HEVC AAC][MultiSub][600BAD81].mkv",
        )

        val matches = files.map { name ->
            ExternalDownloadMatcher.match(name, keys)!!
                .copy(episode = ExternalDownloadMatcher.hasEpisodeNumber(name, 23.0))
        }

        assertEquals(matches[1], ExternalDownloadMatcher.best(matches))
        assertNull(ExternalDownloadMatcher.best(matches.map { it.copy(episode = false) }))
        assertEquals(matches[0], ExternalDownloadMatcher.best(matches.take(1)))
    }

    @Test
    fun `episode numbers ignore tags, resolutions and seasons`() {
        val erai = "[Erai-raws] Yomi no Tsugai - 23 [1080p CR WEBRip HEVC AAC][MultiSub][600BAD81].mkv"
        assertTrue(ExternalDownloadMatcher.hasEpisodeNumber(erai, 23.0))
        assertFalse(ExternalDownloadMatcher.hasEpisodeNumber(erai, 1080.0))

        val dkb = "[DKB] Yomi no Tsugai - S01E24 [1080p][HEVC x265 10bit][Multi-Audio][Multi-Subs][C49E949C].mkv"
        assertTrue(ExternalDownloadMatcher.hasEpisodeNumber(dkb, 24.0))
        assertFalse(ExternalDownloadMatcher.hasEpisodeNumber(dkb, 1.0))

        assertFalse(ExternalDownloadMatcher.hasEpisodeNumber(erai, null))
        assertFalse(ExternalDownloadMatcher.hasEpisodeNumber(erai, 23.5))
    }

    @Test
    fun `the torrent and the names it may be saved as are taken from the link`() {
        val magnet = "magnet:?xt=urn:btih:$hash&dn=Ao%20Ashi%20-%2002&tr=udp%3A%2F%2Ftracker"
        val fromMagnet = ExternalDownloadInfo.of(magnet, listOf("Ao Ashi - Episode 2"))
        assertEquals(hash, fromMagnet.infoHash)
        assertEquals(magnet, fromMagnet.torrent?.url)
        assertEquals(listOf("Ao Ashi - 02", "Ao Ashi - Episode 2"), fromMagnet.names)

        val stream = "http://127.0.0.1:0/stream/Ao%20Ashi%20-%2002.mkv?link=$hash&index=2&play"
        val fromStream = ExternalDownloadInfo.of(stream, emptyList())
        assertEquals(hash, fromStream.infoHash)
        assertEquals(2, fromStream.torrent?.index)
        assertEquals(listOf("Ao Ashi - 02.mkv"), fromStream.names)

        val video = ExternalDownloadInfo.of("https://example.org/video.mp4", listOf("Show - Episode 1"))
        assertNull(video.torrent)
        assertNull(video.infoHash)
    }
}
