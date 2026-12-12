package com.darmix.darmixstudio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.darmix.darmixstudio.data.EffectPreset
import com.darmix.darmixstudio.data.EffectStyle
import com.darmix.darmixstudio.data.TrackEffects
import com.darmix.darmixstudio.data.TrackModel
import com.darmix.darmixstudio.data.Voices
import com.darmix.darmixstudio.ui.components.StepSlider
import kotlin.math.roundToInt

private val acousticNames = listOf(
    TrackEffects.GUITAR_ORIGINAL to "Nailon original",
    TrackEffects.GUITAR_CONCERT to "Clásica de concierto",
    TrackEffects.GUITAR_DREADNOUGHT to "Dreadnought",
    TrackEffects.GUITAR_JUMBO to "Jumbo",
    TrackEffects.GUITAR_ROUND_SHOULDER to "Hombro redondo",
    TrackEffects.GUITAR_AUDITORIUM to "Auditorio",
    TrackEffects.GUITAR_TWELVE_ACOUSTIC to "Doce cuerdas"
)

private val electricNames = listOf(
    TrackEffects.GUITAR_STRAT to "Stratocaster",
    TrackEffects.GUITAR_TELE to "Telecaster",
    TrackEffects.GUITAR_LES_PAUL to "Les Paul",
    TrackEffects.GUITAR_CASINO to "Epiphone Casino",
    TrackEffects.GUITAR_RICKENBACKER to "Rickenbacker 12",
    TrackEffects.GUITAR_FLYING_V to "Flying V / Explorer",
    TrackEffects.GUITAR_DEAN_ML to "Dean ML",
    TrackEffects.GUITAR_ACTIVE to "Activa EMG"
)

private val guitarNames = acousticNames + electricNames

private val kindNames = listOf(
    TrackEffects.KIND_GUITAR to "Guitarra",
    TrackEffects.KIND_BASS to "Bajo",
    TrackEffects.KIND_VOICE to "Instrumento",
    TrackEffects.KIND_VOCAL to "Voz"
)

private val noteNames = listOf("Do", "Do♯", "Re", "Mi♭", "Mi", "Fa", "Fa♯", "Sol", "La♭", "La", "Si♭", "Si")

private val vocalKeyNames = listOf(0 to "Automática") + noteNames.mapIndexed { i, name -> i + 1 to name }

private fun vocalSpeedLabel(ms: Float): String = if (ms < 2f) "Instantánea" else "${ms.roundToInt()} ms"

private val octaveNames = listOf(
    -1 to "Una octava abajo",
    0 to "Original",
    1 to "Una octava arriba"
)

private val guitarNotes = mapOf(
    TrackEffects.GUITAR_CONCERT to "Sigue siendo nailon, con menos retumbe de caja y más aire en los agudos.",
    TrackEffects.GUITAR_DREADNOUGHT to "Cuerdas de acero y caja grande, al estilo de una Martin D-28.",
    TrackEffects.GUITAR_JUMBO to "Caja jumbo al estilo de una Gibson J-200: graves profundos para rasgueo.",
    TrackEffects.GUITAR_ROUND_SHOULDER to "Al estilo de una Gibson J-45 o J-160E: medios al frente y ataque seco.",
    TrackEffects.GUITAR_AUDITORIUM to "Al estilo de una Taylor de cuerpo auditorio: definida y brillante.",
    TrackEffects.GUITAR_TWELVE_ACOUSTIC to "Suma la octava de cada nota con una ligera separación, como las cuerdas dobles.",
    TrackEffects.GUITAR_STRAT to "Pastilla de bobina simple con brillo y ataque marcado.",
    TrackEffects.GUITAR_TELE to "Bobina simple de puente: más filo y medios agudos.",
    TrackEffects.GUITAR_LES_PAUL to "Humbucker clásico: cuerpo, medios gruesos y más sustain.",
    TrackEffects.GUITAR_CASINO to "Caja hueca con pastillas P-90: medios presentes y respuesta viva.",
    TrackEffects.GUITAR_RICKENBACKER to "Eléctrica de doce cuerdas brillante y comprimida.",
    TrackEffects.GUITAR_FLYING_V to "Humbucker con medios marcados, la base del hard rock y metal de los 80.",
    TrackEffects.GUITAR_DEAN_ML to "Humbucker de alta salida y respuesta agresiva, con medios más recortados.",
    TrackEffects.GUITAR_ACTIVE to "Pastilla activa: salida alta, sonido parejo y comprimido para metal."
)

private val pedalNames = listOf(
    TrackEffects.PEDAL_OFF to "Ninguno",
    TrackEffects.PEDAL_SCREAMER to "Tube Screamer",
    TrackEffects.PEDAL_FUZZ to "Fuzz",
    TrackEffects.PEDAL_TREBLE to "Treble booster",
    TrackEffects.PEDAL_SIX_BAND to "Ecualizador de 6 bandas"
)

private val pedalNotes = mapOf(
    TrackEffects.PEDAL_SCREAMER to "Refuerza los medios y aprieta los graves antes del amplificador. Con poca saturación y nivel alto funciona como en el metal de los 80.",
    TrackEffects.PEDAL_FUZZ to "Saturación de transistores muy cuadrada, como los fuzz de los 60.",
    TrackEffects.PEDAL_TREBLE to "Realza los agudos y empuja al amplificador, típico del rock británico de los 70.",
    TrackEffects.PEDAL_SIX_BAND to "Ecualizador usado como refuerzo antes de un amplificador de alta ganancia."
)

private val ampNames = listOf(
    TrackEffects.AMP_OFF to "Apagado",
    TrackEffects.AMP_TAPE to "Cinta",
    TrackEffects.AMP_TWIN to "Fender Twin",
    TrackEffects.AMP_BASSMAN to "Fender Bassman",
    TrackEffects.AMP_AC30 to "Vox AC30",
    TrackEffects.AMP_JCM800 to "Marshall JCM800",
    TrackEffects.AMP_MARK to "Mesa Mark IIC+",
    TrackEffects.AMP_RANDALL to "Randall de transistores",
    TrackEffects.AMP_JC120 to "Roland JC-120"
)

private val ampNotes = mapOf(
    TrackEffects.AMP_TAPE to "Saturación suave de cinta, sin gabinete: calidez sin sonar a amplificador.",
    TrackEffects.AMP_TWIN to "Limpio americano con mucho margen, bocinas de 12 pulgadas abiertas.",
    TrackEffects.AMP_BASSMAN to "Limpio cálido que satura de forma redonda al subir la ganancia.",
    TrackEffects.AMP_AC30 to "Brillo y campaneo británico de clase A, con gabinete Celestion Alnico.",
    TrackEffects.AMP_JCM800 to "Distorsión británica con medios marcados y gabinete 4×12.",
    TrackEffects.AMP_MARK to "Alta ganancia en cascada con ecualizador gráfico en V.",
    TrackEffects.AMP_RANDALL to "Distorsión de transistores muy apretada, con controles de ±12 dB.",
    TrackEffects.AMP_JC120 to "Transistores totalmente limpios, para limpios con chorus."
)

private val modNames = listOf(
    TrackEffects.MOD_OFF to "Apagada",
    TrackEffects.MOD_CHORUS to "Chorus",
    TrackEffects.MOD_ENSEMBLE to "Ensamble",
    TrackEffects.MOD_FLANGER to "Flanger",
    TrackEffects.MOD_PHASER to "Phaser",
    TrackEffects.MOD_TREMOLO to "Trémolo",
    TrackEffects.MOD_DOUBLE to "Doblaje",
    TrackEffects.MOD_ROTARY to "Leslie"
)

private val delayNames = listOf(
    TrackEffects.DELAY_OFF to "Apagado",
    TrackEffects.DELAY_DIGITAL to "Digital",
    TrackEffects.DELAY_TAPE to "Cinta",
    TrackEffects.DELAY_PING_PONG to "Ping-pong",
    TrackEffects.DELAY_REVERSE to "Al revés"
)

private val syncNames = listOf(
    TrackEffects.SYNC_QUARTER to "Negra",
    TrackEffects.SYNC_EIGHTH_DOTTED to "Corchea con puntillo",
    TrackEffects.SYNC_EIGHTH to "Corchea",
    TrackEffects.SYNC_SIXTEENTH to "Semicorchea",
    TrackEffects.SYNC_FREE to "Libre"
)

private val bassNames = listOf(
    TrackEffects.BASS_PRECISION to "Precision",
    TrackEffects.BASS_JAZZ to "Jazz Bass",
    TrackEffects.BASS_HOFNER to "Höfner de violín",
    TrackEffects.BASS_RICKENBACKER to "Rickenbacker 4001",
    TrackEffects.BASS_SIX to "Fender Bass VI",
    TrackEffects.BASS_ACTIVE to "Activo",
    TrackEffects.BASS_UPRIGHT to "Contrabajo",
    TrackEffects.BASS_ACOUSTIC to "Bajo acústico"
)

private val bassNotes = mapOf(
    TrackEffects.BASS_PRECISION to "Fender Precision: grave firme y medios con cuerpo; el bajo más usado en rock, soul y pop.",
    TrackEffects.BASS_JAZZ to "Fender Jazz Bass: medios más recortados y agudos con definición.",
    TrackEffects.BASS_HOFNER to "Höfner 500/1: caja hueca y cuerdas lisas; notas redondas y cortas.",
    TrackEffects.BASS_RICKENBACKER to "Rickenbacker 4001: más sustain y medios agudos marcados, con gruñido.",
    TrackEffects.BASS_SIX to "Bajo de seis cuerdas: registro un poco más alto y sonido con más ataque.",
    TrackEffects.BASS_ACTIVE to "Bajo con electrónica activa: grave profundo, medios recortados y mucho ataque.",
    TrackEffects.BASS_UPRIGHT to "Contrabajo de madera: golpe al inicio, sin agudos y notas que se apagan pronto.",
    TrackEffects.BASS_ACOUSTIC to "Bajo de caja acústica: grave con aire y un poco de brillo de cuerda."
)

private val bassPedalNames = listOf(
    TrackEffects.BASS_PEDAL_OFF to "Limpio",
    TrackEffects.BASS_PEDAL_OVERDRIVE to "Overdrive",
    TrackEffects.BASS_PEDAL_FUZZ to "Fuzz",
    TrackEffects.BASS_PEDAL_MUFF to "Big Muff"
)

private val bassPedalNotes = mapOf(
    TrackEffects.BASS_PEDAL_OVERDRIVE to "Saturación suave de los medios; el grave se mantiene limpio gracias a la mezcla.",
    TrackEffects.BASS_PEDAL_FUZZ to "Fuzz de transistores de los 60.",
    TrackEffects.BASS_PEDAL_MUFF to "Fuzz denso y sostenido con los medios recortados."
)

private val bassAmpNames = listOf(
    TrackEffects.BASS_AMP_DIRECT to "Directo",
    TrackEffects.BASS_AMP_TUBE to "Válvulas clásico",
    TrackEffects.BASS_AMP_SVT to "Ampeg SVT"
)

private val bassAmpNotes = mapOf(
    TrackEffects.BASS_AMP_DIRECT to "Directo a la consola, sin amplificador.",
    TrackEffects.BASS_AMP_TUBE to "Amplificador de válvulas de los 60 con una bocina de 15 pulgadas: cálido y redondo.",
    TrackEffects.BASS_AMP_SVT to "Ampeg SVT con gabinete de 8×10: grave grande y grano en los medios al subir la ganancia."
)

fun effectsSummary(effects: TrackEffects, presets: List<EffectPreset> = emptyList()): String {
    if (!effects.hasAny) return "Sin efectos"
    val parts = if (effects.vocalMode) buildList {
        add(if (effects.vocalTune) "Voz afinada" else "Mejora de voz")
        if (effects.modulation != TrackEffects.MOD_OFF) add(modNames.first { it.first == effects.modulation }.second)
        if (effects.delay != TrackEffects.DELAY_OFF) add("Eco " + delayNames.first { it.first == effects.delay }.second.lowercase())
    } else if (effects.voiceMode) buildList {
        add(Voices.find(effects.voice).name)
        if (effects.voiceOctave != 0) add(if (effects.voiceOctave > 0) "Octava arriba" else "Octava abajo")
        if (effects.modulation != TrackEffects.MOD_OFF) add(modNames.first { it.first == effects.modulation }.second)
        if (effects.delay != TrackEffects.DELAY_OFF) add("Eco " + delayNames.first { it.first == effects.delay }.second.lowercase())
    } else if (effects.bassMode) buildList {
        add("Bajo " + bassNames.first { it.first == effects.bassModel }.second)
        if (effects.compressor) add("Compresor")
        if (effects.bassPedal != TrackEffects.BASS_PEDAL_OFF) add(bassPedalNames.first { it.first == effects.bassPedal }.second)
        if (effects.bassAmp != TrackEffects.BASS_AMP_DIRECT) add(bassAmpNames.first { it.first == effects.bassAmp }.second)
        if (effects.modulation != TrackEffects.MOD_OFF) add(modNames.first { it.first == effects.modulation }.second)
        if (effects.delay != TrackEffects.DELAY_OFF) add("Eco " + delayNames.first { it.first == effects.delay }.second.lowercase())
    } else buildList {
        if (effects.instrument != TrackEffects.GUITAR_ORIGINAL) add(guitarNames.first { it.first == effects.instrument }.second)
        if (effects.compressor) add("Compresor")
        if (effects.pedal != TrackEffects.PEDAL_OFF) add(pedalNames.first { it.first == effects.pedal }.second)
        if (effects.amp != TrackEffects.AMP_OFF) add(ampNames.first { it.first == effects.amp }.second)
        if (effects.modulation != TrackEffects.MOD_OFF) add(modNames.first { it.first == effects.modulation }.second)
        if (effects.delay != TrackEffects.DELAY_OFF) add("Eco " + delayNames.first { it.first == effects.delay }.second.lowercase())
    }
    val style = EffectStyle.find(effects.style)?.takeIf { it.id != EffectStyle.NATURAL }?.name
        ?: presets.firstOrNull { it.styleId == effects.style }?.name
    val text = (if (style != null) "$style: " else "") + parts.joinToString(" · ")
    return if (effects.enabled) text else "Desactivados · $text"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EffectsDialog(
    track: TrackModel,
    bpm: Float,
    sampleRate: Int,
    position: Long,
    playing: Boolean,
    canPlay: Boolean,
    preparingOctave: Boolean,
    voiceProgress: Float?,
    vocalKey: List<Int>?,
    onPlay: () -> Unit,
    onChange: ((TrackEffects) -> TrackEffects) -> Unit,
    onStyle: (EffectStyle) -> Unit,
    presets: List<EffectPreset>,
    onSavePreset: (String) -> Unit,
    onApplyPreset: (EffectPreset) -> Unit,
    onRenamePreset: (String, String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val fx = track.effects
    var tab by rememberSaveable(track.id) { mutableStateOf(if (fx.hasAny) fx.kind else -1) }
    var naturalPicked by rememberSaveable(track.id) { mutableStateOf(false) }
    LaunchedEffect(fx.kind, fx.hasAny) {
        if (fx.hasAny) tab = fx.kind
    }
    val showing = tab >= 0 && tab == fx.kind
    var saving by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    if (saving) {
        val currentPreset = presets.firstOrNull { it.styleId == fx.style }
        val suggestion = currentPreset?.name
            ?: EffectStyle.find(fx.style)?.takeIf { it.id != EffectStyle.NATURAL }?.name
            ?: "Mi ajuste ${presets.count { it.kind == fx.kind } + 1}"
        PresetNameDialog(
            title = when (fx.kind) {
                TrackEffects.KIND_VOCAL -> "Guardar ajuste de voz"
                TrackEffects.KIND_VOICE -> "Guardar ajuste de instrumento"
                TrackEffects.KIND_BASS -> "Guardar ajuste de bajo"
                else -> "Guardar ajuste de guitarra"
            },
            initial = suggestion,
            confirm = "Guardar",
            description = when (fx.kind) {
                TrackEffects.KIND_VOCAL -> "Se guarda todo lo que configuraste en esta pista: afinación automática, tonalidad, mejora de voz, modulación y eco. Podrás aplicarlo en cualquier pista de cualquier proyecto."
                TrackEffects.KIND_VOICE -> "Se guarda todo lo que configuraste en esta pista: instrumento, octava, sensibilidad, dinámica, modulación y eco. Podrás aplicarlo en cualquier pista de cualquier proyecto."
                TrackEffects.KIND_BASS -> "Se guarda todo lo que configuraste en esta pista: estilo, modelo de bajo, saturación, amplificador, modulación y eco. Podrás aplicarlo en cualquier pista de cualquier proyecto."
                else -> "Se guarda todo lo que configuraste en esta pista: estilo, guitarra, pedal, amplificador, modulación y eco. Podrás aplicarlo en cualquier pista de cualquier proyecto."
            },
            conflict = { name -> presets.any { it.kind == fx.kind && it.name.equals(name.trim(), ignoreCase = true) } },
            onConfirm = { name ->
                onSavePreset(name)
                saving = false
            },
            onDismiss = { saving = false }
        )
    }
    renaming?.let { id ->
        val preset = presets.firstOrNull { it.id == id }
        if (preset == null) {
            renaming = null
        } else {
            PresetNameDialog(
                title = "Renombrar ajuste",
                initial = preset.name,
                confirm = "Renombrar",
                description = null,
                conflict = { name -> presets.any { it.id != id && it.kind == preset.kind && it.name.equals(name.trim(), ignoreCase = true) } },
                onConfirm = { name ->
                    onRenamePreset(id, name)
                    renaming = null
                },
                onDismiss = { renaming = null }
            )
        }
    }
    deleting?.let { id ->
        val preset = presets.firstOrNull { it.id == id }
        if (preset == null) {
            deleting = null
        } else {
            AlertDialog(
                onDismissRequest = { deleting = null },
                title = { Text("Eliminar ajuste") },
                text = {
                    Text(
                        buildAnnotatedString {
                            append("Se eliminará ")
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(preset.name) }
                            append(". Las pistas que ya lo usan conservan sus efectos.")
                        }
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        onDeletePreset(id)
                        deleting = null
                    }) { Text("Eliminar") }
                },
                dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } }
            )
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Efectos", style = MaterialTheme.typography.titleLarge)
                        Text(track.name, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { saving = true }, enabled = fx.hasAny) { Text("Guardar ajuste") }
                    TextButton(onClick = onDismiss) { Text("Cerrar") }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Button(onClick = onPlay, enabled = canPlay) { Text(if (playing) "Detener" else "Reproducir") }
                    Text(formatTime(position, sampleRate), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium)
                }
                HorizontalDivider()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (fx.hasAny) FxCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Efectos activos", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Apágalos para comparar con la guitarra sin efectos. Se aplican al reproducir y al exportar; la grabación original no se modifica.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(checked = fx.enabled, onCheckedChange = { value -> onChange { it.copy(enabled = value) } })
                        }
                    }

                    FxCard {
                        Text("Instrumento", style = MaterialTheme.typography.titleMedium)
                        Chips(kindNames, tab) { v -> tab = v }
                        when (tab) {
                            -1 -> Note("Elige el tipo de efecto para esta pista. Nada cambia en el sonido hasta que escojas un estilo o un ajuste.")
                            TrackEffects.KIND_BASS -> Note("Toca la línea de bajo en las cuerdas 6.ª a 3.ª, en las mismas posiciones que en un bajo: el resultado sonará en su registro real, una octava abajo.")
                            TrackEffects.KIND_VOCAL -> Note("Para pistas de voz: afina las notas, aclara la voz, controla las eses y empareja el volumen.")
                            TrackEffects.KIND_VOICE -> Note("Se reconocen las notas que tocaste y las interpreta otro instrumento grabado nota por nota: piano, cuerdas, metales, maderas, guitarras, bajos y más.")
                        }
                        if (tab >= 0 && !showing && fx.hasAny) {
                            val applied = kindNames.first { it.first == fx.kind }.second.lowercase()
                            Note("La pista conserva sus efectos de $applied hasta que elijas un estilo o un ajuste de este tipo.")
                        }
                    }

                    FxCard {
                        var managing by rememberSaveable { mutableStateOf(false) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Mis ajustes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            if (presets.isNotEmpty()) {
                                TextButton(onClick = { managing = !managing }) { Text(if (managing) "Listo" else "Administrar") }
                            }
                        }
                        if (presets.isEmpty()) {
                            Note("Cuando tengas una configuración que te guste, toca Guardar ajuste arriba. Quedará aquí para aplicarla con un toque en otras pistas y proyectos.")
                        } else if (managing) {
                            presets.forEach { preset ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(preset.name, style = MaterialTheme.typography.bodyMedium)
                                        Text(kindNames.first { it.first == preset.kind }.second, style = MaterialTheme.typography.bodySmall)
                                    }
                                    TextButton(onClick = { renaming = preset.id }) { Text("Renombrar") }
                                    TextButton(onClick = { deleting = preset.id }) { Text("Eliminar") }
                                }
                            }
                        } else {
                            kindNames.forEach { (kind, label) ->
                                val group = presets.filter { it.kind == kind }
                                if (group.isNotEmpty()) {
                                    Text(label, style = MaterialTheme.typography.labelMedium)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        group.forEach { preset ->
                                            FilterChip(selected = fx.style == preset.styleId, onClick = { onApplyPreset(preset) }, label = { Text(preset.name) })
                                        }
                                    }
                                }
                            }
                            presets.firstOrNull { it.styleId == fx.style }?.let { Note(effectsSummary(it.effects)) }
                        }
                    }

                    if (tab >= 0) FxCard {
                        Text("Estilos", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Puntos de partida inspirados en guitarras, equipos y discos concretos. Después puedes ajustar cada módulo.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        val current = EffectStyle.find(fx.style)?.takeIf {
                            it.kind == tab && showing && (it.id != EffectStyle.NATURAL || naturalPicked)
                        }
                        val categories = EffectStyle.categoriesFor(tab)
                        var chosen by rememberSaveable(track.id, tab) { mutableStateOf(current?.category ?: categories.first()) }
                        val category = if (chosen in categories) chosen else categories.first()
                        Chips(categories.mapIndexed { i, c -> i to c }, categories.indexOf(category)) { i ->
                            chosen = categories[i]
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EffectStyle.all.filter { it.category == category && it.kind == tab }.forEach { style ->
                                FilterChip(
                                    selected = current?.id == style.id,
                                    onClick = {
                                        naturalPicked = style.id == EffectStyle.NATURAL
                                        onStyle(style)
                                    },
                                    label = { Text(style.name) }
                                )
                            }
                            if (showing && fx.style == EffectStyle.CUSTOM) {
                                FilterChip(selected = true, onClick = {}, label = { Text("Personalizado") })
                            }
                        }
                        current?.let { Text(it.description, style = MaterialTheme.typography.bodySmall) }
                    }

                    if (showing) {
                    if (fx.vocalMode) {
                    FxCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Afinación automática", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Switch(checked = fx.vocalTune, onCheckedChange = { value ->
                                onChange {
                                    val d = TrackEffects()
                                    if (value) it.copy(vocalTune = true, vocalKey = d.vocalKey, vocalScale = d.vocalScale, vocalAmount = d.vocalAmount, vocalSpeed = d.vocalSpeed).custom()
                                    else it.copy(vocalTune = false).custom()
                                }
                            })
                        }
                        Note("Detecta la nota que cantas en cada momento y la lleva a la nota correcta de la tonalidad, conservando el timbre de tu voz.")
                        if (fx.vocalTune) {
                            if (preparingOctave) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp)
                                    Text("Analizando y afinando la voz…", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Text("Tonalidad", style = MaterialTheme.typography.labelMedium)
                            Chips(vocalKeyNames, fx.vocalKey) { k ->
                                onChange { it.copy(vocalKey = k, vocalScale = if (k == 0 && it.vocalScale == TrackEffects.VOCAL_SCALE_MINOR) TrackEffects.VOCAL_SCALE_KEY else it.vocalScale).custom() }
                            }
                            vocalKey?.takeIf { it.size >= 2 && it[0] in 0..11 }?.let { info ->
                                Note("Tonalidad detectada en tu voz: ${noteNames[info[0]]} ${if (info[1] == 2) "menor" else "mayor"}.")
                            }
                            Text("Escala", style = MaterialTheme.typography.labelMedium)
                            val scaleOptions = if (fx.vocalKey == 0) {
                                listOf(TrackEffects.VOCAL_SCALE_KEY to "La de la tonalidad", TrackEffects.VOCAL_SCALE_CHROMATIC to "Cromática")
                            } else {
                                listOf(TrackEffects.VOCAL_SCALE_KEY to "Mayor", TrackEffects.VOCAL_SCALE_MINOR to "Menor", TrackEffects.VOCAL_SCALE_CHROMATIC to "Cromática")
                            }
                            Chips(scaleOptions, fx.vocalScale) { v -> onChange { it.copy(vocalScale = v).custom() } }
                            Note(
                                if (fx.vocalScale == TrackEffects.VOCAL_SCALE_CHROMATIC) "Cromática lleva cada nota al semitono más cercano, sin importar la tonalidad. Es la opción más segura si la canción cambia de tonalidad."
                                else "Solo usa las notas de la escala, así una nota desafinada nunca cae en una nota que no pertenece a la canción."
                            )
                            FxSlider("Corrección", percent(fx.vocalAmount), fx.vocalAmount, 0f..1f) { v -> onChange { it.copy(vocalAmount = v).custom() } }
                            FxSlider("Velocidad", vocalSpeedLabel(fx.vocalSpeed), fx.vocalSpeed, 0f..200f) { v -> onChange { it.copy(vocalSpeed = v).custom() } }
                            Note("Rápida (0 a 20 ms) da el efecto autotune marcado. Lenta (60 a 120 ms) suena natural y conserva el vibrato y los deslizamientos.")
                        }
                    }
                    FxCard {
                        Text("Mejora de voz", style = MaterialTheme.typography.titleMedium)
                        FxSlider("Claridad", percent(fx.vocalClarity), fx.vocalClarity, 0f..1f) { v -> onChange { it.copy(vocalClarity = v).custom() } }
                        Note("Realza la presencia y el aire de la voz para que se entienda y quede al frente.")
                        FxSlider("Cuerpo", percent(fx.vocalBody), fx.vocalBody, 0f..1f) { v -> onChange { it.copy(vocalBody = v).custom() } }
                        Note("Menos cuerpo quita el sonido opaco o encajonado del micrófono del teléfono; más cuerpo da calidez.")
                        FxSlider("Control de eses", percent(fx.vocalDeess), fx.vocalDeess, 0f..1f) { v -> onChange { it.copy(vocalDeess = v).custom() } }
                        FxSlider("Compresión", percent(fx.vocalComp), fx.vocalComp, 0f..1f) { v -> onChange { it.copy(vocalComp = v).custom() } }
                        FxSlider("Volumen", "%+.1f dB".format(fx.vocalLevelDb), fx.vocalLevelDb, -12f..12f) { v ->
                            onChange { it.copy(vocalLevelDb = if (kotlin.math.abs(v) < 0.25f) 0f else v).custom() }
                        }
                        Note("Deja activada la limpieza y ecualización de la pista: quita el ruido de fondo y el eco del cuarto antes de esta cadena.")
                    }
                    } else if (fx.voiceMode) {
                    FxCard {
                        Text("Sonido", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Instrumentos reales grabados nota por nota. Elige una familia y después el instrumento.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        val selected = Voices.find(fx.voice)
                        var family by rememberSaveable(track.id, selected.family) { mutableStateOf(selected.family) }
                        Chips(Voices.families.mapIndexed { i, f -> i to f }, Voices.families.indexOf(family).coerceAtLeast(0)) { i ->
                            family = Voices.families[i]
                        }
                        Chips(Voices.all.filter { it.family == family }.map { it.id to it.name }, fx.voice) { type -> onChange { it.withVoice(type) } }
                        Note(selected.note)
                        if (preparingOctave) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(modifier = Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp)
                                val value = voiceProgress
                                Text(
                                    if (value != null && value < 1f) "Reconociendo las notas de la pista… ${(value * 100f).roundToInt()} %"
                                    else "Preparando el instrumento…",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        Text("Registro", style = MaterialTheme.typography.labelMedium)
                        Chips(octaveNames, fx.voiceOctave) { v -> onChange { it.copy(voiceOctave = v).custom() } }
                        FxSlider("Afinación", "%+d cents".format(fx.voiceTune), fx.voiceTune.toFloat(), -100f..100f) { v ->
                            onChange { it.copy(voiceTune = v.roundToInt()).custom() }
                        }
                        Note("Sube o baja la afinación del instrumento para acoplarlo a tu guitarra; 100 cents equivalen a un semitono.")
                        FxSlider("Sensibilidad", percent(fx.voiceSensitivity), fx.voiceSensitivity, 0f..1f) { v ->
                            onChange { it.copy(voiceSensitivity = v).custom() }
                        }
                        Note("Más sensibilidad detecta notas suaves y adornos; menos deja solo las notas claras y evita notas falsas.")
                        FxSlider("Dinámica", percent(fx.voiceDynamics), fx.voiceDynamics, 0f..1f) { v ->
                            onChange { it.copy(voiceDynamics = v).custom() }
                        }
                        Note("Cuánto sigue el instrumento la fuerza de tu pulsación. Al mínimo, todas las notas suenan parejas.")
                        FxSlider("Volumen", "%+.1f dB".format(fx.voiceLevelDb), fx.voiceLevelDb, -12f..12f) { v ->
                            onChange { it.copy(voiceLevelDb = if (kotlin.math.abs(v) < 0.25f) 0f else v).custom() }
                        }
                        FxSlider("Guitarra original", percent(fx.voiceBlend), fx.voiceBlend, 0f..1f) { v ->
                            onChange { it.copy(voiceBlend = v).custom() }
                        }
                        Note("Mezcla tu guitarra debajo del instrumento para doblar la parte.")
                    }
                    } else if (fx.bassMode) {
                    FxCard {
                        Text("Bajo", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Tu toma se baja una octava conservando el ritmo y el ataque, y después se le da el carácter del bajo elegido.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Chips(bassNames, fx.bassModel) { type -> onChange { it.withBassModel(type) } }
                        bassNotes[fx.bassModel]?.let { Note(it) }
                        if (preparingOctave) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(modifier = Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp)
                                Text("Preparando el bajo de esta pista…", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        FxSlider("Refuerzo grave", percent(fx.bassSub), fx.bassSub, 0f..1f) { v -> onChange { it.copy(bassSub = v).custom() } }
                        Note("Suma una fundamental limpia que sigue las notas que tocas; el micrófono del teléfono capta poco grave y esto lo recupera.")
                        FxSlider("Ataque", percent(fx.bassAttack), fx.bassAttack, 0f..1f) { v -> onChange { it.copy(bassAttack = v).custom() } }
                        FxSlider("Volumen", "%+.1f dB".format(fx.bassLevelDb), fx.bassLevelDb, -12f..12f) { v ->
                            onChange { it.copy(bassLevelDb = if (kotlin.math.abs(v) < 0.25f) 0f else v).custom() }
                        }
                    }

                    FxCard {
                        Text("Saturación", style = MaterialTheme.typography.titleMedium)
                        Chips(bassPedalNames, fx.bassPedal) { type -> onChange { it.withBassPedal(type) } }
                        bassPedalNotes[fx.bassPedal]?.let { Note(it) }
                        if (fx.bassPedal != TrackEffects.BASS_PEDAL_OFF) {
                            FxSlider("Saturación", percent(fx.bassPedalDrive), fx.bassPedalDrive, 0f..1f) { v ->
                                onChange { it.copy(bassPedalDrive = v).custom() }
                            }
                            FxSlider("Mezcla con el limpio", percent(fx.bassPedalBlend), fx.bassPedalBlend, 0f..1f) { v ->
                                onChange { it.copy(bassPedalBlend = v).custom() }
                            }
                        }
                    }

                    FxCard {
                        Text("Amplificador de bajo", style = MaterialTheme.typography.titleMedium)
                        Chips(bassAmpNames, fx.bassAmp) { type -> onChange { it.withBassAmp(type) } }
                        bassAmpNotes[fx.bassAmp]?.let { Note(it) }
                        if (fx.bassAmp != TrackEffects.BASS_AMP_DIRECT) {
                            FxSlider("Ganancia", percent(fx.bassAmpDrive), fx.bassAmpDrive, 0f..1f) { v -> onChange { it.copy(bassAmpDrive = v).custom() } }
                        }
                        FxSlider("Graves", knob(fx.bassLow), fx.bassLow, 0f..1f) { v -> onChange { it.copy(bassLow = v).custom() } }
                        FxSlider("Medios", knob(fx.bassMid), fx.bassMid, 0f..1f) { v -> onChange { it.copy(bassMid = v).custom() } }
                        FxSlider("Agudos", knob(fx.bassHigh), fx.bassHigh, 0f..1f) { v -> onChange { it.copy(bassHigh = v).custom() } }
                    }
                    } else {
                    FxCard {
                        Text("Guitarra", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Transforma tu nailon en otro tipo de guitarra antes del resto de la cadena.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text("Acústicas", style = MaterialTheme.typography.labelMedium)
                        Chips(acousticNames, fx.instrument) { type -> onChange { it.withInstrument(type) } }
                        Text("Eléctricas", style = MaterialTheme.typography.labelMedium)
                        Chips(electricNames, fx.instrument) { type -> onChange { it.withInstrument(type) } }
                        guitarNotes[fx.instrument]?.let { Note(it) }
                        if (fx.isElectric) {
                            Note("Una eléctrica suena completa a través de un amplificador; si no había uno, se activa el Fender Twin limpio.")
                        }
                        if (fx.needsOctave && preparingOctave) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(modifier = Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp)
                                Text("Preparando la octava de esta pista…", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (fx.instrument != TrackEffects.GUITAR_ORIGINAL) {
                            FxSlider("Intensidad", percent(fx.instrumentAmount), fx.instrumentAmount, 0f..1f) { v ->
                                onChange { it.copy(instrumentAmount = v).custom() }
                            }
                        }
                    }
                    }

                    if (!fx.voiceMode && !fx.vocalMode) {
                    FxCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Puerta de ruido", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Switch(checked = fx.gate, onCheckedChange = { value -> onChange { it.copy(gate = value, gateDb = if (value) TrackEffects().gateDb else it.gateDb).custom() } })
                        }
                        Note("Silencia el fondo entre notas. Imprescindible con mucha ganancia, porque la distorsión también amplifica el ruido.")
                        if (fx.gate) {
                            FxSlider("Umbral", "${fx.gateDb.roundToInt()} dB", fx.gateDb, -80f..-30f) { v ->
                                onChange { it.copy(gateDb = v).custom() }
                            }
                        }
                    }

                    FxCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Compresor", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Switch(checked = fx.compressor, onCheckedChange = { value -> onChange { it.copy(compressor = value, compressorAmount = if (value) TrackEffects().compressorAmount else it.compressorAmount).custom() } })
                        }
                        Note("Empareja el volumen entre notas suaves y fuertes y alarga el sustain.")
                        if (fx.compressor) {
                            FxSlider("Cantidad", percent(fx.compressorAmount), fx.compressorAmount, 0f..1f) { v ->
                                onChange { it.copy(compressorAmount = v).custom() }
                            }
                        }
                    }

                    }

                    if (fx.kind == TrackEffects.KIND_GUITAR) {
                    FxCard {
                        Text("Pedal", style = MaterialTheme.typography.titleMedium)
                        Chips(pedalNames, fx.pedal) { type -> onChange { it.withPedal(type) } }
                        pedalNotes[fx.pedal]?.let { Note(it) }
                        if (fx.pedal != TrackEffects.PEDAL_OFF) {
                            FxSlider(if (fx.pedal == TrackEffects.PEDAL_SIX_BAND) "Profundidad" else "Saturación", percent(fx.pedalDrive), fx.pedalDrive, 0f..1f) { v ->
                                onChange { it.copy(pedalDrive = v).custom() }
                            }
                            FxSlider("Tono", toneLabel(fx.pedalTone), fx.pedalTone, 0f..1f) { v -> onChange { it.copy(pedalTone = v).custom() } }
                            FxSlider("Nivel", "%+.0f dB".format(-12f + 24f * fx.pedalLevel), fx.pedalLevel, 0f..1f) { v ->
                                onChange { it.copy(pedalLevel = v).custom() }
                            }
                        }
                    }

                    FxCard {
                        Text("Amplificador", style = MaterialTheme.typography.titleMedium)
                        Chips(ampNames, fx.amp) { type -> onChange { it.withAmp(type) } }
                        ampNotes[fx.amp]?.let { Note(it) }
                        if (fx.amp != TrackEffects.AMP_OFF) {
                            if (fx.amp != TrackEffects.AMP_JC120) {
                                FxSlider("Ganancia", percent(fx.ampGain), fx.ampGain, 0f..1f) { v -> onChange { it.copy(ampGain = v).custom() } }
                            }
                            FxSlider("Graves", knob(fx.ampBass), fx.ampBass, 0f..1f) { v -> onChange { it.copy(ampBass = v).custom() } }
                            FxSlider("Medios", knob(fx.ampMid), fx.ampMid, 0f..1f) { v -> onChange { it.copy(ampMid = v).custom() } }
                            FxSlider("Agudos", knob(fx.ampTreble), fx.ampTreble, 0f..1f) { v -> onChange { it.copy(ampTreble = v).custom() } }
                            FxSlider("Presencia", knob(fx.ampPresence), fx.ampPresence, 0f..1f) { v -> onChange { it.copy(ampPresence = v).custom() } }
                            FxSlider("Volumen", "%+.1f dB".format(fx.ampLevelDb), fx.ampLevelDb, -12f..12f) { v ->
                                onChange { it.copy(ampLevelDb = if (kotlin.math.abs(v) < 0.25f) 0f else v).custom() }
                            }
                        }
                    }
                    }

                    FxCard {
                        Text("Modulación", style = MaterialTheme.typography.titleMedium)
                        Chips(modNames, fx.modulation) { type -> onChange { it.withModulation(type) } }
                        when (fx.modulation) {
                            TrackEffects.MOD_CHORUS -> Note("Duplica la señal con un retraso que oscila. Da amplitud y brillo.")
                            TrackEffects.MOD_ENSEMBLE -> Note("Tres voces de chorus desfasadas; más denso y ancho que el chorus simple.")
                            TrackEffects.MOD_FLANGER -> Note("Barrido metálico por un retraso muy corto con realimentación.")
                            TrackEffects.MOD_PHASER -> Note("Filtros que se desplazan y crean un movimiento giratorio.")
                            TrackEffects.MOD_TREMOLO -> Note("Sube y baja el volumen de forma rítmica.")
                            TrackEffects.MOD_DOUBLE -> Note("Coloca una copia ligeramente desfasada a la derecha, como una segunda toma.")
                            TrackEffects.MOD_ROTARY -> Note("Altavoz giratorio Leslie: bocina y tambor girando con su propio efecto Doppler. Velocidad baja es coral; alta, trémolo.")
                        }
                        if (fx.modulation != TrackEffects.MOD_OFF) {
                            val rateLabel = if (fx.modulation == TrackEffects.MOD_DOUBLE) {
                                "${(12f + 25f * fx.modRate).roundToInt()} ms"
                            } else {
                                "%.2f Hz".format(fx.modRateHz())
                            }
                            FxSlider(if (fx.modulation == TrackEffects.MOD_DOUBLE) "Separación" else "Velocidad", rateLabel, fx.modRate, 0f..1f) { v ->
                                onChange { it.copy(modRate = v).custom() }
                            }
                            FxSlider(
                                if (fx.modulation == TrackEffects.MOD_DOUBLE) "Variación" else "Profundidad",
                                percent(fx.modDepth), fx.modDepth, 0f..1f
                            ) { v -> onChange { it.copy(modDepth = v).custom() } }
                            if (fx.modulation != TrackEffects.MOD_TREMOLO) {
                                FxSlider("Mezcla", percent(fx.modMix), fx.modMix, 0f..1f) { v -> onChange { it.copy(modMix = v).custom() } }
                            }
                        }
                    }

                    FxCard {
                        Text("Eco", style = MaterialTheme.typography.titleMedium)
                        Chips(delayNames, fx.delay) { type -> onChange { it.withDelay(type) } }
                        when (fx.delay) {
                            TrackEffects.DELAY_DIGITAL -> Note("Repeticiones limpias y definidas.")
                            TrackEffects.DELAY_TAPE -> Note("Repeticiones que se oscurecen y ondulan como una unidad de cinta.")
                            TrackEffects.DELAY_PING_PONG -> Note("Las repeticiones rebotan entre izquierda y derecha.")
                            TrackEffects.DELAY_REVERSE -> Note("Reproduce cada fragmento de atrás hacia delante, del largo del tiempo elegido. Con mezcla alta se acerca a una guitarra grabada al revés.")
                        }
                        if (fx.delay != TrackEffects.DELAY_OFF) {
                            Text("Tiempo · ${fx.delayMillis(bpm).roundToInt()} ms", style = MaterialTheme.typography.labelMedium)
                            Chips(syncNames, fx.delaySync) { sync ->
                                onChange {
                                    if (sync == TrackEffects.SYNC_FREE && it.delaySync != TrackEffects.SYNC_FREE) {
                                        it.copy(delaySync = sync, delayMs = it.delayMillis(bpm)).custom()
                                    } else {
                                        it.copy(delaySync = sync).custom()
                                    }
                                }
                            }
                            if (fx.delaySync == TrackEffects.SYNC_FREE) {
                                FxSlider("Milisegundos", "${fx.delayMs.roundToInt()} ms", fx.delayMs, 40f..1500f) { v ->
                                    onChange { it.copy(delayMs = v).custom() }
                                }
                            } else {
                                Note("Sigue el tempo del proyecto (${bpm.roundToInt()} BPM).")
                            }
                            FxSlider("Repeticiones", percent(fx.delayFeedback / 0.9f), fx.delayFeedback, 0f..0.9f) { v ->
                                onChange { it.copy(delayFeedback = v).custom() }
                            }
                            FxSlider("Mezcla", percent(fx.delayMix), fx.delayMix, 0f..1f) { v -> onChange { it.copy(delayMix = v).custom() } }
                        }
                    }

                    Note(
                        when (fx.kind) {
                            TrackEffects.KIND_VOCAL -> "Orden de la cadena: afinación automática, filtro de graves, ecualización de voz, control de eses, compresión, modulación y eco. La reverberación del proyecto se suma al final."
                            TrackEffects.KIND_VOICE -> "Orden de la cadena: reconocimiento de notas, instrumento, mezcla con la guitarra, modulación y eco. La reverberación del proyecto se suma al final."
                            TrackEffects.KIND_BASS -> "Orden de la cadena: bajo, puerta de ruido, compresor, saturación, amplificador de bajo, modulación y eco."
                            else -> "Orden de la cadena: guitarra, puerta de ruido, compresor, pedal, amplificador, modulación y eco. La reverberación del proyecto se suma al final."
                        }
                    )
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetNameDialog(
    title: String,
    initial: String,
    confirm: String,
    description: String?,
    conflict: (String) -> Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    val clashes = name.isNotBlank() && conflict(name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                description?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, singleLine = true, label = { Text("Nombre") })
                if (clashes) Text("Ya existe un ajuste con ese nombre; se reemplazará.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text(if (clashes && confirm == "Guardar") "Reemplazar" else confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun FxCard(content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(options: List<Pair<Int, String>>, selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            FilterChip(selected = selected == value, onClick = { onSelect(value) }, label = { Text(label) })
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun FxSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValue: (Float) -> Unit
) {
    Column {
        Row {
            Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            Text(valueLabel, style = MaterialTheme.typography.labelMedium)
        }
        StepSlider(value = value, onValueChange = onValue, valueRange = range)
    }
}

private fun percent(value: Float): String = "${(value * 100).roundToInt()} %"

private fun knob(value: Float): String = "%.1f".format(value * 10f)

private fun toneLabel(value: Float): String = when {
    value < 0.4f -> "Oscuro"
    value > 0.6f -> "Brillante"
    else -> "Neutro"
}
