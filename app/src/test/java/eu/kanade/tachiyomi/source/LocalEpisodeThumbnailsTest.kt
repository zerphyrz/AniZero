package eu.kanade.tachiyomi.source

import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.animesource.model.SEpisode
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import tachiyomi.source.local.image.anime.LocalEpisodeThumbnails

class LocalEpisodeThumbnailsTest {

    private fun episode(url: String, name: String) = SEpisode.create().also {
        it.url = url
        it.name = name
    }

    @Test
    fun `reuses the thumbnails that are already there`() {
        val byFile = mockk<UniFile>()
        val byTitle = mockk<UniFile>()
        val thumbnails = LocalEpisodeThumbnails(
            mapOf(
                "[Trix] Blue Box S01E01 v2.1-thumbnail" to byFile,
                "A title from episodes.json-thumbnail" to byTitle,
            ),
        )
        assertSame(byFile, thumbnails.find(episode("Blue Box/[Trix] Blue Box S01E01 v2.1.mkv", "First")))
        assertSame(byTitle, thumbnails.find(episode("Blue Box/02.mkv", "A title from episodes.json")))
        assertNull(thumbnails.find(episode("Blue Box/03.mkv", "03")))
    }
}
