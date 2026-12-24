package eu.kanade.tachiyomi.data.download.anime

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExternalVideoMatcherTest {
    private val mib = 1024 * 1024
    private val aoAshi = "[Doomdos] - Ao Ashi - S02E02 [1080p IQIYI WEB-DL] [Aoashi]"

    private fun find(video: ExternalVideo, vararg files: Pair<String, Long>) =
        ExternalVideoMatcher(video).find(
            files.map { (path, size) ->
                ExternalVideoMatcher.Candidate(path, path) { size }
            },
        )

    private fun episode(title: String, size: String? = null, name: String = "Episode 1", index: Int = 0) =
        ExternalVideo(listOf(title, "$title - $name"), name, size, index)

    @Test
    fun `file is called like the torrent`() {
        val size = (238.47 * mib).toLong()
        assertEquals("$aoAshi.mkv", find(episode(aoAshi, "238.47 MB"), "Other.mkv" to size, "$aoAshi.mkv" to size))
        assertEquals("$aoAshi (1).mkv", find(episode(aoAshi), "$aoAshi (1).mkv" to 1))
    }

    @Test
    fun `other characters are used in the file name`() {
        assertEquals("Re_Zero_ Part 2 - 01.mkv", find(episode("Re:Zero? Part 2 - 01"), "Re_Zero_ Part 2 - 01.mkv" to 1))
    }

    @Test
    fun `other episodes aren't mistaken for it`() {
        val video = episode("[Erai-raws] Yomi no Tsugai - 2 [1080p]", "377.0 MB")
        assertNull(
            find(
                video,
                "[Erai-raws] Yomi no Tsugai - 22 [1080p].mkv" to 407L * mib,
                "[Erai-raws] Yomi no Tsugai - 23 [1080p].mkv" to 390L * mib,
            ),
        )
        assertNull(find(episode("Another anime"), "Some anime/Episode 1.mkv" to 1))
    }

    @Test
    fun `title differs from the file`() {
        val title = "The Cold Sato-san is Only Sweet to Me S01E02 1080p BILI WEB-DL JPN AAC2.0 (Multi)"
        val file = "The.Cold.Sato-san.is.Only.Sweet.to.Me.S01E02.Second.First.Love.1080p.BILI.WEB-DL.JPN.mkv"
        assertEquals(file, find(episode(title, "271.2 MiB"), file to (271.2 * mib).toLong()))
        // The first episode has nearly the same name
        assertNull(find(episode(title, "271.2 MiB"), file.replace("E02", "E01") to (283.2 * mib).toLong()))
        // Something else with the same size
        assertNull(find(episode(title, "271.2 MiB"), "Holiday video.mkv" to (271.2 * mib).toLong()))
    }

    @Test
    fun `videos that aren't finished are ignored`() {
        assertNull(find(episode(aoAshi, "238.47 MB"), "$aoAshi.mkv" to 90L * mib))
    }

    @Test
    fun `torrent with several files`() {
        val pack = "[whomst-mini] Cyberpunk Edgerunners - S02 [WEB 1080p AV1 Opus]"
        val files = arrayOf(
            "$pack/Cyberpunk - S02E10.mkv" to 3L,
            "$pack/Cyberpunk - S02E02.mkv" to 2L,
            "$pack/Cyberpunk - S02E01.mkv" to 1L,
            "$pack/info.nfo" to 1L,
        )
        assertEquals("$pack/Cyberpunk - S02E01.mkv", find(episode(pack), *files))
        assertEquals("$pack/Cyberpunk - S02E02.mkv", find(episode(pack, index = 2), *files))
        assertEquals("$pack/Cyberpunk - S02E10.mkv", find(episode(pack, name = "Cyberpunk - S02E10.mkv"), *files))
        assertEquals("$pack/Cyberpunk - S02E01.mkv", find(episode(pack, index = 4), *files))
    }

    @Test
    fun `only folders that may have it are searched`() {
        val matcher = ExternalVideoMatcher(episode(aoAshi))
        assertTrue(matcher.mayContain("Ao Ashi"))
        assertTrue(matcher.mayContain(aoAshi))
        assertFalse(matcher.mayContain("Yomi no Tsugai"))
    }

    @Test
    fun `sizes are parsed`() {
        assertTrue(ExternalVideoMatcher.parseSize("3.28 GiB").any { (3.28 * 1024 * mib).toLong() in it })
        assertTrue(ExternalVideoMatcher.parseSize("Group • 238.47 MB").any { 238_470_000L in it })
        assertTrue(ExternalVideoMatcher.parseSize("Doomdos").isEmpty())
        assertTrue(ExternalVideoMatcher.parseSize(null).isEmpty())
    }
}
