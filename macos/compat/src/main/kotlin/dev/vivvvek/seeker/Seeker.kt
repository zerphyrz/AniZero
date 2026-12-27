package dev.vivvvek.seeker

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

@Immutable
data class Segment(val name: String, val start: Float, val color: Color = Color.Unspecified)

@Immutable
class SeekerColors(val progress: Color, val track: Color, val thumb: Color, val readAhead: Color)

object SeekerDefaults {
    fun seekerColors(progressColor: Color, trackColor: Color, thumbColor: Color, readAheadColor: Color) =
        SeekerColors(progressColor, trackColor, thumbColor, readAheadColor)
}

/** A seek bar with chapters: there is a gap where one begins. */
@Composable
fun Seeker(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    readAheadValue: Float,
    segments: List<Segment>,
    colors: SeekerColors,
    modifier: Modifier = Modifier,
) {
    val interactions = remember { MutableInteractionSource() }
    val isHovered by interactions.collectIsHoveredAsState()
    var isDragged by remember { mutableStateOf(false) }
    val thumb by animateDpAsState(
        if (isDragged) {
            10.dp
        } else if (isHovered) {
            9.dp
        } else {
            8.dp
        },
    )
    val length = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
    val change by rememberUpdatedState(onValueChange)
    val finish by rememberUpdatedState(onValueChangeFinished)
    val currentRange by rememberUpdatedState(range)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .hoverable(interactions)
            .pointerInput(Unit) {
                val edge = EDGE.toPx()
                fun at(x: Float): Float {
                    val part = ((x - edge) / (size.width - 2 * edge)).coerceIn(0f, 1f)
                    return currentRange.start + part * (currentRange.endInclusive - currentRange.start)
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    isDragged = true
                    change(at(down.position.x))
                    horizontalDrag(down.id) {
                        it.consume()
                        change(at(it.position.x))
                    }
                    isDragged = false
                    finish()
                }
            },
    ) {
        val edge = EDGE.toPx()
        val stroke = 4.dp.toPx()
        val gap = 1.dp.toPx()
        val width = size.width - 2 * edge
        fun x(position: Float) = edge + ((position - range.start) / length).coerceIn(0f, 1f) * width

        fun line(color: Color, from: Float, to: Float) {
            if (to > from) {
                drawLine(color, Offset(from, center.y), Offset(to, center.y), stroke, StrokeCap.Butt)
            }
        }

        val starts = segments.distinctBy { it.start }.sortedBy { it.start }.ifEmpty { listOf(Segment("", range.start)) }
        starts.forEachIndexed { index, segment ->
            val from = x(segment.start) + if (index == 0) 0f else gap
            val to = x(starts.getOrNull(index + 1)?.start ?: range.endInclusive) -
                if (index == starts.lastIndex) 0f else gap
            line(colors.track, from, to)
            line(colors.readAhead, from, minOf(to, x(readAheadValue)))
            line(if (segment.color == Color.Unspecified) colors.progress else segment.color, from, minOf(to, x(value)))
            if (segment.color != Color.Unspecified) line(segment.color.copy(alpha = 0.6f), maxOf(from, x(value)), to)
        }
        drawCircle(colors.thumb, thumb.toPx(), Offset(x(value), center.y))
    }
}

private val EDGE = 10.dp
