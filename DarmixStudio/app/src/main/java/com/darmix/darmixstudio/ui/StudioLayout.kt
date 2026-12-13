package com.darmix.darmixstudio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darmix.darmixstudio.R
import com.darmix.darmixstudio.audio.NativeEngine
import com.darmix.darmixstudio.data.Project
import com.darmix.darmixstudio.data.TrackModel
import com.darmix.darmixstudio.ui.components.TimelineView
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal object St {
    val Fondo = Ds.Fondo
    val Superficie = Color(0xFF181D23)
    val Tarjeta = Color(0xFF191E25)
    val Divisor = Color(0xFF2B323B)
    val Cabecera = Color(0xFF21272F)
    val Boton = Color(0xFF262D36)
    val BordeBoton = Color(0xFF353D48)
    val Elevado = Ds.Secundario
    val Linea = Color(0xFF262C33)
    val Marca = Color(0xFF3A424C)
    val MarcaMenor = Color(0xFF2A3038)
    val Texto = Ds.Texto
    val Tenue = Ds.Tenue
    val Apagado = Color(0xFF5D6570)
    val Desactivado = Color(0xFF3F4650)
    val Verde = Ds.Verde
    val Rojo = Color(0xFFF0524F)
    val RojoTexto = Color(0xFFFF7A77)
    val Azul = Color(0xFF3D7BF2)
    val Ambar = Color(0xFFF2A33A)
    val Gris = Color(0xFF5A626E)
    val Pistas = listOf(
        Color(0xFF2CAD75),
        Color(0xFF4E9BE3),
        Color(0xFF2EB8D0),
        Color(0xFFF0953A),
        Color(0xFF9B7BE8),
        Color(0xFFA7D74D)
    )
}

internal val StudioInset = 16.dp
internal val RulerHeight = 62.dp
internal val RulerTop = 12.dp

@Immutable
internal class MenuEntry(val label: String, val icon: Int, val enabled: Boolean, val moved: Boolean = false, val onClick: () -> Unit)

@Immutable
internal class TileEntry(val icon: Int, val label: String, val menuLabel: String, val enabled: Boolean, val menuIcon: Int = icon, val onClick: () -> Unit)

@Immutable
internal class LiveSample(val frame: Long, val level: Float)

@Immutable
internal class LiveTake(val trackId: Int, val isNew: Boolean, val from: Long, val samples: List<LiveSample>)

internal fun trackIcon(track: TrackModel): Int = when {
    track.drums != null -> R.drawable.st_drum
    track.backing != null -> R.drawable.st_note
    track.effects.active && track.effects.vocalMode -> R.drawable.st_mic
    track.effects.active && track.effects.voiceMode -> R.drawable.st_piano
    else -> R.drawable.st_guitar
}

internal fun trackColor(index: Int): Color = St.Pistas[((index % St.Pistas.size) + St.Pistas.size) % St.Pistas.size]

internal fun clockParts(frames: Long, sampleRate: Int): Pair<String, String> {
    val ms = max(0L, frames) * 1000L / sampleRate.coerceAtLeast(1)
    val minutes = ms / 60000L
    val seconds = (ms / 1000L) % 60L
    val hundredths = (ms % 1000L) / 10L
    return "%02d:%02d".format(minutes, seconds) to ".%02d".format(hundredths)
}

private fun levelFraction(level: Float): Float {
    if (level <= 0.000_001f) return 0f
    val db = 20f * log10(level)
    return ((db + 60f) / 60f).coerceIn(0f, 1f)
}

@Composable
internal fun StudioTopBar(name: String, recording: Boolean, onBack: () -> Unit, menu: List<MenuEntry>) {
    var open by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp)
    ) {
        IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.st_back), contentDescription = "Volver", tint = St.Texto, modifier = Modifier.size(24.dp))
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                name,
                color = St.Texto,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (recording) RecordingTag()
        }
        Box {
            IconButton(onClick = { open = true }, enabled = menu.isNotEmpty()) {
                Icon(painterResource(R.drawable.st_more), contentDescription = "Más opciones", tint = St.Texto, modifier = Modifier.size(22.dp))
            }
            DropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                containerColor = St.Elevado,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, St.Divisor),
                modifier = Modifier.widthIn(min = 236.dp)
            ) {
                menu.forEachIndexed { index, entry ->
                    if (index > 0 && menu[index - 1].moved && !entry.moved) {
                        Box(
                            Modifier
                                .padding(vertical = 6.dp)
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(St.Divisor)
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                entry.label,
                                color = if (entry.enabled) St.Texto else St.Desactivado,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                painterResource(entry.icon),
                                contentDescription = null,
                                tint = if (entry.enabled) St.Tenue else St.Desactivado,
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        enabled = entry.enabled,
                        contentPadding = PaddingValues(start = 16.dp, end = 24.dp),
                        modifier = Modifier.height(48.dp),
                        onClick = {
                            open = false
                            entry.onClick()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordingTag() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(St.Rojo.copy(alpha = 0.16f))
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(St.RojoTexto))
        Text("Grabando", color = St.RojoTexto, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun InfoBar(project: Project) {
    val (time, _) = clockParts(project.endFrame, project.sampleRate)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        modifier = Modifier.fillMaxWidth().height(36.dp).padding(horizontal = StudioInset)
    ) {
        InfoItem(R.drawable.st_note, "${project.bpm.roundToInt()} BPM", "Tempo")
        InfoItem(R.drawable.st_meter, "${project.beatsPerBar}/4", "Compás")
        InfoItem(R.drawable.st_clock, time, "Duración")
    }
}

@Composable
private fun InfoItem(icon: Int, text: String, description: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(painterResource(icon), contentDescription = description, tint = St.Tenue, modifier = Modifier.size(15.dp))
        Text(text, color = St.Texto, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
internal fun QuickTiles(tiles: List<TileEntry>) {
    if (tiles.isEmpty()) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .padding(start = StudioInset, end = StudioInset, top = 8.dp)
            .widthIn(max = 640.dp)
            .fillMaxWidth()
    ) {
        tiles.forEach { tile ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(St.Superficie)
                    .clickable(enabled = tile.enabled, role = Role.Button, onClick = tile.onClick)
            ) {
                Icon(painterResource(tile.icon), contentDescription = null, tint = if (tile.enabled) St.Texto else St.Desactivado, modifier = Modifier.size(21.dp))
                Text(
                    tile.label,
                    color = if (tile.enabled) St.Tenue else St.Desactivado,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun RecordStatus(meters: State<Meters>, takeFrom: Long, countIn: Long, beatFrames: Double, inputName: String) {
    val position = meters.value.position
    val counting = countIn > 0L && position < takeFrom && beatFrames > 0.0
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .padding(start = StudioInset, end = StudioInset, top = 10.dp)
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(St.Superficie)
            .padding(horizontal = 14.dp)
    ) {
        if (counting) {
            val total = max(1, (countIn / beatFrames).roundToInt())
            val beat = (floor((position - (takeFrom - countIn)) / beatFrames).toInt() + 1).coerceIn(1, total)
            Icon(painterResource(R.drawable.st_metronome), contentDescription = null, tint = St.Tenue, modifier = Modifier.size(18.dp))
            Text("Cuenta previa", color = St.Tenue, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("$beat/$total", color = St.Texto, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        } else {
            Text(
                "Entrada · $inputName",
                color = St.Tenue,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            SegmentMeter(meters.value.input)
        }
    }
}

@Composable
private fun SegmentMeter(level: Float) {
    val lit = (levelFraction(level) * 18f).roundToInt()
    Canvas(Modifier.width(106.dp).height(14.dp)) {
        val gap = 2.dp.toPx()
        val w = (size.width - gap * 17) / 18f
        for (i in 0 until 18) {
            val color = when {
                i >= lit -> Color(0xFF2C333C)
                i < 12 -> St.Verde
                i < 16 -> St.Ambar
                else -> St.Rojo
            }
            drawRoundRect(color, topLeft = Offset(i * (w + gap), 0f), size = Size(w, size.height), cornerRadius = CornerRadius(1.dp.toPx()))
        }
    }
}

private fun Modifier.timelinePinch(key: Any, onTransform: (Float, Float, Float) -> Unit): Modifier = pointerInput(key) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                val zoom = event.calculateZoom()
                val pan = event.calculatePan()
                val centroid = event.calculateCentroid(useCurrent = true)
                if (zoom != 1f || pan.x != 0f) onTransform(centroid.x, zoom, pan.x)
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } while (event.changes.any { it.pressed })
    }
}

@Composable
internal fun StudioTimeline(
    project: Project,
    view: TimelineView,
    meters: State<Meters>,
    peaks: Map<Int, FloatArray>,
    live: LiveTake?,
    onView: (TimelineView) -> Unit,
    onFit: () -> Unit,
    onSeek: (Long) -> Unit,
    onLoopRange: (Long, Long) -> Unit,
    onOpenTrack: (Int) -> Unit,
    onDuplicateTrack: (Int) -> Unit,
    onMute: (Int) -> Unit,
    onSolo: (Int) -> Unit,
    onMoveTrack: (Int, Long) -> Unit,
    onDrumsMoveBlocked: () -> Unit,
    modifier: Modifier = Modifier,
    empty: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val insetPx = with(density) { StudioInset.toPx() }
    val currentView by rememberUpdatedState(view)
    val currentOnView by rememberUpdatedState(onView)
    var loopPreview by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var scrub by remember { mutableStateOf<Long?>(null) }
    var selectedTrack by remember { mutableStateOf<Int?>(null) }
    var moveOffset by remember { mutableLongStateOf(0L) }
    val trackIds = project.tracks.map { it.id }
    LaunchedEffect(trackIds, live != null) {
        if (live != null || (selectedTrack != null && project.tracks.none { it.id == selectedTrack })) {
            selectedTrack = null
            moveOffset = 0L
        }
    }
    val loopOn = project.loopEnabled && project.hasLoop && project.tracks.isNotEmpty()
    val anySolo = project.tracks.any { it.solo }
    val listState = rememberLazyListState()
    val liveNew = live?.isNew == true
    LaunchedEffect(live?.trackId, liveNew) {
        if (liveNew) listState.animateScrollToItem(project.tracks.size)
    }

    BoxWithConstraints(modifier) {
        val contentPx = (constraints.maxWidth - 2 * insetPx).coerceAtLeast(1f)
        val panBy: (Float) -> Unit = { dx ->
            val v = currentView
            val framesPerPx = v.length / contentPx.toDouble()
            currentOnView(TimelineView((v.start - dx * framesPerPx).toLong(), v.length))
        }
        Column(
            Modifier
                .fillMaxSize()
                .timelinePinch(contentPx) { centroidX, zoom, panX ->
                    val v = currentView
                    val framesPerPx = v.length / contentPx.toDouble()
                    val x = (centroidX - insetPx).coerceIn(0f, contentPx)
                    val anchor = v.start + x * framesPerPx
                    val newLength = (v.length / zoom.toDouble()).toLong().coerceAtLeast(1L)
                    val newFramesPerPx = newLength / contentPx.toDouble()
                    val newStart = (anchor - x * newFramesPerPx - panX * newFramesPerPx).toLong()
                    currentOnView(TimelineView(newStart, newLength))
                }
        ) {
            StudioRuler(
                project = project,
                view = view,
                meters = meters,
                loopOn = loopOn,
                loopPreview = loopPreview,
                onLoopPreview = { loopPreview = it },
                onLoopCommit = onLoopRange,
                onScrub = { scrub = it },
                onSeek = { frame ->
                    selectedTrack = null
                    onSeek(frame)
                },
                onPan = panBy,
                onFit = onFit,
                modifier = Modifier.padding(start = StudioInset, end = StudioInset, top = RulerTop)
            )
            if (project.tracks.isEmpty() && live == null) {
                Box(Modifier.weight(1f).fillMaxWidth()) { empty() }
            } else {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val waveHeight = ((maxHeight - 12.dp) / 3 - 71.dp).coerceIn(56.dp, 150.dp)
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)
                ) {
                    itemsIndexed(project.tracks, key = { _, t -> t.id }) { index, track ->
                        val recordingHere = live != null && !live.isNew && live.trackId == track.id
                        val dim = !recordingHere && (track.mute || (anySolo && !track.solo))
                        TrackRow(
                            track = track,
                            color = if (recordingHere) St.Rojo else trackColor(index),
                            dim = dim,
                            peaks = peaks[track.id],
                            view = view,
                            waveHeight = waveHeight,
                            selected = selectedTrack == track.id,
                            selectionActive = selectedTrack != null,
                            movable = live == null && track.drums == null,
                            offset = if (selectedTrack == track.id) moveOffset else 0L,
                            beatFrames = project.beatFrames,
                            onOpen = {
                                selectedTrack = null
                                onOpenTrack(track.id)
                            },
                            onDuplicate = {
                                selectedTrack = null
                                onDuplicateTrack(track.id)
                            },
                            onMute = { onMute(track.id) },
                            onSolo = { onSolo(track.id) },
                            onSeek = onSeek,
                            onSelect = {
                                selectedTrack = track.id
                                moveOffset = 0L
                            },
                            onDeselect = {
                                selectedTrack = null
                                moveOffset = 0L
                            },
                            onBlocked = { onDrumsMoveBlocked() },
                            onMovePreview = { moveOffset = it },
                            onMoveCommit = { delta ->
                                moveOffset = 0L
                                onMoveTrack(track.id, delta)
                            },
                            onPan = panBy
                        )
                    }
                    if (live != null && live.isNew) {
                        item(key = "live") {
                            LiveRow(live = live, view = view, meters = meters, waveHeight = waveHeight)
                        }
                    }
                }
                }
            }
        }
        TimelineOverlay(
            view = view,
            meters = meters,
            scrub = scrub,
            loopOn = loopOn,
            loop = loopPreview ?: (project.loopStart to project.loopEnd),
            modifier = Modifier.matchParentSize().graphicsLayer { }
        )
    }
}

@Composable
private fun TimelineOverlay(
    view: TimelineView,
    meters: State<Meters>,
    scrub: Long?,
    loopOn: Boolean,
    loop: Pair<Long, Long>,
    modifier: Modifier
) {
    Canvas(modifier) {
        if (view.length <= 0L) return@Canvas
        val inset = StudioInset.toPx()
        val width = size.width - 2 * inset
        if (width <= 0f) return@Canvas
        val top = RulerTop.toPx()
        val rulerBottom = top + RulerHeight.toPx()
        fun xOf(frame: Long): Float = inset + ((frame - view.start).toDouble() / view.length * width).toFloat()
        if (loopOn) {
            val a = max(inset, xOf(loop.first))
            val b = min(inset + width, xOf(loop.second))
            if (b > a) drawRect(St.Azul.copy(alpha = 0.07f), topLeft = Offset(a, rulerBottom), size = Size(b - a, size.height - rulerBottom))
        }
        val head = scrub ?: meters.value.position
        val x = xOf(head)
        if (x < inset - 1f || x > inset + width + 1f) return@Canvas
        val line = 2.dp.toPx()
        drawRect(St.Rojo, topLeft = Offset(x - line / 2f, top + 8.dp.toPx()), size = Size(line, size.height - top - 8.dp.toPx()))
        val w = 14.dp.toPx()
        val h = 13.dp.toPx()
        val r = 2.dp.toPx()
        val path = Path().apply {
            moveTo(x - w / 2f + r, top)
            lineTo(x + w / 2f - r, top)
            quadraticTo(x + w / 2f, top, x + w / 2f, top + r)
            lineTo(x + w / 2f, top + h * 0.54f)
            lineTo(x, top + h)
            lineTo(x - w / 2f, top + h * 0.54f)
            lineTo(x - w / 2f, top + r)
            quadraticTo(x - w / 2f, top, x - w / 2f + r, top)
            close()
        }
        drawPath(path, St.Rojo)
    }
}

private const val GESTURE_TAP = 0
private const val GESTURE_PAN = 1
private const val GESTURE_SCRUB = 2
private const val GESTURE_LOOP_START = 3
private const val GESTURE_LOOP_END = 4
private const val GESTURE_LOOP_MOVE = 5

@Composable
private fun StudioRuler(
    project: Project,
    view: TimelineView,
    meters: State<Meters>,
    loopOn: Boolean,
    loopPreview: Pair<Long, Long>?,
    onLoopPreview: (Pair<Long, Long>?) -> Unit,
    onLoopCommit: (Long, Long) -> Unit,
    onScrub: (Long?) -> Unit,
    onSeek: (Long) -> Unit,
    onPan: (Float) -> Unit,
    onFit: () -> Unit,
    modifier: Modifier
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = St.Tenue, fontSize = 12.sp, fontFamily = DsSans)
    val beatStyle = TextStyle(color = St.Apagado, fontSize = 10.sp, fontFamily = DsSans)
    val currentView by rememberUpdatedState(view)
    val currentLoop by rememberUpdatedState(Triple(loopOn, project.loopStart, project.loopEnd))
    val currentBeat by rememberUpdatedState(project.beatFrames)
    val currentSeek by rememberUpdatedState(onSeek)
    val currentPan by rememberUpdatedState(onPan)
    val currentFit by rememberUpdatedState(onFit)
    val currentPreview by rememberUpdatedState(onLoopPreview)
    val currentCommit by rememberUpdatedState(onLoopCommit)
    val currentScrub by rememberUpdatedState(onScrub)
    val minimumLoop = (project.sampleRate / 10).toLong().coerceAtLeast(1L)
    var lastTap by remember { mutableLongStateOf(0L) }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(RulerHeight)
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                val handleSlop = 22.dp.toPx()
                val headSlop = 18.dp.toPx()
                val handleZone = 28.dp.toPx()
                val snapDistance = 10.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val v = currentView
                    if (size.width <= 0 || v.length <= 0L) return@awaitEachGesture
                    val framesPerPx = v.length / size.width.toDouble()
                    fun frameAt(x: Float): Long = (v.start + x * framesPerPx).toLong()
                    fun xOf(frame: Long): Float = ((frame - v.start) / framesPerPx).toFloat()
                    val (active, loopStart, loopEnd) = currentLoop
                    val headX = xOf(meters.value.position)
                    val toStart = abs(down.position.x - xOf(loopStart))
                    val toEnd = abs(down.position.x - xOf(loopEnd))
                    var mode = when {
                        active && down.position.y >= handleZone && toStart <= handleSlop && toStart <= toEnd -> GESTURE_LOOP_START
                        active && down.position.y >= handleZone && toEnd <= handleSlop -> GESTURE_LOOP_END
                        active && down.position.y >= handleZone && down.position.x > xOf(loopStart) && down.position.x < xOf(loopEnd) -> GESTURE_LOOP_MOVE
                        down.position.y < handleZone && abs(down.position.x - headX) <= headSlop -> GESTURE_SCRUB
                        else -> GESTURE_TAP
                    }
                    var moved = false
                    var start = loopStart
                    var end = loopEnd
                    var scrubFrame = frameAt(down.position.x)
                    var multi = false
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } > 1) {
                            multi = true
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed && !moved) {
                            multi = true
                            break
                        }
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        if (!moved && abs(change.position.x - down.position.x) > slop) {
                            moved = true
                            if (mode == GESTURE_TAP) mode = GESTURE_PAN
                        }
                        if (!moved) continue
                        change.consume()
                        when (mode) {
                            GESTURE_PAN -> currentPan(change.position.x - change.previousPosition.x)
                            GESTURE_SCRUB -> {
                                scrubFrame = frameAt(change.position.x.coerceIn(0f, size.width.toFloat())).coerceAtLeast(0L)
                                currentScrub(scrubFrame)
                            }
                            GESTURE_LOOP_START, GESTURE_LOOP_END -> {
                                var frame = frameAt(change.position.x)
                                val beat = currentBeat
                                if (beat > 0.0) {
                                    val snapped = (Math.round(frame / beat) * beat).toLong()
                                    if (abs(snapped - frame) / framesPerPx <= snapDistance) frame = snapped
                                }
                                if (mode == GESTURE_LOOP_START) start = frame.coerceIn(0L, max(0L, end - minimumLoop))
                                else end = frame.coerceAtLeast(start + minimumLoop)
                                currentPreview(start to end)
                            }
                            GESTURE_LOOP_MOVE -> {
                                val span = loopEnd - loopStart
                                var frame = (loopStart + (change.position.x - down.position.x) * framesPerPx).toLong()
                                val beat = currentBeat
                                if (beat > 0.0) {
                                    val snapped = (Math.round(frame / beat) * beat).toLong()
                                    if (abs(snapped - frame) / framesPerPx <= snapDistance) frame = snapped
                                }
                                start = frame.coerceAtLeast(0L)
                                end = start + span
                                currentPreview(start to end)
                            }
                        }
                    }
                    when {
                        multi -> {
                            currentScrub(null)
                            currentPreview(null)
                        }
                        mode == GESTURE_SCRUB && moved -> {
                            currentSeek(scrubFrame)
                            currentScrub(null)
                        }
                        (mode == GESTURE_LOOP_START || mode == GESTURE_LOOP_END || mode == GESTURE_LOOP_MOVE) && moved -> {
                            currentPreview(null)
                            if (start != loopStart || end != loopEnd) currentCommit(start, end)
                        }
                        !moved -> {
                            val now = down.uptimeMillis
                            if (now - lastTap < 300L) {
                                lastTap = 0L
                                currentFit()
                            } else {
                                lastTap = now
                                currentSeek(frameAt(down.position.x).coerceAtLeast(0L))
                            }
                        }
                    }
                }
            }
    ) {
        if (view.length <= 0L) return@Canvas
        val pxPerFrame = size.width / view.length.toDouble()
        fun xOf(frame: Double): Float = ((frame - view.start) * pxPerFrame).toFloat()
        val tickTop = 32.dp.toPx()
        val minorTop = 48.dp.toPx()
        val labelTop = 14.dp.toPx()
        val one = 1.dp.toPx().coerceAtLeast(1f)

        val (shownStart, shownEnd) = loopPreview ?: (project.loopStart to project.loopEnd)
        if (loopOn && shownEnd > shownStart) {
            val a = max(0f, xOf(shownStart.toDouble()))
            val b = min(size.width, xOf(shownEnd.toDouble()))
            if (b > a) {
                drawRoundRect(
                    St.Azul.copy(alpha = 0.28f),
                    topLeft = Offset(a, tickTop),
                    size = Size(b - a, size.height - tickTop - one),
                    cornerRadius = CornerRadius(3.dp.toPx())
                )
            }
        }

        val beatFrames = project.beatFrames
        if (beatFrames > 0.0) {
            val barFrames = beatFrames * project.beatsPerBar
            val barPx = barFrames * pxPerFrame
            var labelEvery = 1
            while (barPx * labelEvery < 34.dp.toPx() && labelEvery < 4096) labelEvery *= 2
            var lineEvery = 1
            while (barPx * lineEvery < 6.dp.toPx() && lineEvery < 4096) lineEvery *= 2
            val firstBar = max(0L, floor(view.start / barFrames).toLong())
            val lastBar = kotlin.math.ceil(view.end / barFrames).toLong()
            var bar = firstBar
            while (bar <= lastBar) {
                if (bar % lineEvery == 0L) {
                    val x = (xOf(bar * barFrames)).roundToInt().toFloat()
                    if (x >= -one && x <= size.width + one) {
                        val major = bar % labelEvery == 0L
                        drawRect(
                            if (major) St.Marca else St.MarcaMenor,
                            topLeft = Offset(x, if (major) tickTop else minorTop),
                            size = Size(one, size.height - (if (major) tickTop else minorTop))
                        )
                        if (major) {
                            val layout = measurer.measure((bar + 1).toString(), labelStyle)
                            if (x + 4f + layout.size.width <= size.width) drawText(layout, topLeft = Offset(x + 4f, labelTop))
                        }
                    }
                }
                bar++
            }
        }
        if (beatFrames > 0.0) {
            val beatPx = beatFrames * pxPerFrame
            val beats = project.beatsPerBar
            if (beatPx >= 8.dp.toPx()) {
                val beatTop = 50.dp.toPx()
                val subTop = 56.dp.toPx()
                val labelBeats = beatPx >= 36.dp.toPx()
                val subdivisions = when {
                    beatPx >= 96.dp.toPx() -> 4
                    beatPx >= 48.dp.toPx() -> 2
                    else -> 1
                }
                val firstBeat = max(0L, floor(view.start / beatFrames).toLong())
                val lastBeat = kotlin.math.ceil(view.end / beatFrames).toLong()
                var beat = firstBeat
                while (beat <= lastBeat) {
                    val x = xOf(beat * beatFrames).roundToInt().toFloat()
                    val inBar = (beat % beats).toInt()
                    if (inBar != 0 && x >= 0f && x <= size.width) {
                        drawRect(St.MarcaMenor, topLeft = Offset(x, beatTop), size = Size(one, size.height - beatTop))
                        if (labelBeats) {
                            val layout = measurer.measure("${beat / beats + 1}.${inBar + 1}", beatStyle)
                            if (x + 3f + layout.size.width <= size.width) drawText(layout, topLeft = Offset(x + 3f, labelTop + 1.dp.toPx()))
                        }
                    }
                    for (k in 1 until subdivisions) {
                        val sx = xOf(beat * beatFrames + beatFrames * k / subdivisions).roundToInt().toFloat()
                        if (sx >= 0f && sx <= size.width) drawRect(St.MarcaMenor, topLeft = Offset(sx, subTop), size = Size(one, size.height - subTop))
                    }
                    beat++
                }
            }
        }
        drawRect(St.Linea, topLeft = Offset(0f, size.height - one), size = Size(size.width, one))

        if (loopOn && shownEnd > shownStart) {
            val w = 8.dp.toPx()
            val top = 30.dp.toPx()
            listOf(shownStart, shownEnd).forEach { frame ->
                val x = xOf(frame.toDouble())
                if (x >= -w && x <= size.width + w) {
                    drawRoundRect(St.Azul, topLeft = Offset(x - w / 2f, top), size = Size(w, size.height - top), cornerRadius = CornerRadius(w / 2f))
                }
            }
        }
    }
}

@Composable
private fun TrackRow(
    track: TrackModel,
    color: Color,
    dim: Boolean,
    peaks: FloatArray?,
    view: TimelineView,
    waveHeight: Dp,
    selected: Boolean,
    selectionActive: Boolean,
    movable: Boolean,
    offset: Long,
    beatFrames: Double,
    onOpen: () -> Unit,
    onDuplicate: () -> Unit,
    onMute: () -> Unit,
    onSolo: () -> Unit,
    onSeek: (Long) -> Unit,
    onSelect: () -> Unit,
    onDeselect: () -> Unit,
    onBlocked: () -> Unit,
    onMovePreview: (Long) -> Unit,
    onMoveCommit: (Long) -> Unit,
    onPan: (Float) -> Unit
) {
    val tint = if (dim && !selected) St.Gris else color
    val haptics = LocalHapticFeedback.current
    Column(
        Modifier
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(St.Tarjeta)
            .padding(bottom = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(44.dp).background(St.Cabecera)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .combinedClickable(
                        onClickLabel = "Abrir opciones de la pista",
                        onLongClickLabel = "Duplicar pista",
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onDuplicate()
                        },
                        onClick = onOpen
                    )
                    .padding(horizontal = 16.dp)
            ) {
                Icon(painterResource(trackIcon(track)), contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                Text(
                    track.name,
                    color = if (dim && !selected) St.Apagado else St.Texto,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(St.Divisor))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                ToggleIcon(R.drawable.st_mute, "Silenciar", track.mute, St.Ambar, onMute)
                ToggleIcon(R.drawable.st_headphones, "Solo", track.solo, St.Verde, onSolo)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(St.Divisor))
        Spacer(Modifier.height(8.dp))
        TrackWave(
            track = track,
            peaks = peaks,
            view = view,
            height = waveHeight,
            color = tint,
            dim = dim,
            selected = selected,
            selectionActive = selectionActive,
            movable = movable,
            offset = offset,
            beatFrames = beatFrames,
            onSeek = onSeek,
            onSelect = onSelect,
            onDeselect = onDeselect,
            onBlocked = onBlocked,
            onMovePreview = onMovePreview,
            onMoveCommit = onMoveCommit,
            onPan = onPan
        )
    }
}

@Composable
private fun ToggleIcon(icon: Int, description: String, active: Boolean, activeColor: Color, onToggle: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp, 36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) activeColor.copy(alpha = 0.16f) else Color.Transparent)
            .toggleable(value = active, role = Role.Switch, onValueChange = { onToggle() })
    ) {
        Icon(
            painterResource(icon),
            contentDescription = description,
            tint = if (active) activeColor else St.Tenue,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun TrackWave(
    track: TrackModel,
    peaks: FloatArray?,
    view: TimelineView,
    height: Dp,
    color: Color,
    dim: Boolean,
    selected: Boolean,
    selectionActive: Boolean,
    movable: Boolean,
    offset: Long,
    beatFrames: Double,
    onSeek: (Long) -> Unit,
    onSelect: () -> Unit,
    onDeselect: () -> Unit,
    onBlocked: () -> Unit,
    onMovePreview: (Long) -> Unit,
    onMoveCommit: (Long) -> Unit,
    onPan: (Float) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val currentView by rememberUpdatedState(view)
    val currentTrack by rememberUpdatedState(track)
    val currentSelected by rememberUpdatedState(selected)
    val currentActive by rememberUpdatedState(selectionActive)
    val currentMovable by rememberUpdatedState(movable)
    val currentBeat by rememberUpdatedState(beatFrames)
    val currentSeek by rememberUpdatedState(onSeek)
    val currentSelect by rememberUpdatedState(onSelect)
    val currentDeselect by rememberUpdatedState(onDeselect)
    val currentBlocked by rememberUpdatedState(onBlocked)
    val currentPreview by rememberUpdatedState(onMovePreview)
    val currentCommit by rememberUpdatedState(onMoveCommit)
    val currentPan by rememberUpdatedState(onPan)
    Canvas(
        Modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .height(height)
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                val longPress = viewConfiguration.longPressTimeoutMillis
                val snapDistance = 8.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val v = currentView
                    if (size.width <= 0 || v.length <= 0L) return@awaitEachGesture
                    val framesPerPx = v.length / size.width.toDouble()
                    val t = currentTrack
                    val clipFrom = t.startFrame + t.clipStart
                    val clipTo = t.startFrame + t.clipEnd
                    val downFrame = (v.start + down.position.x * framesPerPx).toLong()
                    val inside = downFrame in clipFrom..clipTo
                    val wasSelected = currentSelected
                    var moving = wasSelected && inside && currentMovable
                    var longPressed = false
                    var moved = false
                    var delta = 0L
                    var lastTime = down.uptimeMillis
                    val deadline = down.uptimeMillis + longPress
                    var finished = false
                    while (!finished) {
                        val waiting = !moving && !moved && !longPressed && inside && !wasSelected
                        val event = if (waiting) {
                            withTimeoutOrNull(max(1L, deadline - lastTime)) { awaitPointerEvent() }
                        } else {
                            awaitPointerEvent()
                        }
                        if (event == null) {
                            longPressed = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (currentMovable) {
                                moving = true
                                currentSelect()
                            } else {
                                currentBlocked()
                            }
                            continue
                        }
                        if (event.changes.count { it.pressed } > 1) {
                            if (moving && moved) currentPreview(0L)
                            moving = false
                            moved = false
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        lastTime = change.uptimeMillis
                        if (change.isConsumed && !moved && !moving) break
                        if (!change.pressed) {
                            finished = true
                            continue
                        }
                        val dx = change.position.x - down.position.x
                        val dy = change.position.y - down.position.y
                        if (!moved && abs(dx) > slop) moved = true
                        if (!moved && !moving && abs(dy) > slop) break
                        if (moving) change.consume()
                        if (!moved) continue
                        change.consume()
                        if (moving) {
                            var target = clipFrom + (dx * framesPerPx).toLong()
                            val beat = currentBeat
                            if (beat > 0.0) {
                                val snapped = (Math.round(target / beat) * beat).toLong()
                                if (abs(snapped - target) / framesPerPx <= snapDistance) target = snapped
                            }
                            target = target.coerceAtLeast(0L)
                            delta = target - clipFrom
                            currentPreview(delta)
                        } else {
                            currentPan(change.position.x - change.previousPosition.x)
                        }
                    }
                    when {
                        moving && moved -> {
                            currentPreview(0L)
                            if (delta != 0L) currentCommit(delta)
                        }
                        finished && !moved && !longPressed -> {
                            if (currentActive) {
                                if (!(wasSelected && inside)) currentDeselect()
                            } else {
                                currentSeek(downFrame.coerceAtLeast(0L))
                            }
                        }
                    }
                }
            }
    ) {
        if (view.length <= 0L) return@Canvas
        val pxPerFrame = size.width / view.length.toDouble()
        val start = track.startFrame + offset
        fun xOf(frame: Long): Float = ((frame - view.start) * pxPerFrame).toFloat()
        val radius = CornerRadius(8.dp.toPx())
        val c0 = xOf(start + track.clipStart)
        val c1 = xOf(start + track.clipEnd)
        val left = max(0f, c0)
        val right = min(size.width, c1)
        if (right > left) {
            drawRoundRect(
                color.copy(alpha = if (selected) 0.30f else if (dim) 0.10f else 0.15f),
                topLeft = Offset(left, 0f),
                size = Size(right - left, size.height),
                cornerRadius = radius
            )
        }
        if (peaks != null && peaks.isNotEmpty() && track.lengthFrames > 0L) {
            val wave = if (dim && !selected) color.copy(alpha = 0.55f) else color
            val mid = size.height / 2f
            val maxHalf = mid - 4.dp.toPx()
            val step = 1.5.dp.toPx().coerceAtLeast(1f)
            val framesPerBucket = track.lengthFrames.toDouble() / peaks.size
            val shownFrom = max(0f, max(xOf(start + track.audioStart), xOf(start)))
            val shownTo = min(size.width, xOf(start + track.lengthFrames))
            if (shownTo > shownFrom) {
                val xs = ArrayList<Float>()
                val hs = ArrayList<Float>()
                var x = shownFrom
                while (true) {
                    val f0 = view.start + x / pxPerFrame
                    val f1 = f0 + step / pxPerFrame
                    val b0 = ((f0 - start) / framesPerBucket).toInt().coerceIn(0, peaks.size - 1)
                    val b1 = ((f1 - start) / framesPerBucket).toInt().coerceIn(b0, peaks.size - 1)
                    var p = 0f
                    for (i in b0..b1) p = max(p, peaks[i])
                    xs.add(x)
                    hs.add((p.coerceIn(0f, 1f) * maxHalf).coerceAtLeast(0.75f))
                    if (x >= shownTo) break
                    x = min(shownTo, x + step)
                }
                val path = Path()
                path.moveTo(xs[0], mid - hs[0])
                for (i in 1 until xs.size) path.lineTo(xs[i], mid - hs[i])
                for (i in xs.indices.reversed()) path.lineTo(xs[i], mid + hs[i])
                path.close()
                val inside = max(shownFrom, c0)
                val insideEnd = min(shownTo, c1)
                if (insideEnd > inside) clipRect(left = inside, right = insideEnd) { drawPath(path, wave) }
                if (c0 > shownFrom) clipRect(left = shownFrom, right = min(c0, shownTo)) { drawPath(path, wave.copy(alpha = 0.22f)) }
                if (c1 < shownTo) clipRect(left = max(c1, shownFrom), right = shownTo) { drawPath(path, wave.copy(alpha = 0.22f)) }
            }
        }
        val fadeColor = St.Texto.copy(alpha = 0.35f)
        if (track.fadeInFrames > 0L) {
            drawLine(fadeColor, Offset(c0, size.height), Offset(xOf(start + track.clipStart + track.fadeInFrames), 0f), strokeWidth = 1.5.dp.toPx())
        }
        if (track.fadeOutFrames > 0L) {
            drawLine(fadeColor, Offset(xOf(start + track.clipEnd - track.fadeOutFrames), 0f), Offset(c1, size.height), strokeWidth = 1.5.dp.toPx())
        }
        if (selected && right > left) {
            val stroke = 2.dp.toPx()
            drawRoundRect(
                color,
                topLeft = Offset(left + stroke / 2f, stroke / 2f),
                size = Size(right - left - stroke, size.height - stroke),
                cornerRadius = radius,
                style = Stroke(width = stroke)
            )
        }
    }
}

@Composable
private fun LiveRow(live: LiveTake, view: TimelineView, meters: State<Meters>, waveHeight: Dp) {
    Column(
        Modifier
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(St.Tarjeta)
            .padding(bottom = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().height(44.dp).background(St.Cabecera).padding(horizontal = 16.dp)
        ) {
            Icon(painterResource(R.drawable.st_guitar), contentDescription = null, tint = St.Rojo, modifier = Modifier.size(20.dp))
            Text("Pista ${live.trackId}", color = St.Texto, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(St.Divisor))
        Spacer(Modifier.height(8.dp))
        Canvas(
            Modifier
                .padding(horizontal = 8.dp)
                .fillMaxWidth()
                .height(waveHeight)
        ) {
            if (view.length <= 0L) return@Canvas
            val pxPerFrame = size.width / view.length.toDouble()
            fun xOf(frame: Long): Float = ((frame - view.start) * pxPerFrame).toFloat()
            val now = meters.value.position
            if (now <= live.from) return@Canvas
            val left = max(0f, xOf(live.from))
            val right = min(size.width, xOf(now))
            if (right > left) {
                drawRoundRect(St.Rojo.copy(alpha = 0.14f), topLeft = Offset(left, 0f), size = Size(right - left, size.height), cornerRadius = CornerRadius(8.dp.toPx()))
            }
            val mid = size.height / 2f
            val maxHalf = mid - 3.dp.toPx()
            val step = 2.dp.toPx().coerceAtLeast(2f)
            val bar = step * 0.62f
            var lastX = -step
            for (sample in live.samples) {
                val x = xOf(sample.frame)
                if (x < 0f || x > size.width || x - lastX < step) continue
                lastX = x
                val h = (levelFraction(sample.level) * maxHalf).coerceAtLeast(0.6f)
                drawRect(St.Rojo, topLeft = Offset(x, mid - h), size = Size(bar, h * 2f))
            }
        }
    }
}

@Composable
internal fun EmptyStudio() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 24.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.st_empty_studio),
            contentDescription = null,
            modifier = Modifier.widthIn(max = 250.dp).fillMaxWidth().aspectRatio(640f / 530f)
        )
        Spacer(Modifier.height(24.dp))
        Text("Graba tu primera pista", color = St.Texto, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(
            "Presiona el botón rojo para empezar. También puedes agregar una batería o una canción desde los accesos de arriba.",
            color = St.Tenue,
            fontSize = 14.sp,
            lineHeight = 21.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 320.dp)
        )
    }
}

@Composable
internal fun StudioMessage(text: String, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = St.Elevado,
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, St.BordeBoton),
        modifier = modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClickLabel = "Ocultar", onClick = onClose)
    ) {
        Text(
            text,
            color = St.Texto,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)
        )
    }
}

@Composable
internal fun PermissionBanner(blocked: Boolean, onGrant: () -> Unit, onSettings: () -> Unit) {
    Column(
        modifier = Modifier
            .padding(start = StudioInset, end = StudioInset, top = 10.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(St.Superficie)
            .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 4.dp)
    ) {
        Text("Micrófono sin permiso", color = St.Texto, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(
            if (blocked) "El permiso quedó bloqueado. Actívalo en Ajustes › Permisos › Micrófono y vuelve a la app."
            else "El estudio lo necesita para abrir el audio: sin él no es posible grabar, reproducir ni usar el afinador.",
            color = St.Tenue,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(top = 2.dp, end = 8.dp)
        )
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            if (blocked) {
                TextButton(onClick = onSettings) { Text("Abrir ajustes", color = St.Verde, fontWeight = FontWeight.SemiBold) }
            } else {
                TextButton(onClick = onSettings) { Text("Ajustes", color = St.Tenue) }
                TextButton(onClick = onGrant) { Text("Conceder", color = St.Verde, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Immutable
internal class TransportLayout(
    val showStart: Boolean,
    val showUndo: Boolean,
    val showRedo: Boolean,
    val recordingStart: Boolean,
    val recordingUndo: Boolean
)

internal fun transportLayout(width: Dp): TransportLayout {
    val available = width - 28.dp
    var used = 92.dp + 52.dp + 52.dp + 20.dp
    val step = 40.dp + 8.dp
    val undo = used + step <= available
    if (undo) used += step
    val start = undo && used + step <= available
    if (start) used += step
    val redo = start && used + step <= available
    var recordingUsed = 92.dp + 156.dp + 8.dp
    val recordingUndo = recordingUsed + step <= available
    if (recordingUndo) recordingUsed += step
    val recordingStart = recordingUndo && recordingUsed + step <= available
    return TransportLayout(start, undo, redo, recordingStart, recordingUndo)
}

@Composable
internal fun StudioTransport(
    meters: State<Meters>,
    sampleRate: Int,
    layout: TransportLayout,
    recording: Boolean,
    playEnabled: Boolean,
    recordEnabled: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onStart: () -> Unit,
    onPlay: () -> Unit,
    onRecord: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth().background(St.Superficie).navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(St.Linea))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().height(76.dp).padding(start = 16.dp, end = 12.dp)
        ) {
            Box(Modifier.weight(1f)) { TransportClock(meters, sampleRate, recording) }
            if (recording) {
                if (layout.recordingStart) SmallControl(R.drawable.st_start, "Ir al inicio", false, onStart)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(St.Rojo)
                        .clickable(role = Role.Button, onClick = onRecord)
                        .padding(horizontal = 18.dp)
                ) {
                    Icon(painterResource(R.drawable.st_stop), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Text("Terminar toma", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                if (layout.recordingUndo) SmallControl(R.drawable.st_undo, "Deshacer", false, onUndo)
            } else {
                if (layout.showStart) SmallControl(R.drawable.st_start, "Ir al inicio", playEnabled, onStart)
                PlayControl(meters, playEnabled, onPlay)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(if (recordEnabled) St.Rojo else St.Elevado)
                        .clickable(enabled = recordEnabled, role = Role.Button, onClickLabel = "Grabar", onClick = onRecord)
                ) {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(if (recordEnabled) Color.White else St.Desactivado))
                }
                if (layout.showUndo || layout.showRedo) Spacer(Modifier.width(2.dp))
                if (layout.showUndo) SmallControl(R.drawable.st_undo, "Deshacer", canUndo, onUndo)
                if (layout.showRedo) SmallControl(R.drawable.st_redo, "Rehacer", canRedo, onRedo)
            }
        }
    }
}

@Composable
private fun TransportClock(meters: State<Meters>, sampleRate: Int, recording: Boolean) {
    val (main, fraction) = clockParts(meters.value.position, sampleRate)
    Row(verticalAlignment = Alignment.Bottom) {
        Text(main, color = if (recording) St.Rojo else St.Texto, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(
            fraction,
            color = if (recording) St.Rojo else St.Tenue,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(bottom = 2.dp)
        )
    }
}

@Composable
private fun PlayControl(meters: State<Meters>, enabled: Boolean, onPlay: () -> Unit) {
    val playing = meters.value.transport == NativeEngine.TRANSPORT_PLAYING
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(if (enabled) St.Verde else St.Elevado)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = if (playing) "Detener" else "Reproducir", onClick = onPlay)
    ) {
        Icon(
            painterResource(if (playing) R.drawable.st_stop else R.drawable.st_play),
            contentDescription = if (playing) "Detener" else "Reproducir",
            tint = if (enabled) St.Fondo else St.Desactivado,
            modifier = Modifier.size(26.dp)
        )
    }
}

@Composable
private fun SmallControl(icon: Int, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    ) {
        Icon(painterResource(icon), contentDescription = description, tint = if (enabled) St.Texto else St.Desactivado, modifier = Modifier.size(22.dp))
    }
}
