package com.darmix.darmixstudio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darmix.darmixstudio.R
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
fun DrumsPage(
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

    val save: () -> Unit = save@{
        val selected = chosen ?: return@save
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
    }
    val changeTempo: (Float) -> Unit = { value ->
        bpm = value.coerceIn(30f, 300f)
        listen()
    }

    StudioPage(
        title = if (track == null) "Nueva batería" else "Editar batería",
        subtitle = "Ritmos programados que siguen el metrónomo del proyecto",
        onClose = onDismiss,
        footer = {
            SheetButton(
                if (track == null) "Crear batería" else "Actualizar batería",
                Modifier.fillMaxWidth().heightIn(min = 50.dp),
                enabled = bars > 0 && chosen != null,
                accent = true,
                onClick = save
            )
        }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            val section = Modifier.widthIn(max = 760.dp)
            Column(section) {
                SheetCard("Estilo") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Drums.categories.forEach { c ->
                            OptionButton(text = c, selected = category == c, enabled = true, modifier = Modifier.weight(1f)) { category = c }
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                    ) {
                        Drums.styles.filter { it.category == category }.forEach { s ->
                            OptionButton(text = s.name, selected = styleId == s.id, enabled = true, padding = 14.dp) {
                                styleId = s.id
                                if (recorded.isEmpty()) bpm = s.bpm
                                listen()
                            }
                        }
                    }
                    if (chosen != null) {
                        Text(
                            buildAnnotatedString {
                                append("Inspirado en ")
                                withStyle(SpanStyle(color = St.Texto, fontWeight = FontWeight.SemiBold)) { append(chosen.reference) }
                                append(" · tempo original ${chosen.bpm.roundToInt()} BPM")
                            },
                            color = St.Tenue,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        SheetNote(chosen.description)
                        SheetButton("Escuchar de nuevo", icon = R.drawable.st_speaker, onClick = listen)
                    } else {
                        SheetNote("Elige un estilo para escuchar cómo suena; se reproducen unos segundos.")
                    }
                }
            }

            Column(section) {
                SheetCard("Tempo") {
                    Text(
                        "${bpm.roundToInt()} BPM",
                        color = St.Texto,
                        fontSize = 34.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(-5f to "−5", -1f to "−1", 1f to "+1", 5f to "+5").forEach { (amount, label) ->
                            SheetButton(label, Modifier.weight(1f).heightIn(min = 44.dp), padding = 2.dp) { changeTempo(bpm + amount) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (chosen != null) {
                            OptionButton(
                                text = "Original · ${chosen.bpm.roundToInt()}",
                                selected = bpm == chosen.bpm,
                                enabled = true,
                                modifier = Modifier.weight(1f)
                            ) { changeTempo(chosen.bpm) }
                        }
                        OptionButton(
                            text = "Proyecto · ${project.bpm.roundToInt()}",
                            selected = bpm == project.bpm,
                            enabled = true,
                            modifier = Modifier.weight(1f)
                        ) { changeTempo(project.bpm) }
                    }
                    if (tempoDiffers) {
                        StudioNotice(
                            "Al guardar, el metrónomo del proyecto pasará a ${bpm.roundToInt()} BPM. Las pistas que ya grabaste o importaste no cambian de velocidad, así que la batería solo coincidirá con ellas si están a este tempo.",
                            St.Ambar
                        )
                    } else {
                        SheetNote("Al guardar, el metrónomo queda en este tempo para que grabes encima de la batería.")
                    }
                    if (othersRetimed) {
                        StudioNotice(
                            "Las demás baterías del proyecto también pasarán a ${bpm.roundToInt()} BPM para seguir alineadas con el metrónomo; conservan su estilo y sus compases.",
                            St.Ambar
                        )
                    }
                    if (project.beatsPerBar != 4 && project.tracks.isNotEmpty()) {
                        StudioNotice("Los ritmos son de cuatro tiempos: el compás del proyecto pasará de ${project.beatsPerBar}/4 a 4/4.", St.Ambar)
                    }
                }
            }

            Column(section) {
                SheetCard("Inicio") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OptionButton("Desde el principio", startBar == minBar, true, Modifier.weight(1f)) { startBar = minBar }
                        OptionButton("En el cursor", startBar == cursorBar && cursorBar > minBar, true, Modifier.weight(1f)) {
                            startBar = maxOf(minBar, cursorBar)
                        }
                        if (loopBar != null) {
                            OptionButton("Inicio del bucle", startBar == loopBar && loopBar > minBar, true, Modifier.weight(1f)) {
                                startBar = maxOf(minBar, loopBar)
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                    ) {
                        Text(
                            "Compás ${startBar + 1} · ${formatTime(startFrame, rate)}",
                            color = St.Texto,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        SheetButton("−1", Modifier.width(56.dp).heightIn(min = 44.dp), enabled = startBar > minBar, padding = 2.dp) {
                            startBar = maxOf(minBar, startBar - 1)
                        }
                        SheetButton("+1", Modifier.width(56.dp).heightIn(min = 44.dp), padding = 2.dp) { startBar += 1 }
                    }
                    SheetNote(
                        if (sticks) "La batería arranca justo en un compás del metrónomo y las baquetas suenan en el compás anterior, el $startBar. Por eso, con baquetas, lo más pronto que puede entrar es el compás 2."
                        else "La batería arranca justo en un compás del metrónomo. La opción En el cursor toma el compás más cercano a la posición actual."
                    )
                }
            }

            Column(section) {
                SheetCard("Duración") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (recorded.isNotEmpty()) {
                            OptionButton("Hasta el final de las pistas", lengthMode == LENGTH_TRACKS, true, Modifier.weight(1f)) {
                                lengthMode = LENGTH_TRACKS
                            }
                        }
                        if (project.hasLoop) {
                            OptionButton("Hasta el fin del bucle", lengthMode == LENGTH_LOOP, true, Modifier.weight(1f)) {
                                lengthMode = LENGTH_LOOP
                            }
                        }
                        OptionButton("Elegir compases", lengthMode == LENGTH_CUSTOM, true, Modifier.weight(1f)) {
                            if (lengthMode != LENGTH_CUSTOM && bars > 0) customBars = bars
                            lengthMode = LENGTH_CUSTOM
                        }
                    }
                    if (lengthMode == LENGTH_CUSTOM) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                        ) {
                            SheetButton("−4", Modifier.weight(1f).heightIn(min = 44.dp), enabled = customBars > 1, padding = 2.dp) {
                                customBars = maxOf(1, customBars - 4)
                            }
                            SheetButton("−1", Modifier.weight(1f).heightIn(min = 44.dp), enabled = customBars > 1, padding = 2.dp) {
                                customBars = maxOf(1, customBars - 1)
                            }
                            Text(
                                "$customBars",
                                color = St.Texto,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f)
                            )
                            SheetButton("+1", Modifier.weight(1f).heightIn(min = 44.dp), enabled = customBars < 999, padding = 2.dp) {
                                customBars = minOf(999, customBars + 1)
                            }
                            SheetButton("+4", Modifier.weight(1f).heightIn(min = 44.dp), enabled = customBars < 999, padding = 2.dp) {
                                customBars = minOf(999, customBars + 4)
                            }
                        }
                    }
                    if (bars > 0) {
                        Text(
                            "$bars compases · ${formatTime((bars * barFrames).roundToLong(), rate)}, termina en ${formatTime(rangeEnd, rate)}",
                            color = St.Verde,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    } else {
                        StudioNotice("La sección elegida queda antes del inicio; mueve el inicio o elige los compases.", St.Ambar)
                    }
                    if (overlapping.isNotEmpty() && bars > 0) {
                        StudioNotice(
                            "Coincide en el tiempo con ${overlapping.joinToString(", ") { it.name }}. Si no quieres que suenen las dos a la vez, cambia el inicio o la duración.",
                            St.Ambar
                        )
                    }
                }
            }

            Column(section) {
                SheetCard("Arreglo") {
                    SheetGroup("Remates")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(4 to "Cada 4 compases", 8 to "Cada 8 compases", 0 to "Sin remates").forEach { (value, label) ->
                            OptionButton(label, fillEvery == value, true, Modifier.weight(1f)) {
                                fillEvery = value
                                listen()
                            }
                        }
                    }
                    SheetDivider()
                    SheetSwitchRow("Platillo al entrar", crashStart, { on ->
                        crashStart = on
                        listen()
                    }, note = "Marca el primer compás con platillo y bombo.")
                    SheetSwitchRow("Final con platillo", ending, { on -> ending = on }, note = "Remata el último compás y cierra con un golpe de platillo.")
                    SheetSwitchRow("Cuenta con baquetas", sticks, { on ->
                        sticks = on
                        if (on && startBar == 0) {
                            startBar = 1
                            movedForSticks = true
                        } else if (!on && movedForSticks && startBar == 1) {
                            startBar = 0
                            movedForSticks = false
                        }
                        listen()
                    }, note = "Cuatro golpes de baquetas en el compás anterior a la entrada de la batería. Ocupan el lugar de la cuenta del metrónomo.")
                    if (sticks) {
                        SheetGroup("Al grabar desde las baquetas")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OptionButton("Grabar cuando entra la batería", !sticksInTake, true, Modifier.weight(1f)) { sticksInTake = false }
                            OptionButton("Grabar también las baquetas", sticksInTake, true, Modifier.weight(1f)) { sticksInTake = true }
                        }
                        SheetNote(
                            if (sticksInTake) "La grabación arranca con el primer golpe de baquetas, sin cuenta del metrónomo. Útil si entras tocando junto con la cuenta."
                            else "Escuchas las baquetas como cuenta y la grabación empieza justo en el primer tiempo de la batería; la cuenta no queda en tu toma."
                        )
                        if (project.countInBars > 0) {
                            StudioNotice("Al guardar se apaga la cuenta previa del metrónomo para que no cuenten los dos.", St.Ambar)
                        }
                    }
                    SheetDivider()
                    SheetGroup("Batería")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OptionButton(
                            text = if (chosen != null) "La del estilo · ${Drums.kitName(chosen.kit)}" else "La del estilo",
                            selected = kit < 0,
                            enabled = true,
                            padding = 14.dp
                        ) {
                            kit = -1
                            listen()
                        }
                        Drums.kits.forEach { k ->
                            OptionButton(text = k.name, selected = kit == k.program, enabled = true, padding = 14.dp) {
                                kit = k.program
                                listen()
                            }
                        }
                    }
                }
            }

            Text(
                "La batería se agrega como una pista más: tiene volumen, paneo, reverberación, silencio, solo, recorte y fundidos, y se exporta con la mezcla o por separado.",
                color = St.Tenue,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                textAlign = TextAlign.Center,
                modifier = section.fillMaxWidth().padding(horizontal = 8.dp)
            )
        }
    }
}
