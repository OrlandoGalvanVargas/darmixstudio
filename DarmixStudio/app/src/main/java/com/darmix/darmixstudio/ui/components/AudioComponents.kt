package com.darmix.darmixstudio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

@Composable
fun LevelMeter(level: Float, modifier: Modifier = Modifier) {
    val db = if (level <= 0f) -60f else 20f * log10(level)
    val fraction = ((db + 60f) / 60f).coerceIn(0f, 1f)
    val color = when {
        level >= 0.98f -> MaterialTheme.colorScheme.error
        db > -6f -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Box(
        modifier
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .background(color)
        )
    }
}

data class TimelineView(val start: Long, val length: Long) {
    val end: Long get() = start + length
}

@Composable
fun TrackWaveform(
    peaks: FloatArray?,
    trackStart: Long,
    trackLength: Long,
    view: TimelineView,
    playhead: Long,
    active: Boolean,
    clipStart: Long,
    clipEnd: Long,
    fadeIn: Long,
    fadeOut: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    audioStart: Long = 0L
) {
    val waveColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val background = MaterialTheme.colorScheme.surfaceVariant
    val headColor = MaterialTheme.colorScheme.error
    val fadeColor = MaterialTheme.colorScheme.tertiary
    val currentView by rememberUpdatedState(view)
    val currentSeek by rememberUpdatedState(onSeek)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(background)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val v = currentView
                    val ratio = (offset.x / size.width).coerceIn(0f, 1f)
                    currentSeek(v.start + (ratio * v.length).toLong())
                }
            }
    ) {
        if (view.length <= 0L) return@Canvas
        val pxPerFrame = size.width / view.length.toFloat()
        fun xOf(frame: Long): Float = (frame - view.start) * pxPerFrame
        val x0 = xOf(trackStart)
        val x1 = xOf(trackStart + trackLength)
        val c0 = xOf(trackStart + clipStart)
        val hiddenUntil = xOf(trackStart + audioStart)
        val c1 = xOf(trackStart + clipEnd)
        val left = max(0f, c0)
        val right = min(size.width, c1)
        if (right > left) {
            drawRect(color = waveColor.copy(alpha = 0.12f), topLeft = Offset(left, 0f), size = Size(right - left, size.height))
        }
        if (peaks != null && peaks.isNotEmpty() && x1 > x0) {
            val mid = size.height / 2f
            val bucketWidth = (x1 - x0) / peaks.size
            val firstBucket = max(0, ((0f - x0) / bucketWidth).toInt() - 1)
            val lastBucket = min(peaks.size, ((size.width - x0) / bucketWidth).toInt() + 2)
            val step = max(1, (1f / max(bucketWidth, 0.0001f)).toInt())
            var i = firstBucket - firstBucket % step
            while (i < lastBucket) {
                var p = 0f
                val endIndex = min(peaks.size, i + step)
                for (j in i until endIndex) p = max(p, peaks[j])
                val x = x0 + i * bucketWidth
                if (x in 0f..size.width && x >= hiddenUntil) {
                    val inside = x >= c0 && x <= c1
                    val color = if (inside) waveColor else waveColor.copy(alpha = 0.25f)
                    val h = (p.coerceIn(0f, 1f) * mid).coerceAtLeast(0.5f)
                    drawLine(color, Offset(x, mid - h), Offset(x, mid + h), strokeWidth = max(1f, bucketWidth * step))
                }
                i += step
            }
        }
        if (fadeIn > 0L) {
            drawLine(fadeColor, Offset(c0, size.height), Offset(xOf(trackStart + clipStart + fadeIn), 0f), strokeWidth = 2f)
        }
        if (fadeOut > 0L) {
            drawLine(fadeColor, Offset(xOf(trackStart + clipEnd - fadeOut), 0f), Offset(c1, size.height), strokeWidth = 2f)
        }
        val hx = xOf(playhead)
        if (hx in 0f..size.width) {
            drawLine(headColor, Offset(hx, 0f), Offset(hx, size.height), strokeWidth = 2f)
        }
    }
}

@Composable
fun TimelineRuler(
    view: TimelineView,
    sampleRate: Int,
    beatFrames: Double,
    beatsPerBar: Int,
    playhead: Long,
    loopActive: Boolean,
    loopStart: Long,
    loopEnd: Long,
    onSeek: (Long) -> Unit,
    onViewChange: (TimelineView) -> Unit,
    modifier: Modifier = Modifier,
    onLoopChange: ((Long, Long) -> Unit)? = null
) {
    val measurer = rememberTextMeasurer()
    val lineColor = MaterialTheme.colorScheme.outline
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val background = MaterialTheme.colorScheme.surfaceVariant
    val loopColor = MaterialTheme.colorScheme.primary
    val headColor = MaterialTheme.colorScheme.error
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = labelColor)
    val currentView by rememberUpdatedState(view)
    val currentSeek by rememberUpdatedState(onSeek)
    val currentChange by rememberUpdatedState(onViewChange)
    val currentLoopChange by rememberUpdatedState(onLoopChange)
    val currentLoop by rememberUpdatedState(Triple(loopActive, loopStart, loopEnd))
    val currentBeat by rememberUpdatedState(beatFrames)
    val minimumLoop = (sampleRate / 10).toLong().coerceAtLeast(1L)
    val density = LocalDensity.current
    val handleSlop = with(density) { 24.dp.toPx() }
    val snapDistance = with(density) { 10.dp.toPx() }
    val handleWidth = with(density) { 3.dp.toPx() }
    val gripWidth = with(density) { 10.dp.toPx() }
    val gripHeight = with(density) { 14.dp.toPx() }
    var dragStart by remember { mutableStateOf<Long?>(null) }
    var dragEnd by remember { mutableStateOf<Long?>(null) }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(background)
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val v = currentView
                    if (size.width <= 0) return@detectTransformGestures
                    val framesPerPx = v.length.toDouble() / size.width
                    val anchor = v.start + centroid.x * framesPerPx
                    val newLength = (v.length / zoom.toDouble()).toLong()
                    val newFramesPerPx = newLength.toDouble() / size.width
                    val newStart = (anchor - centroid.x * newFramesPerPx - pan.x * newFramesPerPx).toLong()
                    currentChange(TimelineView(newStart, newLength))
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val v = currentView
                    val ratio = (offset.x / size.width).coerceIn(0f, 1f)
                    currentSeek(v.start + (ratio * v.length).toLong())
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val (active, initialStart, initialEnd) = currentLoop
                    val commit = currentLoopChange
                    val v = currentView
                    if (!active || commit == null || size.width <= 0 || v.length <= 0L) return@awaitEachGesture
                    val framesPerPx = v.length.toDouble() / size.width
                    fun xOf(frame: Long): Float = ((frame - v.start) / framesPerPx).toFloat()
                    val toStart = abs(down.position.x - xOf(initialStart))
                    val toEnd = abs(down.position.x - xOf(initialEnd))
                    val handle = when {
                        toStart <= handleSlop && toStart <= toEnd -> 0
                        toEnd <= handleSlop -> 1
                        else -> -1
                    }
                    if (handle < 0) return@awaitEachGesture
                    down.consume()
                    var start = initialStart
                    var end = initialEnd
                    dragStart = start
                    dragEnd = end
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        change.consume()
                        var frame = (v.start + change.position.x * framesPerPx).toLong()
                        val beat = currentBeat
                        if (beat > 0.0) {
                            val snapped = (Math.round(frame / beat) * beat).toLong()
                            if (abs(snapped - frame) / framesPerPx <= snapDistance) frame = snapped
                        }
                        if (handle == 0) start = frame.coerceIn(0L, maxOf(0L, end - minimumLoop)) else end = frame.coerceAtLeast(start + minimumLoop)
                        dragStart = start
                        dragEnd = end
                    }
                    dragStart = null
                    dragEnd = null
                    if (start != initialStart || end != initialEnd) commit(start, end)
                }
            }
    ) {
        if (view.length <= 0L) return@Canvas
        val pxPerFrame = size.width / view.length.toFloat()
        fun xOf(frame: Double): Float = ((frame - view.start) * pxPerFrame).toFloat()

        val shownStart = dragStart ?: loopStart
        val shownEnd = dragEnd ?: loopEnd
        if (loopActive && shownEnd > shownStart) {
            val a = max(0f, xOf(shownStart.toDouble()))
            val b = min(size.width, xOf(shownEnd.toDouble()))
            if (b > a) drawRect(loopColor.copy(alpha = 0.22f), topLeft = Offset(a, 0f), size = Size(b - a, size.height))
            listOf(xOf(shownStart.toDouble()), xOf(shownEnd.toDouble())).forEach { x ->
                if (x in -gripWidth..size.width + gripWidth) {
                    drawLine(loopColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = handleWidth)
                    drawRect(
                        loopColor,
                        topLeft = Offset(x - gripWidth / 2f, size.height - gripHeight),
                        size = Size(gripWidth, gripHeight)
                    )
                }
            }
        }

        val labelTop = 4f
        if (beatFrames > 0.0) {
            val barFrames = beatFrames * beatsPerBar
            val beatPx = beatFrames * pxPerFrame
            val barPx = barFrames * pxPerFrame
            var labelEvery = 1
            while (barPx * labelEvery < 44.0 && labelEvery < 4096) labelEvery *= 2
            var lineEvery = 1
            while (barPx * lineEvery < 6.0 && lineEvery < 4096) lineEvery *= 2
            val firstBar = kotlin.math.floor(view.start / barFrames).toLong()
            val lastBar = kotlin.math.ceil(view.end / barFrames).toLong()
            var bar = firstBar
            while (bar <= lastBar) {
                val barStart = bar * barFrames
                if (bar % lineEvery == 0L) {
                    val x = xOf(barStart)
                    if (x in 0f..size.width) {
                        drawLine(lineColor, Offset(x, size.height * 0.35f), Offset(x, size.height), strokeWidth = 1.5f)
                        if (bar % labelEvery == 0L && bar >= 0) {
                            drawText(measurer, (bar + 1).toString(), topLeft = Offset(x + 3f, labelTop), style = labelStyle)
                        }
                    }
                }
                if (beatPx >= 10.0) {
                    for (beat in 1 until beatsPerBar) {
                        val x = xOf(barStart + beat * beatFrames)
                        if (x in 0f..size.width) {
                            drawLine(lineColor.copy(alpha = 0.5f), Offset(x, size.height * 0.7f), Offset(x, size.height), strokeWidth = 1f)
                        }
                    }
                }
                bar++
            }
        }
        val hx = xOf(playhead.toDouble())
        if (hx in 0f..size.width) {
            drawLine(headColor, Offset(hx, 0f), Offset(hx, size.height), strokeWidth = 2.5f)
        }
        val secondsLabel = "%.1f s".format(view.length.toDouble() / sampleRate.coerceAtLeast(1))
        val measured = measurer.measure(secondsLabel, labelStyle)
        drawText(measured, topLeft = Offset(size.width - measured.size.width - 4f, labelTop))
    }
}

@Composable
fun TunerMeter(cents: Float, listening: Boolean, inTune: Boolean, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val marks = MaterialTheme.colorScheme.outline
    val needle = when {
        !listening -> MaterialTheme.colorScheme.outline
        inTune -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(track)
    ) {
        val center = size.width / 2f
        val perCent = size.width / 100f
        for (c in -50..50 step 10) {
            val x = center + c * perCent
            val h = if (c == 0) size.height else size.height * 0.35f
            drawLine(marks, Offset(x, size.height - h), Offset(x, size.height), strokeWidth = if (c == 0) 2.5f else 1f)
        }
        if (listening) {
            val x = center + cents.coerceIn(-50f, 50f) * perCent
            drawLine(needle, Offset(x, 0f), Offset(x, size.height), strokeWidth = 6f)
        }
    }
}
