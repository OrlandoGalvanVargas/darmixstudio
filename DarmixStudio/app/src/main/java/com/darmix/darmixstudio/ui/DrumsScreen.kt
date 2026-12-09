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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
    onDismiss: () -> Unit
) {
    val existing = track?.drums
    val recorded = project.tracks.filter { it.drums == null }
    val key = track?.id ?: -1
    val rate = project.sampleRate
    var styleId by rememberSaveable(key) { mutableStateOf(existing?.style ?: "rock") }
    val style = Drums.find(styleId) ?: Drums.styles.first()
    var category by rememberSaveable(key) { mutableStateOf(style.category) }
    var bpm by rememberSaveable(key) {
        mutableFloatStateOf(existing?.bpm ?: if (recorded.isNotEmpty()) project.bpm else style.bpm)
    }
    var startBar by rememberSaveable(key) { mutableIntStateOf(existing?.startBar ?: 0) }
    var lengthMode by rememberSaveable(key) {
        mutableIntStateOf(if (existing != null) LENGTH_CUSTOM else if (recorded.isNotEmpty()) LENGTH_TRACKS else LENGTH_CUSTOM)
    }
    var customBars by rememberSaveable(key) { mutableIntStateOf(existing?.bars ?: 32) }
    var fillEvery by rememberSaveable(key) { mutableIntStateOf(existing?.fillEvery ?: 4) }
    var crashStart by rememberSaveable(key) { mutableStateOf(existing?.crashStart ?: true) }
    var ending by rememberSaveable(key) { mutableStateOf(existing?.ending ?: true) }
    var sticks by rememberSaveable(key) { mutableStateOf(existing?.sticks ?: false) }
    var kit by rememberSaveable(key) { mutableIntStateOf(existing?.kit ?: -1) }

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
                                    },
                                    label = { Text(s.name) }
                                )
                            }
                        }
                        Text("Inspirado en ${style.reference} · tempo original ${style.bpm.roundToInt()} BPM", style = MaterialTheme.typography.labelMedium)
                        Text(style.description, style = MaterialTheme.typography.bodySmall)
                    }

                    DrumCard {
                        Text("Tempo", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                            listOf(-5f, -1f).forEach { d ->
                                OutlinedButton(onClick = { bpm = (bpm + d).coerceIn(30f, 300f) }, contentPadding = DrumPadding) {
                                    Text(if (d < -1f) "−5" else "−1")
                                }
                            }
                            Text(
                                "${bpm.roundToInt()} BPM",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.align(Alignment.CenterVertically).padding(horizontal = 4.dp)
                            )
                            listOf(1f, 5f).forEach { d ->
                                OutlinedButton(onClick = { bpm = (bpm + d).coerceIn(30f, 300f) }, contentPadding = DrumPadding) {
                                    Text(if (d > 1f) "+5" else "+1")
                                }
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = bpm == style.bpm, onClick = { bpm = style.bpm }, label = { Text("Original · ${style.bpm.roundToInt()}") })
                            FilterChip(selected = bpm == project.bpm, onClick = { bpm = project.bpm }, label = { Text("Proyecto · ${project.bpm.roundToInt()}") })
                        }
                        Text(
                            if (tempoDiffers) "Al guardar, el metrónomo del proyecto pasará a ${bpm.roundToInt()} BPM. Las pistas que ya grabaste no cambian de velocidad, así que la batería solo coincidirá con ellas si las grabaste a este tempo."
                            else "Al guardar, el metrónomo queda en este tempo para que grabes encima de la batería.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    DrumCard {
                        Text("Inicio", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = startBar == 0, onClick = { startBar = 0 }, label = { Text("Desde el principio") })
                            FilterChip(selected = startBar == cursorBar && cursorBar != 0, onClick = { startBar = cursorBar }, label = { Text("En el cursor") })
                            if (loopBar != null) {
                                FilterChip(selected = startBar == loopBar && loopBar != 0, onClick = { startBar = loopBar }, label = { Text("Inicio del bucle") })
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                            OutlinedButton(onClick = { startBar = maxOf(0, startBar - 1) }, contentPadding = DrumPadding) { Text("−1") }
                            Text(
                                "Compás ${startBar + 1} · ${formatTime(startFrame, rate)}",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.align(Alignment.CenterVertically).padding(horizontal = 4.dp)
                            )
                            OutlinedButton(onClick = { startBar += 1 }, contentPadding = DrumPadding) { Text("+1") }
                        }
                        Text(
                            "La batería arranca justo en un compás del metrónomo. «En el cursor» toma el compás más cercano a la posición actual.",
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
                            if (bars > 0) "$bars compases · ${formatTime((bars * barFrames).roundToLong(), rate)}, termina en ${formatTime(startFrame + (bars * barFrames).roundToLong(), rate)}"
                            else "La sección elegida queda antes del inicio; mueve el inicio o elige los compases.",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }

                    DrumCard {
                        Text("Arreglo", style = MaterialTheme.typography.titleMedium)
                        Text("Remates", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(4 to "Cada 4 compases", 8 to "Cada 8 compases", 0 to "Sin remates").forEach { (value, label) ->
                                FilterChip(selected = fillEvery == value, onClick = { fillEvery = value }, label = { Text(label) })
                            }
                        }
                        DrumOption("Platillo al entrar", "Marca el primer compás con platillo y bombo.", crashStart) { crashStart = it }
                        DrumOption("Final con platillo", "Remata el último compás y cierra con un golpe de platillo.", ending) { ending = it }
                        DrumOption(
                            "Cuenta con baquetas",
                            if (startBar > 0) "Cuatro golpes de baquetas en el compás anterior al inicio." else "Disponible cuando la batería empieza después del primer compás.",
                            sticks && startBar > 0,
                            enabled = startBar > 0
                        ) { sticks = it }
                        Text("Batería", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = kit < 0, onClick = { kit = -1 }, label = { Text("La del estilo · ${Drums.kitName(style.kit)}") })
                            Drums.kits.forEach { k ->
                                FilterChip(selected = kit == k.program, onClick = { kit = k.program }, label = { Text(k.name) })
                            }
                        }
                    }

                    Button(
                        onClick = {
                            onSave(
                                DrumPart(
                                    style = style.id,
                                    bpm = bpm,
                                    startBar = startBar,
                                    bars = bars,
                                    fillEvery = fillEvery,
                                    crashStart = crashStart,
                                    ending = ending,
                                    sticks = sticks && startBar > 0,
                                    kit = kit,
                                    seed = existing?.seed ?: 1
                                )
                            )
                        },
                        enabled = bars > 0,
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
