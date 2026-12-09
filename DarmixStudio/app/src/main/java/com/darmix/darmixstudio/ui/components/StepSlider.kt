package com.darmix.darmixstudio.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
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
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            modifier = Modifier.weight(1f)
        )
        StepTarget("+", "Aumentar", enabled) { nudge(1) }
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
                detectTapGestures(onPress = {
                    coroutineScope {
                        val repeat = launch {
                            step()
                            delay(450L)
                            while (isActive) {
                                step()
                                delay(70L)
                            }
                        }
                        tryAwaitRelease()
                        repeat.cancel()
                    }
                })
            }
    ) {
        Text(
            symbol,
            style = MaterialTheme.typography.titleLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        )
    }
}
