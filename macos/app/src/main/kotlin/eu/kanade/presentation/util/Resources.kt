package eu.kanade.presentation.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import eu.kanade.tachiyomi.R

/** The only picture this is used for is R.drawable.cover_error, which is made of layers. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun rememberResourceBitmapPainter(id: Int): BitmapPainter {
    val color = colorResource(R.color.cover_placeholder)
    return remember(color) {
        val bitmap = ImageBitmap(SIZE, SIZE)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(SIZE.toFloat(), SIZE.toFloat())) {
            drawRect(color)
            translate(MARGIN, MARGIN) {
                scale((SIZE - 2 * MARGIN) / PICTURE_SIZE, androidx.compose.ui.geometry.Offset.Zero) {
                    drawPath(PathParser().parsePathString(PICTURE).toPath(), color)
                }
            }
        }
        BitmapPainter(bitmap)
    }
}

private const val SIZE = 240
private const val MARGIN = 96f
private const val PICTURE_SIZE = 24f
private const val PICTURE =
    "M21,5v6.59l-2.29,-2.3c-0.39,-0.39 -1.03,-0.39 -1.42,0L14,12.59 10.71,9.3c-0.39,-0.39 -1.02" +
        ",-0.39 -1.41,0L6,12.59 3,9.58L3,5c0,-1.1 0.9,-2 2,-2h14c1.1,0 2,0.9 2,2zM18,11.42l3,3.01L2" +
        "1,19c0,1.1 -0.9,2 -2,2L5,21c-1.1,0 -2,-0.9 -2,-2v-6.58l2.29,2.29c0.39,0.39 1.02,0.39 1.41," +
        "0l3.3,-3.3 3.29,3.29c0.39,0.39 1.02,0.39 1.41,0l3.3,-3.28z"
