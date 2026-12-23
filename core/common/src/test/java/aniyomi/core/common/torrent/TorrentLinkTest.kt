package aniyomi.core.common.torrent

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TorrentLinkTest {
    private val hash = "a122abe69a8c19cf60dfbaa002b79b136da44b36"

    @Test
    fun `magnets keep their trackers and file index`() {
        val magnet = "magnet:?xt=urn:btih:$hash&tr=http%3A%2F%2Ftracker%2Fannounce&index=4"
        assertEquals(TorrentLink(magnet, false, 4), TorrentLink.parse(magnet))
        assertEquals(0, TorrentLink.parse("magnet:?xt=urn:btih:$hash")?.index)
    }

    @Test
    fun `torrent files are recognized with and without a query`() {
        assertEquals(true, TorrentLink.parse("https://example.org/download/1.torrent")?.isFile)
        assertEquals(true, TorrentLink.parse("https://example.org/1.torrent?key=a")?.isFile)
    }

    @Test
    fun `torrent server links become the torrent they are for, whatever the port`() {
        val expected = TorrentLink("magnet:?xt=urn:btih:$hash", false, 2)
        assertEquals(expected, TorrentLink.parse("http://127.0.0.1:0/stream/a%20b.mkv?link=$hash&index=2&play"))
        assertEquals(
            expected,
            TorrentLink.parse("http://127.0.0.1:8090/stream/x?link=magnet%3A%3Fxt%3Durn%3Abtih%3A$hash&index=2&play"),
        )
    }

    @Test
    fun `videos aren't torrents`() {
        assertNull(TorrentLink.parse("https://example.org/video.mkv?index=1"))
        assertNull(TorrentLink.parse("http://127.0.0.1:4000/playlist.m3u8"))
        assertNull(TorrentLink.parse(""))
    }
}
