package io.github.zustuser.yomerune

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A card that is swiped (prototype `swipeBind`): to the left = [leftLabel] (red), to the right = [rightLabel] (blue, only while [rightEnabled]).
 * The colour and the label come out from under the card as it moves; past the line (the label seen whole) letting go does it, before that the
 * card springs back. [onSwipe] is called when a drag begins (the one-time hint can go away). The content draws the card itself (its own
 * background); [shape] is only for the colour behind it.
 */
@Composable
fun SwipeCard(
    leftLabel: String,
    onLeft: () -> Unit,
    modifier: Modifier = Modifier,
    rightLabel: String? = null,
    rightEnabled: Boolean = true,
    onRight: () -> Unit = {},
    enabled: Boolean = true,
    shape: RoundedCornerShape = RoundedCornerShape(14.dp),
    leftIcon: String = "✕",
    rightIcon: String = "↶",
    onSwipe: () -> Unit = {},
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    val density = LocalDensity.current
    val limit = with(density) { 132.dp.toPx() }
    val labelShift = with(density) { 130.dp.toPx() }
    val onLeftNow by rememberUpdatedState(onLeft)
    val onRightNow by rememberUpdatedState(onRight)
    val canRight = rightLabel != null && rightEnabled

    BoxWithConstraints(modifier) {
        val width = with(density) { maxWidth.toPx() }
        val f = minOf(1f, abs(offsetX.value) / limit)
        val ready = f >= 1f
        if (offsetX.value > 0f && rightLabel != null) {
            Box(
                Modifier.matchParentSize().background(
                    Brush.horizontalGradient(listOf(Ui.accent.copy(alpha = (if (ready) 0.42f else 0.26f) * f), Color.Transparent)), shape
                ).padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(Modifier.offset { IntOffset(-maxOf(0f, labelShift - offsetX.value).roundToInt(), 0) }, verticalAlignment = Alignment.CenterVertically) {
                    Text(rightIcon, color = Ui.accent, fontSize = 18.sp)
                    Spacer(Modifier.width(8.dp))
                    TText(rightLabel, 14f, Ui.accent, bold = true)
                }
            }
        } else if (offsetX.value < 0f) {
            Box(
                Modifier.matchParentSize().background(
                    Brush.horizontalGradient(listOf(Color.Transparent, Ui.danger.copy(alpha = (if (ready) 0.42f else 0.26f) * f))), shape
                ).padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Row(Modifier.offset { IntOffset(maxOf(0f, labelShift + offsetX.value).roundToInt(), 0) }, verticalAlignment = Alignment.CenterVertically) {
                    Text(leftIcon, color = Ui.danger, fontSize = 18.sp)
                    Spacer(Modifier.width(8.dp))
                    TText(leftLabel, 14f, Ui.danger, bold = true)
                }
            }
        }
        Box(
            Modifier.offset { IntOffset(offsetX.value.roundToInt(), 0) }.pointerInput(enabled, canRight) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { onSwipe() },
                    onDragEnd = {
                        val v = offsetX.value
                        scope.launch {
                            if (abs(v) >= limit) {
                                val left = v < 0
                                offsetX.animateTo(if (left) -width else width, tween(190))
                                if (left) onLeftNow() else onRightNow()
                                offsetX.snapTo(0f)
                            } else {
                                offsetX.animateTo(0f, tween(190))
                            }
                        }
                    },
                    onDragCancel = { scope.launch { offsetX.animateTo(0f, tween(190)) } },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        val next = offsetX.value + amount
                        scope.launch { offsetX.snapTo(if (next > 0f && !canRight) 0f else next) }
                    }
                )
            }
        ) { content() }
    }
}

/** The vertical pair of dots that tells the quiz has two ways: the one in use is filled with the accent colour. */
@Composable
fun ModeDots(second: Boolean, dot: Dp = 5.dp) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        for (i in 0..1) {
            Box(Modifier.size(dot).background(if ((i == 1) == second) Ui.accent else Ui.line, CircleShape))
        }
    }
}
