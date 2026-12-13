package com.darmix.darmixstudio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.darmix.darmixstudio.R
import com.darmix.darmixstudio.audio.GuitarTuning
import com.darmix.darmixstudio.audio.TunerMode
import com.darmix.darmixstudio.audio.TunerState
import com.darmix.darmixstudio.audio.Tuning
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun TunerScreen(viewModel: StudioViewModel, onBack: () -> Unit) {
    val tuner by viewModel.tuner.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(Unit) {
        viewModel.setTunerActive(true)
        onDispose { viewModel.setTunerActive(false) }
    }
    BackHandler(enabled = !picking && !editing, onBack = onBack)
    BackHandler(enabled = picking) { picking = false }
    BackHandler(enabled = editing) { editing = false }
    LightSystemBarIcons()

    Box(Modifier.fillMaxSize()) {
        StudioPage(title = "Afinador", onClose = null, onBack = onBack) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                ReadingPanel(tuner, Modifier.widthIn(max = 760.dp))
                StringsPanel(
                    tuner = tuner,
                    onMode = viewModel::setTunerMode,
                    onString = viewModel::selectTunerString,
                    modifier = Modifier.widthIn(max = 760.dp)
                )
                TuningPanel(
                    tuning = tuner.tuning,
                    onChange = { picking = true },
                    onEdit = { editing = true },
                    modifier = Modifier.widthIn(max = 760.dp)
                )
                ReferencePanel(
                    tuner = tuner,
                    onTone = viewModel::toggleReferenceTone,
                    onReference = viewModel::adjustTunerReference,
                    modifier = Modifier.widthIn(max = 760.dp)
                )
            }
        }
        if (picking) {
            TuningPickerPage(
                current = tuner.tuning,
                onDismiss = { picking = false },
                onPick = {
                    picking = false
                    viewModel.selectTuning(it.id)
                },
                onCustom = {
                    picking = false
                    editing = true
                }
            )
        }
        if (editing) {
            CustomTuningPage(
                initial = tuner.tuning.strings,
                onDismiss = { editing = false },
                onSave = {
                    editing = false
                    viewModel.selectTuning(Tuning.CUSTOM_ID, it)
                }
            )
        }
    }
}

private fun readingColor(tuner: TunerState): Color = when {
    !tuner.ready -> St.Tenue
    tuner.inTune -> St.Verde
    abs(tuner.cents) <= 20f -> St.Ambar
    else -> St.RojoTexto
}

@Composable
private fun ReadingPanel(tuner: TunerState, modifier: Modifier = Modifier) {
    val accent by animateColorAsState(readingColor(tuner), animationSpec = tween(160), label = "lectura")
    val noteColor by animateColorAsState(
        when {
            !tuner.listening -> St.Apagado
            tuner.inTune -> St.Verde
            else -> St.Texto
        },
        animationSpec = tween(160),
        label = "nota"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(St.Tarjeta)
            .padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 18.dp)
    ) {
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.heightIn(min = 112.dp)) {
            Text(
                if (tuner.listening) tuner.letter else "—",
                color = noteColor,
                fontSize = 104.sp,
                lineHeight = 108.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (tuner.listening) {
                Column(Modifier.padding(start = 6.dp, bottom = 16.dp)) {
                    Text("${tuner.octave}", color = St.Tenue, fontSize = 26.sp, fontWeight = FontWeight.Medium)
                    Text(tuner.note, color = St.Tenue, fontSize = 18.sp)
                }
            }
        }
        Text(
            when {
                tuner.ready -> "%+.1f cents".format(tuner.cents)
                tuner.listening -> "Escuchando…"
                else -> "Toca una cuerda"
            },
            color = if (tuner.ready) accent else St.Tenue,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            if (tuner.ready) "%.2f Hz".format(tuner.frequency) else "— Hz",
            color = St.Tenue,
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 2.dp)
        )
        TunerGauge(
            cents = tuner.cents,
            ready = tuner.ready,
            color = accent,
            modifier = Modifier.padding(top = 18.dp).fillMaxWidth()
        )
        val target = tuner.activeString
        Box(Modifier.heightIn(min = 22.dp).padding(top = 10.dp), contentAlignment = Alignment.Center) {
            if (tuner.ready && tuner.hasTarget && target != null) {
                Text(
                    "Objetivo: ${Tuning.stringName(target)} cuerda · ${Tuning.label(tuner.tuning.strings[target])} · ${"%.2f".format(tuner.targetFrequency)} Hz",
                    color = St.Tenue,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 8.dp).heightIn(min = 24.dp)
        ) {
            if (tuner.inTune) {
                Icon(painterResource(R.drawable.st_check), contentDescription = null, tint = St.Verde, modifier = Modifier.size(20.dp))
            }
            Text(
                hint(tuner),
                color = if (tuner.ready) accent else St.Tenue,
                fontSize = 15.sp,
                fontWeight = if (tuner.ready) FontWeight.SemiBold else FontWeight.Normal,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun TunerGauge(cents: Float, ready: Boolean, color: Color, modifier: Modifier = Modifier) {
    val position by animateFloatAsState(
        targetValue = if (ready) cents.coerceIn(-GAUGE_RANGE, GAUGE_RANGE) else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "aguja"
    )
    val needleAlpha by animateFloatAsState(if (ready) 1f else 0.25f, animationSpec = tween(160), label = "visible")
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(70.dp)) {
            val inset = 10.dp.toPx()
            val usable = size.width - inset * 2f
            val center = size.width / 2f
            fun x(value: Float) = center + value / GAUGE_RANGE * usable / 2f
            val zone = x(Tuning.IN_TUNE_CENTS) - x(-Tuning.IN_TUNE_CENTS)
            drawRoundRect(
                color = St.Verde.copy(alpha = 0.16f),
                topLeft = Offset(x(-Tuning.IN_TUNE_CENTS), 6.dp.toPx()),
                size = Size(zone, size.height - 12.dp.toPx()),
                cornerRadius = CornerRadius(4.dp.toPx())
            )
            val baseline = size.height / 2f
            var mark = -GAUGE_RANGE.toInt()
            while (mark <= GAUGE_RANGE.toInt()) {
                val major = mark % 10 == 0
                val length = when {
                    mark == 0 -> size.height - 12.dp.toPx()
                    major -> 22.dp.toPx()
                    else -> 12.dp.toPx()
                }
                drawLine(
                    color = when {
                        mark == 0 -> St.Tenue
                        major -> St.Apagado
                        else -> St.BordeBoton
                    },
                    start = Offset(x(mark.toFloat()), baseline - length / 2f),
                    end = Offset(x(mark.toFloat()), baseline + length / 2f),
                    strokeWidth = if (mark == 0) 2.dp.toPx() else 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                mark += 5
            }
            val needleX = x(position)
            drawLine(
                color = color.copy(alpha = needleAlpha),
                start = Offset(needleX, 2.dp.toPx()),
                end = Offset(needleX, size.height - 2.dp.toPx()),
                strokeWidth = 5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
            Text("♭  baja", color = St.Tenue, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
            Text("alta  ♯", color = St.Tenue, fontSize = 12.5.sp)
        }
    }
}

private const val GAUGE_RANGE = 50f

private fun hint(tuner: TunerState): String {
    if (!tuner.listening) return "Toca una sola cuerda al aire y deja que suene"
    if (tuner.settling) return "Deja sonar la cuerda un momento"
    if (tuner.inTune) return "Afinada"
    val cents = tuner.cents
    if (abs(cents) > 50f) {
        val semitones = (abs(cents) / 100f).roundToInt().coerceAtLeast(1)
        val amount = if (semitones == 1) "1 semitono" else "$semitones semitonos"
        return if (cents < 0f) "Muy baja: sube unos $amount (aprieta la clavija)" else "Muy alta: baja unos $amount (afloja la clavija)"
    }
    return if (cents < 0f) "Un poco baja: aprieta la clavija despacio" else "Un poco alta: afloja la clavija despacio"
}

@Composable
private fun StringsPanel(tuner: TunerState, onMode: (TunerMode) -> Unit, onString: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        SheetCard("Modo") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().selectableGroup()) {
                listOf(
                    TunerMode.Auto to "Detectar cuerda",
                    TunerMode.Fixed to "Cuerda fija",
                    TunerMode.Chromatic to "Cromático"
                ).forEach { (mode, label) ->
                    OptionButton(
                        text = label,
                        selected = tuner.mode == mode,
                        enabled = true,
                        modifier = Modifier.weight(1f),
                        onClick = { onMode(mode) }
                    )
                }
            }
            SheetNote(
                when (tuner.mode) {
                    TunerMode.Auto -> "Reconoce sola qué cuerda tocas según la afinación elegida."
                    TunerMode.Fixed -> "Compara siempre con la cuerda marcada, aunque esté muy lejos de su nota."
                    TunerMode.Chromatic -> "Muestra la nota más cercana, sin importar la afinación."
                }
            )
            if (tuner.mode != TunerMode.Chromatic) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    tuner.tuning.strings.forEachIndexed { index, midi ->
                        val active = if (tuner.mode == TunerMode.Fixed) tuner.selectedString == index else tuner.activeString == index
                        StringTile(
                            name = Tuning.stringName(index),
                            note = Tuning.label(midi),
                            active = active,
                            done = index in tuner.tunedStrings,
                            modifier = Modifier.weight(1f),
                            onClick = { onString(index) }
                        )
                    }
                }
                val pending = 6 - tuner.tunedStrings.size
                Text(
                    when (pending) {
                        0 -> "Las seis cuerdas quedaron afinadas"
                        1 -> "Falta 1 cuerda por confirmar"
                        else -> "Faltan $pending cuerdas por confirmar"
                    },
                    color = if (pending == 0) St.Verde else St.Tenue,
                    fontSize = 13.sp,
                    fontWeight = if (pending == 0) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun StringTile(name: String, note: String, active: Boolean, done: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val background by animateColorAsState(if (active) St.Verde.copy(alpha = 0.18f) else St.Boton, animationSpec = tween(140), label = "fondo")
    val border by animateColorAsState(
        when {
            active -> St.Verde
            done -> St.Verde.copy(alpha = 0.55f)
            else -> St.BordeBoton
        },
        animationSpec = tween(140),
        label = "borde"
    )
    Box(
        modifier = modifier
            .heightIn(min = 66.dp)
            .clip(shape)
            .background(background)
            .border(if (active) 1.5.dp else 1.dp, border, shape)
            .clickable(role = Role.Button, onClickLabel = "Elegir $name cuerda", onClick = onClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)
        ) {
            Text(name, color = St.Tenue, fontSize = 12.sp, maxLines = 1)
            Text(
                note,
                color = if (done) St.Verde else St.Texto,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
        }
        if (done) {
            Icon(
                painterResource(R.drawable.st_check),
                contentDescription = "Afinada",
                tint = St.Verde,
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(13.dp)
            )
        }
    }
}

@Composable
private fun TuningPanel(tuning: GuitarTuning, onChange: () -> Unit, onEdit: () -> Unit, modifier: Modifier = Modifier) {
    val narrow = LocalConfiguration.current.screenWidthDp < 360
    Column(modifier) {
        SheetCard("Afinación") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    tuning.name,
                    color = St.Texto,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(12.dp))
                Text(tuning.letters, color = St.Tenue, fontSize = 15.sp, letterSpacing = 1.sp, maxLines = 1)
            }
            SheetNote("De la 6ª a la 1ª cuerda, como aparece a la izquierda de las tablaturas.")
            if (narrow) {
                SheetButton("Cambiar afinación", Modifier.fillMaxWidth(), onClick = onChange)
                SheetButton("Personalizar", Modifier.fillMaxWidth(), onClick = onEdit)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SheetButton("Cambiar afinación", Modifier.weight(1f), onClick = onChange)
                    SheetButton("Personalizar", Modifier.weight(1f), onClick = onEdit)
                }
            }
        }
    }
}

@Composable
private fun ReferencePanel(tuner: TunerState, onTone: () -> Unit, onReference: (Float) -> Unit, modifier: Modifier = Modifier) {
    val selected = tuner.selectedString.coerceIn(0, 5)
    val midi = tuner.tuning.strings[selected]
    Column(modifier) {
        SheetCard("Tono de referencia") {
            SheetNote("Reproduce la nota de la ${Tuning.stringName(selected)} cuerda (${Tuning.label(midi)}) para afinar de oído. Elige otra cuerda tocándola arriba.")
            SheetButton(
                if (tuner.tonePlaying) "Detener tono" else "Escuchar ${Tuning.label(midi)}",
                Modifier.fillMaxWidth().heightIn(min = 46.dp),
                accent = tuner.tonePlaying,
                icon = if (tuner.tonePlaying) R.drawable.st_stop else R.drawable.st_speaker,
                onClick = onTone
            )
            SheetDivider()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Referencia La4 = ${"%.0f".format(tuner.reference)} Hz",
                    color = St.Texto,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f)
                )
                SheetButton("−1", Modifier.width(56.dp), enabled = tuner.reference > 430f, padding = 2.dp) { onReference(-1f) }
                SheetButton("+1", Modifier.width(56.dp), enabled = tuner.reference < 450f, padding = 2.dp) { onReference(1f) }
            }
        }
    }
}

@Composable
private fun TuningPickerPage(
    current: GuitarTuning,
    onDismiss: () -> Unit,
    onPick: (GuitarTuning) -> Unit,
    onCustom: () -> Unit
) {
    StudioPage(title = "Afinación", onClose = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            Tuning.presets.groupBy { it.group }.forEach { (group, items) ->
                SheetCard(group) {
                    items.forEachIndexed { index, tuning ->
                        if (index > 0) SheetDivider()
                        val chosen = tuning.id == current.id
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) { onPick(tuning) }
                                .padding(horizontal = 4.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    tuning.name,
                                    color = if (chosen) St.Verde else St.Texto,
                                    fontSize = 15.sp,
                                    fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium
                                )
                                Text(tuning.letters, color = St.Tenue, fontSize = 13.sp, letterSpacing = 0.5.sp)
                            }
                            if (chosen) {
                                Icon(painterResource(R.drawable.st_check), contentDescription = "Actual", tint = St.Verde, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
            if (current.id == Tuning.CUSTOM_ID) {
                SheetCard("Personalizada") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(current.name, color = St.Verde, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(current.letters, color = St.Tenue, fontSize = 13.sp, letterSpacing = 0.5.sp)
                        }
                        Icon(painterResource(R.drawable.st_check), contentDescription = "Actual", tint = St.Verde, modifier = Modifier.size(22.dp))
                    }
                }
            }
            SheetButton("Crear afinación personalizada", Modifier.fillMaxWidth().heightIn(min = 48.dp), onClick = onCustom)
        }
    }
}

@Composable
private fun CustomTuningPage(initial: List<Int>, onDismiss: () -> Unit, onSave: (List<Int>) -> Unit) {
    val strings = remember { mutableStateListOf<Int>().apply { addAll(initial) } }
    StudioPage(
        title = "Afinación personalizada",
        onClose = onDismiss,
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SheetButton("Cancelar", Modifier.weight(1f).heightIn(min = 48.dp), onClick = onDismiss)
                SheetButton("Usar", Modifier.weight(1f).heightIn(min = 48.dp), accent = true) { onSave(strings.toList()) }
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            SheetNote("Ajusta cada cuerda por semitonos. Útil cuando una canción usa una afinación que no está en la lista.")
            SheetCard {
                strings.forEachIndexed { index, midi ->
                    if (index > 0) SheetDivider()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    ) {
                        Text(Tuning.stringName(index), color = St.Tenue, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(32.dp))
                        Text(
                            "${Tuning.label(midi)} · ${Tuning.solfege(midi)}",
                            color = St.Texto,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        SheetButton("−", Modifier.width(52.dp), enabled = midi > MIN_STRING_MIDI, padding = 2.dp) {
                            strings[index] = (midi - 1).coerceAtLeast(MIN_STRING_MIDI)
                        }
                        SheetButton("+", Modifier.width(52.dp), enabled = midi < MAX_STRING_MIDI, padding = 2.dp) {
                            strings[index] = (midi + 1).coerceAtMost(MAX_STRING_MIDI)
                        }
                    }
                }
            }
        }
    }
}

private const val MIN_STRING_MIDI = 28
private const val MAX_STRING_MIDI = 72
