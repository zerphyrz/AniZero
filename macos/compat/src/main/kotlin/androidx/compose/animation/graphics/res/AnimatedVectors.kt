package androidx.compose.animation.graphics.res

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter

@Composable
fun AnimatedImageVector.Companion.animatedVectorResource(id: Int): AnimatedImageVector = remember(id) { of(id) }

@Composable
fun rememberAnimatedVectorPainter(animatedImageVector: AnimatedImageVector, atEnd: Boolean): Painter {
    val duration = animatedImageVector.totalDuration
    val time by animateIntAsState(if (atEnd) duration else 0, tween(duration, easing = LinearEasing))
    return rememberVectorPainter(remember(animatedImageVector, time) { animatedImageVector.at(time) })
}
