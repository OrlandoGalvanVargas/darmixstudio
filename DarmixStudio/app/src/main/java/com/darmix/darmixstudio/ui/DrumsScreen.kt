package com.darmix.darmixstudio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.darmix.darmixstudio.data.DrumPart
import com.darmix.darmixstudio.data.Drums
import com.darmix.darmixstudio.data.Project
import com.darmix.darmixstudio.data.TrackModel
import kotlinx.coroutines.delay
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val LENGTH_TRACKS = 0
private const val LENGTH_LOOP = 1
private const val LENGTH_CUSTOM = 2

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DrumsDialog(
    project: Project,
    cursor: Long,
    track: TrackModel?,
    onSave: (DrumPart) -> Unit,
    onDismiss: () -> Unit,
    onPreview: (DrumPart) -> Unit,
    onStopPreview: () -> Unit
) {
    val existing = track?.drums
    val recorded = project.tracks.filter { it.drums == null }
    val key = track?.id ?: -1
    val rate = project.sampleRate
    var styleId by rememberSaveable(key) { mutableStateOf(existing?.style ?: "") }
    val chosen = Drums.find(styleId)
    val style = chosen ?: Drums.styles.first()
    var category by rememberSaveable(key) { mutableStateOf(chosen?.category ?: Drums.categories.first()) }
    var bpm by rememberSaveable(key) {
        mutableFloatStateOf(existing?.bpm ?: project.bpm)
    }
    var startBar by rememberSaveable(key) { mutableIntStateOf(existing?.startBar ?: 0) }
    var lengthMode by rememberSaveable(key) {
        mutableIntStateOf(if (existing != null) LENGTH_CUSTOM else if (recorded.isNotEmpty()) LENGTH_TRACKS else LENGTH_CUSTOM)
    }
    var customBars by rememberSaveable(key) { mutableIntStateOf(existing?.bars ?: 32) }
    var fillEvery by rememberSaveable(key) { mutableIntStateOf(existing?.fillEvery ?: 4) }
    var crashStart by rememberSaveable(key) { mutableStateOf(existing?.crashStart ?: true) }
    var ending by rememberSaveable(key) { mutableStateOf(existing?.ending ?: true) }
    var sticks by rememberSaveable(key) { mutableStateOf(existing?.let { it.sticks && it.startBar > 0 } ?: false) }
    var sticksInTake by rememberSaveable(key) { mutableStateOf(existing?.sticksInTake ?: false) }
    var movedForSticks by rememberSaveable(key) { mutableStateOf(false) }
    var kit by rememberSaveable(key) { mutableIntStateOf(existing?.kit ?: -1) }
    val minBar = if (sticks) 1 else 0
    val otherDrums = project.tracks.filter { it.drums != null && it.id != track?.id }

    val barFrames = Drums.barFrames(bpm, rate, style)
    val startFrame = (startBar * barFrames).roundToLong()
    val cursorBar = maxOf(0, floor(cursor / barFrames + 0.5).toInt())
    val loopBar = if (project.hasLoop) maxOf(0, floor(project.loopStart / barFrames + 0.5).toInt()) else null
    val tracksEnd = recorded.maxOfOrNull { it.visibleEnd } ?: 0L
    val bars = when (lengthMode) {
        LENGTH_TRACKS -> Drums.barsToCover(startFrame, tracksEnd, bpm, rate, style)
        LENGTH_LOOP -> if (project.hasLoop) Drums.barsToCover(startFrame, project.loopEnd, bpm, rate, style) else 0
        else -> customBars
    }.coerceIn(0, 999)
    val tempoDiffers = recorded.isNotEmpty() && kotlin.math.abs(bpm - project.bpm) > 0.01f
    val othersRetimed = otherDrums.any { kotlin.math.abs(it.drums!!.bpm - bpm) > 0.01f }
    val leadPreview = if (sticks) barFrames.roundToLong() else 0L
    val rangeEnd = startFrame + (bars * barFrames).roundToLong()
    val overlapping = otherDrums.filter { other ->
        val part = other.drums!!
        val otherStyle = Drums.find(part.style) ?: return@filter false
        val otherBar = Drums.barFrames(bpm, rate, otherStyle)
        val otherStart = (part.startBar * otherBar).roundToLong() - (if (part.sticks && part.startBar > 0) otherBar.roundToLong() else 0L)
        val otherEnd = (part.startBar * otherBar + part.bars * otherBar).roundToLong()
        startFrame - leadPreview < otherEnd && otherStart < rangeEnd
    }
    var previewRequest by remember { mutableIntStateOf(0) }
    val listen: () -> Unit = { previewRequest += 1 }
    val stopPreview by rememberUpdatedState(onStopPreview)
    DisposableEffect(Unit) { onDispose { stopPreview() } }
    LaunchedEffect(previewRequest) {
        if (previewRequest == 0 || chosen == null) return@LaunchedEffect
        delay(220)
        onPreview(
            DrumPart(
                style = chosen.id,
                bpm = bpm,
                startBar = startBar,
                bars = 2,
                fillEvery = fillEvery,
                crashStart = crashStart,
                ending = ending,
                sticks = sticks && startBar > 0,
                kit = kit,
                seed = existing?.seed ?: 1
            )
        )
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(if (track == null) "Nueva batería" else "Editar batería", style = MaterialTheme.typography.titleLarge)
                        Text("Ritmos programados que siguen el metrónomo del proyecto", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = onDismiss) { Text("Cancelar") }
                }
                HorizontalDivider()
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    DrumCard {
                        Text("Estilo", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Drums.categories.forEach { c ->
                                FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) })
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Drums.styles.filter { it.category == category }.forEach { s ->
                                FilterChip(
                                    selected = styleId == s.id,
                                    onClick = {
                                        styleId = s.id
                                        if (recorded.isEmpty()) bpm = s.bpm
                                        listen()
                                    },
                                    label = { Text(s.name) }
                                )
                            }
                        }
                        if (chosen != null) {
                            Text("Inspirado en ${chosen.reference} · tempo original ${chosen.bpm.roundToInt()} BPM", style = MaterialTheme.typography.labelMedium)
                            Text(chosen.description, style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = listen, contentPadding = DrumPadding) { Text("Escuchar de nuevo") }
                        } else {
                            Text("Elige un estilo para escuchar cómo suena; se reproducen unos segundos.", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    DrumCard {
                        Text("Tempo", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                            listOf(-5f, -1f).forEach { d ->
                                OutlinedButton(onClick = { bpm = (bpm + d).coerceIn(30f, 300f); listen() }, contentPadding = DrumPadding) {
                                    Text(if (d < -1f) "−5" else "−1")
                                }
                            }
                            Text(
                                "${bpm.roundToInt()} BPM",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.align(Alignment.CenterVertically).padding(horizontal = 4.dp)
                            )
                            listOf(1f, 5f).forEach { d ->
                                OutlinedButton(onClick = { bpm = (bpm + d).coerceIn(30f, 300f); listen() }, contentPadding = DrumPadding) {
                                    Text(if (d > 1f) "+5" else "+1")
                                }
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (chosen != null) {
                                FilterChip(selected = bpm == chosen.bpm, onClick = { bpm = chosen.bpm; listen() }, label = { Text("Original · ${chosen.bpm.roundToInt()}") })
                            }
                            FilterChip(selected = bpm == project.bpm, onClick = { bpm = project.bpm; listen() }, label = { Text("Proyecto · ${project.bpm.roundToInt()}") })
                        }
                        Text(
                            if (tempoDiffers) "Al guardar, el metrónomo del proyecto pasará a ${bpm.roundToInt()} BPM. Las pistas que ya grabaste o importaste no cambian de velocidad, así que la batería solo coincidirá con ellas si están a este tempo."
                            else "Al guardar, el metrónomo queda en este tempo para que grabes encima de la batería.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (othersRetimed) {
                            Text(
                                "Las demás baterías del proyecto también pasarán a ${bpm.roundToInt()} BPM para seguir alineadas con el metrónomo; conservan su estilo y sus compases.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (project.beatsPerBar != 4 && project.tracks.isNotEmpty()) {
                            Text(
                                "Los ritmos son de cuatro tiempos: el compás del proyecto pasará de ${project.beatsPerBar}/4 a 4/4.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    DrumCard {
                        Text("Inicio", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = startBar == minBar, onClick = { startBar = minBar }, label = { Text("Desde el principio") })
                            FilterChip(
                                selected = startBar == cursorBar && cursorBar > minBar,
                                onClick = { startBar = maxOf(minBar, cursorBar) },
                                label = { Text("En el cursor") }
                            )
                            if (loopBar != null) {
                                FilterChip(
                                    selected = startBar == loopBar && loopBar > minBar,
                                    onClick = { startBar = maxOf(minBar, loopBar) },
                                    label = { Text("Inicio del bucle") }
                                )
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                            OutlinedButton(onClick = { startBar = maxOf(minBar, startBar - 1) }, contentPadding = DrumPadding) { Text("−1") }
                            Text(
                                "Compás ${startBar + 1} · ${formatTime(startFrame, rate)}",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.align(Alignment.CenterVertically).padding(horizontal = 4.dp)
                            )
                            OutlinedButton(onClick = { startBar += 1 }, contentPadding = DrumPadding) { Text("+1") }
                        }
                        Text(
                            if (sticks) "La batería arranca justo en un compás del metrónomo y las baquetas suenan en el compás anterior, el ${startBar}. Por eso, con baquetas, lo más pronto que puede entrar es el compás 2."
                            else "La batería arranca justo en un compás del metrónomo. La opción En el cursor toma el compás más cercano a la posición actual.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    DrumCard {
                        Text("Duración", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (recorded.isNotEmpty()) {
                                FilterChip(selected = lengthMode == LENGTH_TRACKS, onClick = { lengthMode = LENGTH_TRACKS }, label = { Text("Hasta el final de las pistas") })
                            }
                            if (project.hasLoop) {
                                FilterChip(selected = lengthMode == LENGTH_LOOP, onClick = { lengthMode = LENGTH_LOOP }, label = { Text("Hasta el fin del bucle") })
                            }
                            FilterChip(
                                selected = lengthMode == LENGTH_CUSTOM,
                                onClick = {
                                    if (lengthMode != LENGTH_CUSTOM && bars > 0) customBars = bars
                                    lengthMode = LENGTH_CUSTOM
                                },
                                label = { Text("Elegir compases") }
                            )
                        }
                        if (lengthMode == LENGTH_CUSTOM) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                                OutlinedButton(onClick = { customBars = maxOf(1, customBars - 4) }, contentPadding = DrumPadding) { Text("−4") }
                                OutlinedButton(onClick = { customBars = maxOf(1, customBars - 1) }, contentPadding = DrumPadding) { Text("−1") }
                                OutlinedButton(onClick = { customBars = minOf(999, customBars + 1) }, contentPadding = DrumPadding) { Text("+1") }
                                OutlinedButton(onClick = { customBars = minOf(999, customBars + 4) }, contentPadding = DrumPadding) { Text("+4") }
                            }
                        }
                        Text(
                            if (bars > 0) "$bars compases · ${formatTime((bars * barFrames).roundToLong(), rate)}, termina en ${formatTime(rangeEnd, rate)}"
                            else "La sección elegida queda antes del inicio; mueve el inicio o elige los compases.",
                            style = MaterialTheme.typography.labelMedium
                        )
                        if (overlapping.isNotEmpty() && bars > 0) {
                            Text(
                                "Coincide en el tiempo con ${overlapping.joinToString(", ") { it.name }}. Si no quieres que suenen las dos a la vez, cambia el inicio o la duración.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }

                    DrumCard {
                        Text("Arreglo", style = MaterialTheme.typography.titleMedium)
                        Text("Remates", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(4 to "Cada 4 compases", 8 to "Cada 8 compases", 0 to "Sin remates").forEach { (value, label) ->
                                FilterChip(selected = fillEvery == value, onClick = { fillEvery = value; listen() }, label = { Text(label) })
                            }
                        }
                        DrumOption("Platillo al entrar", "Marca el primer compás con platillo y bombo.", crashStart) { crashStart = it; listen() }
                        DrumOption("Final con platillo", "Remata el último compás y cierra con un golpe de platillo.", ending) { ending = it }
                        DrumOption(
                            "Cuenta con baquetas",
                            "Cuatro golpes de baquetas en el compás anterior a la entrada de la batería. Ocupan el lugar de la cuenta del metrónomo.",
                            sticks
                        ) { on ->
                            sticks = on
                            if (on && startBar == 0) {
                                startBar = 1
                                movedForSticks = true
                            } else if (!on && movedForSticks && startBar == 1) {
                                startBar = 0
                                movedForSticks = false
                            }
                            listen()
                        }
                        if (sticks) {
                            Text("Al grabar desde las baquetas", style = MaterialTheme.typography.labelMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = !sticksInTake, onClick = { sticksInTake = false }, label = { Text("Grabar cuando entra la batería") })
                                FilterChip(selected = sticksInTake, onClick = { sticksInTake = true }, label = { Text("Grabar también las baquetas") })
                            }
                            Text(
                                if (sticksInTake) "La grabación arranca con el primer golpe de baquetas, sin cuenta del metrónomo. Útil si entras tocando junto con la cuenta."
                                else "Escuchas las baquetas como cuenta y la grabación empieza justo en el primer tiempo de la batería; la cuenta no queda en tu toma.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (project.countInBars > 0) {
                                Text(
                                    "Al guardar se apaga la cuenta previa del metrónomo para que no cuenten los dos.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }
                        Text("Batería", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = kit < 0,
                                onClick = { kit = -1; listen() },
                                label = { Text(if (chosen != null) "La del estilo · ${Drums.kitName(chosen.kit)}" else "La del estilo") }
                            )
                            Drums.kits.forEach { k ->
                                FilterChip(selected = kit == k.program, onClick = { kit = k.program; listen() }, label = { Text(k.name) })
                            }
                        }
                    }

                    Button(
                        onClick = {
                            val selected = chosen ?: return@Button
                            onStopPreview()
                            onSave(
                                DrumPart(
                                    style = selected.id,
                                    bpm = bpm,
                                    startBar = startBar,
                                    bars = bars,
                                    fillEvery = fillEvery,
                                    crashStart = crashStart,
                                    ending = ending,
                                    sticks = sticks && startBar > 0,
                                    sticksInTake = sticksInTake,
                                    kit = kit,
                                    seed = existing?.seed ?: 1
                                )
                            )
                        },
                        enabled = bars > 0 && chosen != null,
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    ) { Text(if (track == null) "Crear batería" else "Actualizar batería") }
                    Text(
                        "La batería se agrega como una pista más: tiene volumen, paneo, reverberación, silencio, solo, recorte y fundidos, y se exporta con la mezcla o por separado.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    )
                }
            }
        }
    }
}

private val DrumPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)

@Composable
private fun DrumCard(content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun DrumOption(title: String, detail: String, checked: Boolean, enabled: Boolean = true, onChecked: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChecked, enabled = enabled)
    }
}
