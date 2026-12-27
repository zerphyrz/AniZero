package app.anizero.mac

import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.ui.res.loadXmlImageVector
import androidx.compose.ui.unit.Density
import eu.kanade.tachiyomi.R
import io.kotest.matchers.collections.shouldBeEmpty
import org.junit.jupiter.api.Test
import org.xml.sax.InputSource

class PicturesTest {
    /** These are only used by Android itself, or are drawn in another way. */
    private val others = setOf("cover_error", "ic_launch_empty", "line_divider", "material_popup_background")

    @Test
    fun `every picture of the Android app can be drawn`() {
        val failed = R.drawable::class.java.fields.filter {
            it.type == Int::class.java && '$' !in it.name
        }.mapNotNull { field ->
            val id = field.getInt(null)
            val file = MacResources.file(id)
            val result = runCatching {
                if (!file.endsWith(".xml")) return@runCatching
                val text = MacResources.open(id).reader().readText()
                if ("<animated-vector" in text) {
                    val picture = AnimatedImageVector.of(id)
                    check(picture.totalDuration > 0)
                    listOf(0, picture.totalDuration / 2, picture.totalDuration).forEach(picture::at)
                } else {
                    loadXmlImageVector(InputSource(text.reader()), Density(1f))
                }
            }
            result.exceptionOrNull()?.let { "${field.name}: $it" }.takeIf { field.name !in others }
        }
        failed.shouldBeEmpty()
    }
}
