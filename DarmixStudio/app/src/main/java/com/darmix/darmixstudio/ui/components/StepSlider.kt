package com.darmix.darmixstudio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToLong

fun defaultSliderStep(range: ClosedFloatingPointRange<Float>): Float =
    if (range.endInclusive - range.start <= 1.5f) 0.01f else 1f

@Composable
fun StepSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    step: Float = defaultSliderStep(valueRange),
    enabled: Boolean = true
) {
    val latest = remember { floatArrayOf(value) }
    latest[0] = value
    val change by rememberUpdatedState(onValueChange)
    val range by rememberUpdatedState(valueRange)
    val increment by rememberUpdatedState(step)
    val nudge: (Int) -> Unit = { direction ->
        val current = latest[0].coerceIn(range.start, range.endInclusive)
        val units = (current / increment).roundToLong()
        val snapped = units * increment
        val base = if (abs(snapped - current) > increment * 0.001f && ((direction > 0 && snapped > current) || (direction < 0 && snapped < current))) {
            units
        } else {
            units + direction
        }
        val next = (base * increment).coerceIn(range.start, range.endInclusive)
        if (next != current) {
            latest[0] = next
            change(next)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        StepTarget("−", "Disminuir", enabled) { nudge(-1) }
        TrackSlider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = { next ->
                latest[0] = next
                change(next)
            },
            valueRange = valueRange,
            enabled = enabled,
            modifier = Modifier.weight(1f)
        )
        StepTarget("+", "Aumentar", enabled) { nudge(1) }
    }
}

@Composable
internal fun TrackSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    modifier: Modifier
) {
    val active = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.surfaceContainerHighest
    val disabled = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    val currentRange by rememberUpdatedState(valueRange)
    val currentChange by rememberUpdatedState(onValueChange)
    var dragging by remember { mutableStateOf(false) }
    Canvas(
        modifier
            .height(44.dp)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(value, valueRange)
                if (enabled) {
                    setProgress { target ->
                        currentChange(target.coerceIn(currentRange.start, currentRange.endInclusive))
                        true
                    }
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val inset = 10.dp.toPx()
                fun valueAt(x: Float): Float {
                    val width = (size.width - 2 * inset).coerceAtLeast(1f)
                    val fraction = ((x - inset) / width).coerceIn(0f, 1f)
                    val r = currentRange
                    return r.start + fraction * (r.endInclusive - r.start)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var crossed = false
                    val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                        change.consume()
                        crossed = true
                    }
                    if (slop != null && crossed) {
                        dragging = true
                        currentChange(valueAt(slop.position.x))
                        horizontalDrag(slop.id) { change ->
                            if (change.positionChange().x != 0f) currentChange(valueAt(change.position.x))
                            change.consume()
                        }
                        dragging = false
                    } else {
                        val up = currentEvent.changes.firstOrNull { it.id == down.id }
                        if (up != null && !up.pressed && !up.isConsumed &&
                            abs(up.position.x - down.position.x) < viewConfiguration.touchSlop &&
                            abs(up.position.y - down.position.y) < viewConfiguration.touchSlop
                        ) {
                            currentChange(valueAt(down.position.x))
                        }
                    }
                }
            }
    ) {
        val inset = 10.dp.toPx()
        val width = size.width - 2 * inset
        if (width <= 0f) return@Canvas
        val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
        val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
        val cy = size.height / 2f
        val track = 4.dp.toPx()
        val radius = CornerRadius(track / 2f)
        drawRoundRect(if (enabled) inactive else disabled.copy(alpha = 0.12f), topLeft = Offset(inset, cy - track / 2f), size = Size(width, track), cornerRadius = radius)
        val x = inset + width * fraction
        drawRoundRect(if (enabled) active else disabled, topLeft = Offset(inset, cy - track / 2f), size = Size(x - inset, track), cornerRadius = radius)
        drawCircle(if (enabled) active else disabled, radius = (if (dragging) 11.dp else 9.dp).toPx(), center = Offset(x, cy))
    }
}

@Composable
private fun StepTarget(symbol: String, description: String, enabled: Boolean, onStep: () -> Unit) {
    val step by rememberUpdatedState(onStep)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .semantics {
                contentDescription = description
                role = Role.Button
                onClick {
                    if (enabled) step()
                    enabled
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val slop = viewConfiguration.touchSlop
                coroutineScope {
                val scope = this
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var repeating = false
                    var cancelled = false
                    val job = scope.launch {
                        delay(450L)
                        repeating = true
                        while (isActive) {
                            step()
                            delay(70L)
                        }
                    }
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed ||
                            abs(change.position.x - down.position.x) > slop ||
                            abs(change.position.y - down.position.y) > slop
                        ) {
                            cancelled = true
                            break
                        }
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                    }
                    job.cancel()
                    if (!cancelled && !repeating) step()
                }
                }
            }
    ) {
        Text(
            symbol,
            style = MaterialTheme.typography.titleLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        )
    }
}
