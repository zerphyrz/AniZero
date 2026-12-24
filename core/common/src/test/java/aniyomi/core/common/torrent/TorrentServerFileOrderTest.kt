package aniyomi.core.common.torrent

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TorrentServerFileOrderTest {

    @Test
    fun `numbers are sorted by value`() {
        val paths = listOf("Show/Show 2.mkv", "Show/Show 11.mkv", "Show/Show 3.mkv")

        assertEquals(listOf(0, 2, 1), TorrentServerFileOrder.sort(paths))
    }

    @Test
    fun `numbers come before letters`() {
        val paths = listOf("Show/Extras.mkv", "Show/01.mkv", "Show/Bonus.mkv")

        assertEquals(listOf(1, 2, 0), TorrentServerFileOrder.sort(paths))
    }
}
