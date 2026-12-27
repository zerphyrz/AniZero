@file:JvmName("MacResourcesKt")
@file:Suppress("DEPRECATION")

package androidx.compose.ui.res

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Density
import app.anizero.mac.MacResources
import org.xml.sax.InputSource
import java.util.concurrent.ConcurrentHashMap

private val vectors = ConcurrentHashMap<Int, ImageVector>()
private val bitmaps = ConcurrentHashMap<Int, ImageBitmap>()

private fun vector(id: Int) = vectors.getOrPut(id) {
    MacResources.open(id).use { loadXmlImageVector(InputSource(it), Density(1f)) }
}

private fun bitmap(id: Int) = bitmaps.getOrPut(id) { MacResources.open(id).use(::loadImageBitmap) }

@Composable
fun painterResource(id: Int): Painter {
    if (MacResources.file(id).endsWith(".xml")) return rememberVectorPainter(vector(id))
    return remember(id) { BitmapPainter(bitmap(id)) }
}

@Composable
fun ImageVector.Companion.vectorResource(id: Int): ImageVector = vector(id)

@Composable
fun ImageBitmap.Companion.imageResource(id: Int): ImageBitmap = bitmap(id)

@Composable
fun colorResource(id: Int) = androidx.compose.ui.graphics.Color(MacResources.color(id))
