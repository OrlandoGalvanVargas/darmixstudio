package com.darmix.darmixstudio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.darmix.darmixstudio.audio.GuitarTuning
import com.darmix.darmixstudio.audio.TunerMode
import com.darmix.darmixstudio.audio.TunerState
import com.darmix.darmixstudio.audio.Tuning
import com.darmix.darmixstudio.ui.components.TunerMeter
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TunerScreen(viewModel: StudioViewModel, onBack: () -> Unit) {
    val tuner by viewModel.tuner.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(Unit) {
        viewModel.setTunerActive(true)
        onDispose { viewModel.setTunerActive(false) }
    }
    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Afinador") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Volver") } }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item { ReadingCard(tuner) }
            item {
                StringsCard(
                    tuner = tuner,
                    onMode = viewModel::setTunerMode,
                    onString = viewModel::selectTunerString
                )
            }
            item {
                TuningCard(
                    tuning = tuner.tuning,
                    onChange = { picking = true },
                    onEdit = { editing = true }
                )
            }
            item {
                ReferenceCard(
                    tuner = tuner,
                    onTone = viewModel::toggleReferenceTone,
                    onReference = viewModel::adjustTunerReference
                )
            }
        }
    }

    if (picking) {
        TuningPicker(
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
        CustomTuningDialog(
            initial = tuner.tuning.strings,
            onDismiss = { editing = false },
            onSave = {
                editing = false
                viewModel.selectTuning(Tuning.CUSTOM_ID, it)
            }
        )
    }
}

@Composable
private fun TunerCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun ReadingCard(tuner: TunerState) {
    TunerCard {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                if (tuner.listening) tuner.letter else "—",
                style = MaterialTheme.typography.displayLarge,
                color = if (tuner.inTune) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
            )
            if (tuner.listening) {
                Column(Modifier.padding(start = 6.dp, bottom = 10.dp)) {
                    Text(tuner.octave.toString(), style = MaterialTheme.typography.titleMedium)
                    Text(tuner.note, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    when {
                        tuner.ready -> "%+.1f cents".format(tuner.cents)
                        tuner.listening -> "Analizando…"
                        else -> "Toca una cuerda"
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                if (tuner.ready) {
                    Text("%.2f Hz".format(tuner.frequency), style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                }
            }
        }
        TunerMeter(cents = tuner.cents, listening = tuner.ready, inTune = tuner.inTune)
        val target = tuner.activeString
        if (tuner.ready && tuner.hasTarget && target != null) {
            val midi = tuner.tuning.strings[target]
            Text(
                "Objetivo: ${Tuning.stringName(target)} cuerda · ${Tuning.label(midi)} · ${"%.2f".format(tuner.targetFrequency)} Hz",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Text(hint(tuner), style = MaterialTheme.typography.titleSmall)
    }
}

private fun hint(tuner: TunerState): String {
    if (!tuner.listening) return "Toca una sola cuerda al aire y deja que suene"
    if (tuner.settling) return "Escuchando la cuerda: déjala sonar un momento sin tocar la clavija"
    if (tuner.inTune) return "Afinada"
    val cents = tuner.cents
    if (abs(cents) > 50f) {
        val semitones = (abs(cents) / 100f).roundToInt().coerceAtLeast(1)
        val amount = if (semitones == 1) "1 semitono" else "$semitones semitonos"
        return if (cents < 0f) "Muy baja: sube unos $amount (aprieta la clavija)" else "Muy alta: baja unos $amount (afloja la clavija)"
    }
    return if (cents < 0f) "Un poco baja: aprieta la clavija despacio" else "Un poco alta: afloja la clavija despacio"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StringsCard(tuner: TunerState, onMode: (TunerMode) -> Unit, onString: (Int) -> Unit) {
    TunerCard {
        Text("Modo", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                TunerMode.Auto to "Detectar cuerda",
                TunerMode.Fixed to "Cuerda fija",
                TunerMode.Chromatic to "Cromático"
            ).forEach { (mode, label) ->
                FilterChip(selected = tuner.mode == mode, onClick = { onMode(mode) }, label = { Text(label) })
            }
        }
        Text(
            when (tuner.mode) {
                TunerMode.Auto -> "Reconoce sola qué cuerda tocas según la afinación elegida."
                TunerMode.Fixed -> "Compara siempre con la cuerda marcada, aunque esté muy lejos de su nota."
                TunerMode.Chromatic -> "Muestra la nota más cercana, sin importar la afinación."
            },
            style = MaterialTheme.typography.bodySmall
        )
        if (tuner.mode != TunerMode.Chromatic) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                tuner.tuning.strings.forEachIndexed { index, midi ->
                    val active = if (tuner.mode == TunerMode.Fixed) tuner.selectedString == index else tuner.activeString == index
                    val done = index in tuner.tunedStrings
                    FilterChip(
                        selected = active,
                        onClick = { onString(index) },
                        label = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(Tuning.stringName(index), style = MaterialTheme.typography.labelSmall)
                                Text(Tuning.label(midi), style = MaterialTheme.typography.titleSmall)
                                Text(if (done) "Lista" else " ", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    )
                }
            }
            val pending = 6 - tuner.tunedStrings.size
            Text(
                if (pending == 0) "Las seis cuerdas quedaron afinadas" else "Faltan $pending cuerdas por confirmar",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun TuningCard(tuning: GuitarTuning, onChange: () -> Unit, onEdit: () -> Unit) {
    TunerCard {
        Text("Afinación", style = MaterialTheme.typography.labelLarge)
        Text(tuning.name, style = MaterialTheme.typography.titleLarge)
        Text(tuning.letters, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
        Text(
            "De la 6ª a la 1ª cuerda, como aparece a la izquierda de las tablaturas.",
            style = MaterialTheme.typography.bodySmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onChange) { Text("Cambiar afinación") }
            OutlinedButton(onClick = onEdit) { Text("Personalizar") }
        }
    }
}

@Composable
private fun ReferenceCard(tuner: TunerState, onTone: () -> Unit, onReference: (Float) -> Unit) {
    TunerCard {
        Text("Tono de referencia", style = MaterialTheme.typography.labelLarge)
        val midi = tuner.tuning.strings[tuner.selectedString.coerceIn(0, 5)]
        Text(
            "Reproduce la nota de la ${Tuning.stringName(tuner.selectedString)} cuerda (${Tuning.label(midi)}) para afinar de oído. " +
                "Elige otra cuerda tocándola arriba.",
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedButton(onClick = onTone) { Text(if (tuner.tonePlaying) "Detener tono" else "Escuchar ${Tuning.label(midi)}") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Referencia La4 = ${"%.0f".format(tuner.reference)} Hz",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = { onReference(-1f) }) { Text("−1") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { onReference(1f) }) { Text("+1") }
        }
    }
}

@Composable
private fun TuningPicker(
    current: GuitarTuning,
    onDismiss: () -> Unit,
    onPick: (GuitarTuning) -> Unit,
    onCustom: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Afinación") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Tuning.presets.groupBy { it.group }.forEach { (group, items) ->
                    Text(group, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    items.forEach { tuning ->
                        TextButton(onClick = { onPick(tuning) }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(
                                    tuning.name + if (tuning.id == current.id) " · actual" else "",
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(tuning.letters, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
                TextButton(onClick = onCustom, modifier = Modifier.fillMaxWidth()) { Text("Crear afinación personalizada") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } }
    )
}

@Composable
private fun CustomTuningDialog(initial: List<Int>, onDismiss: () -> Unit, onSave: (List<Int>) -> Unit) {
    val strings = remember { mutableStateListOf<Int>().apply { addAll(initial) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Afinación personalizada") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Ajusta cada cuerda por semitonos. Útil cuando una canción usa una afinación que no está en la lista.",
                    style = MaterialTheme.typography.bodySmall
                )
                strings.forEachIndexed { index, midi ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Tuning.stringName(index), modifier = Modifier.width(36.dp))
                        Text(
                            "${Tuning.label(midi)} · ${Tuning.solfege(midi)}",
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { strings[index] = (midi - 1).coerceAtLeast(28) },
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) { Text("−") }
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = { strings[index] = (midi + 1).coerceAtMost(72) },
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) { Text("+") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(strings.toList()) }) { Text("Usar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
