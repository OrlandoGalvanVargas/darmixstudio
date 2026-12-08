package com.darmix.darmixstudio.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.darmix.darmixstudio.audio.EngineStatus
import com.darmix.darmixstudio.audio.ExportOptions
import com.darmix.darmixstudio.audio.NativeEngine
import com.darmix.darmixstudio.audio.Tuning
import com.darmix.darmixstudio.data.EqPreset
import com.darmix.darmixstudio.data.ProcessingInfo
import com.darmix.darmixstudio.data.ProcessingSettings
import com.darmix.darmixstudio.data.Project
import com.darmix.darmixstudio.data.ReferenceTone
import com.darmix.darmixstudio.data.TrackModel
import com.darmix.darmixstudio.ui.components.LevelMeter
import com.darmix.darmixstudio.ui.components.TimelineRuler
import com.darmix.darmixstudio.ui.components.TimelineView
import com.darmix.darmixstudio.ui.components.TrackWaveform
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(viewModel: StudioViewModel, onBack: () -> Unit) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val meters by viewModel.meters.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current

    val permissions = remember {
        buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(Manifest.permission.BLUETOOTH_CONNECT)
        }.toTypedArray()
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        viewModel.onPermissions(result[Manifest.permission.RECORD_AUDIO] == true)
    }
    LaunchedEffect(Unit) { launcher.launch(permissions) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshBatteryState() }

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    BackHandler(onBack = onBack)

    var showCalibrationIntro by rememberSaveable { mutableStateOf(false) }
    var showExport by rememberSaveable { mutableStateOf(false) }
    var deletingTrack by rememberSaveable { mutableStateOf<Int?>(null) }
    var renamingTrack by rememberSaveable { mutableStateOf<Int?>(null) }
    var viewStart by rememberSaveable { mutableLongStateOf(0L) }
    var viewLength by rememberSaveable { mutableLongStateOf(0L) }
    var follow by rememberSaveable { mutableStateOf(true) }
    var showTuner by rememberSaveable { mutableStateOf(false) }

    if (showTuner) {
        TunerScreen(viewModel, onBack = { showTuner = false })
        return
    }

    val project = ui.project

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(project?.name ?: "Proyecto") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Volver") } },
                actions = {
                    TextButton(
                        onClick = { showExport = true },
                        enabled = ui.engineReady && ui.recordingTrackId == null && (project?.tracks?.isNotEmpty() == true)
                    ) { Text("Exportar") }
                }
            )
        }
    ) { padding ->
        if (project == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (ui.loading) CircularProgressIndicator() else Text("No se encontró el proyecto")
            }
            return@Scaffold
        }
        val sampleRate = project.sampleRate
        val fullStart = project.startFrame
        val timelineLength = maxOf(project.endFrame, meters.position, ui.cursor, project.loopEnd, 20L * sampleRate) + 2L * sampleRate - fullStart
        val minimumView = sampleRate.toLong() / 2
        val effectiveLength = if (viewLength <= 0L) timelineLength else viewLength.coerceIn(minimumView, timelineLength)
        val effectiveStart = viewStart.coerceIn(fullStart, fullStart + timelineLength - effectiveLength)
        val view = TimelineView(effectiveStart, effectiveLength)
        val playing = meters.transport != NativeEngine.TRANSPORT_STOPPED
        LaunchedEffect(meters.position, playing, follow, effectiveLength) {
            if (follow && playing && effectiveLength < timelineLength) {
                val pos = meters.position
                if (pos > effectiveStart + effectiveLength * 9 / 10 || pos < effectiveStart) {
                    viewStart = pos - effectiveLength / 10
                    viewLength = effectiveLength
                }
            }
        }
        val setView: (TimelineView) -> Unit = { v ->
            val length = v.length.coerceIn(minimumView, timelineLength)
            viewLength = if (length >= timelineLength) 0L else length
            viewStart = v.start.coerceIn(fullStart, fullStart + timelineLength - length)
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ui.message?.let { message ->
                item {
                    SectionCard {
                        Text(message, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = viewModel::dismissMessage, modifier = Modifier.align(Alignment.End)) {
                            Text("Cerrar")
                        }
                    }
                }
            }
            if (ui.permissionDenied) {
                item {
                    SectionCard {
                        Text("Se necesita el permiso de micrófono para grabar.", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { launcher.launch(permissions) }) { Text("Conceder") }
                            OutlinedButton(onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                )
                            }) { Text("Ajustes") }
                        }
                    }
                }
            }
            item {
                TransportSection(
                    meters = meters,
                    sampleRate = sampleRate,
                    cursor = ui.cursor,
                    recordingTrackId = ui.recordingTrackId,
                    enabled = ui.engineReady && ui.calibration == CalibrationPhase.Idle,
                    onToStart = { viewModel.seek(0L) },
                    onBack5 = { viewModel.seekBy(-5.0) },
                    onForward5 = { viewModel.seekBy(5.0) },
                    onPlay = viewModel::togglePlay,
                    onRecord = viewModel::toggleRecord,
                    canUndo = ui.canUndo && ui.recordingTrackId == null,
                    canRedo = ui.canRedo && ui.recordingTrackId == null,
                    onUndo = viewModel::undo,
                    onRedo = viewModel::redo
                )
            }
            item {
                val tuning = Tuning.find(project.tuningId, project.customTuning)
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Afinador", style = MaterialTheme.typography.titleMedium)
                            Text("${tuning.name} · ${tuning.letters}", style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            onClick = { showTuner = true },
                            enabled = ui.engineReady && ui.recordingTrackId == null
                        ) { Text("Abrir") }
                    }
                }
            }
            item {
                TimelineSection(
                    project = project,
                    view = view,
                    playhead = meters.position,
                    follow = follow,
                    onFollow = { follow = !follow },
                    onSeek = viewModel::seek,
                    onViewChange = setView,
                    onFit = { viewLength = 0L; viewStart = fullStart },
                    onLoopEnabled = viewModel::setLoopEnabled,
                    onLoopStart = viewModel::setLoopStartHere,
                    onLoopEnd = viewModel::setLoopEndHere,
                    onSnap = viewModel::toggleSnap
                )
            }
            if (project.tracks.isEmpty()) {
                item {
                    SectionCard {
                        Text(
                            "Sin pistas todavía. Pulsa Grabar para capturar la primera; las siguientes se grabarán escuchando las anteriores.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            items(project.tracks, key = { it.id }) { track ->
                TrackSection(
                    track = track,
                    peaks = ui.peaks[track.id],
                    sampleRate = sampleRate,
                    view = view,
                    playhead = meters.position,
                    onSeek = viewModel::seek,
                    onGain = { viewModel.setTrackGain(track.id, it) },
                    onPan = { viewModel.setTrackPan(track.id, it) },
                    onMute = { viewModel.toggleMute(track.id) },
                    onSolo = { viewModel.toggleSolo(track.id) },
                    onNudge = { viewModel.nudgeTrack(track.id, it) },
                    onResetOffset = { viewModel.resetTrackOffset(track.id) },
                    onRename = { renamingTrack = track.id },
                    onAdoptOffset = { viewModel.adoptTrackOffset(track.id) },
                    processing = track.id in ui.processingTracks,
                    onProcessingEnabled = { viewModel.setProcessingEnabled(track.id, it) },
                    onProcessingChange = { transform -> viewModel.updateProcessing(track.id, transform) },
                    onSend = { viewModel.setTrackSend(track.id, it) },
                    reverbActive = project.reverbType != Project.REVERB_OFF,
                    onPreset = { viewModel.applyPreset(track.id, it) },
                    tone = ToneControls(
                        projectReference = project.referenceTone,
                        analyzing = ui.analyzingReference,
                        multipleTracks = project.tracks.size > 1,
                        onReference = { uri -> viewModel.chooseReference(track.id, uri) },
                        onApplyAll = { viewModel.applyToneToAll(track.id) }
                    ),
                    edit = EditControls(
                        onTrimStart = { viewModel.trimStartHere(track.id) },
                        onTrimEnd = { viewModel.trimEndHere(track.id) },
                        onClearTrim = { viewModel.clearTrim(track.id) },
                        onFadeIn = { viewModel.setFadeIn(track.id, it) },
                        onFadeOut = { viewModel.setFadeOut(track.id, it) },
                        onLoopTrack = { viewModel.loopTrack(track.id) },
                        onAutoTrim = { start, end -> viewModel.autoTrim(track.id, start, end) },
                        punchRange = if (project.hasLoop) project.loopStart to project.loopEnd else null,
                        punchEnabled = ui.engineReady && ui.recordingTrackId == null && meters.transport == NativeEngine.TRANSPORT_STOPPED,
                        onPunch = { viewModel.punchRecord(track.id) }
                    ),
                    onDelete = { deletingTrack = track.id }
                )
            }
            item {
                TempoSection(
                    project = project,
                    onToggleMetronome = viewModel::toggleMetronome,
                    onBpm = viewModel::setBpm,
                    onBeats = viewModel::setBeatsPerBar,
                    onCountIn = viewModel::setCountInBars,
                    onClickGain = viewModel::setMetronomeGain
                )
            }
            item {
                MixSection(
                    project = project,
                    onType = viewModel::setReverbType,
                    onAmount = viewModel::setReverbAmount
                )
            }
            item {
                RouteSection(
                    status = status,
                    ui = ui,
                    onCalibrate = { showCalibrationIntro = true },
                    onClearCalibration = viewModel::clearCalibration,
                    onAdjustRoute = viewModel::adjustRouteCalibration,
                    onSelectInput = viewModel::selectInput,
                    onBattery = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                            )
                        }
                    }
                )
            }
        }
    }

    if (showCalibrationIntro) {
        AlertDialog(
            onDismissRequest = { showCalibrationIntro = false },
            title = { Text("Calibrar sincronía") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (status.correctionEstimated) {
            Text(
                "La ruta cambió de modo (baja latencia, estándar o micrófono distinto), así que se usa la última calibración de esta salida. Calibra otra vez si quieres la máxima precisión en este modo.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (status.outputIsSpeaker) {
                        Text("Se reproducirán 4 clics de entrada y 16 clics por la bocina. Deja el teléfono quieto en un lugar silencioso: la app escuchará sus propios clics y medirá el desfase exacto de esta ruta.")
                    } else {
                        Text("Elige cómo medir el retraso de estos audífonos. En ambos modos suenan 4 clics de entrada y después 16 clics.")
                        Text("Audífono junto al micrófono (más preciso): sube el volumen, saca un audífono y pégalo al micrófono inferior del teléfono sin moverlo hasta que termine.", style = MaterialTheme.typography.bodySmall)
                        Text("Golpes con la guitarra: con los audífonos puestos, da un golpe seco sobre las cuerdas apagadas en cada uno de los 16 clics, cerca del micrófono.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                if (status.outputIsSpeaker) {
                    TextButton(onClick = {
                        showCalibrationIntro = false
                        viewModel.startCalibration()
                    }) { Text("Iniciar") }
                } else {
                    Column(horizontalAlignment = Alignment.End) {
                        TextButton(onClick = {
                            showCalibrationIntro = false
                            viewModel.startCalibration()
                        }) { Text("Audífono junto al micrófono") }
                        TextButton(onClick = {
                            showCalibrationIntro = false
                            viewModel.startCalibration()
                        }) { Text("Golpes con la guitarra") }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { showCalibrationIntro = false }) { Text("Cancelar") } }
        )
    }

    if (ui.calibration != CalibrationPhase.Idle) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(if (ui.calibration == CalibrationPhase.Running) "Calibrando" else "Analizando") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    val beat = (meters.position / (project?.sampleRate ?: 48000).toDouble() * 100.0 / 60.0)
                    val label = when {
                        ui.calibration == CalibrationPhase.Analyzing -> "Midiendo el desfase…"
                        meters.position < 0 -> "Entrada: escucha el tempo"
                        else -> "Golpe ${(beat.toInt() + 1).coerceIn(1, 16)} de 16"
                    }
                    Text(label, textAlign = TextAlign.Center)
                }
            },
            confirmButton = {
                if (ui.calibration == CalibrationPhase.Running) {
                    TextButton(onClick = viewModel::cancelCalibration) { Text("Cancelar") }
                }
            }
        )
    }

    if (showExport) {
        ExportDialog(
            loopAvailable = project?.hasLoop == true,
            onDismiss = { showExport = false },
            onExport = { options ->
                showExport = false
                viewModel.export(options)
            }
        )
    }

    when (val state = ui.export) {
        ExportState.Running -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Exportando") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("Mezclando, ajustando volumen y limitando picos…", textAlign = TextAlign.Center)
                }
            },
            confirmButton = {}
        )
        is ExportState.Done -> {
            val outcome = state.outcome
            AlertDialog(
                onDismissRequest = viewModel::dismissExport,
                title = { Text("Exportación lista") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Guardado en ${outcome.folder}")
                        Text("Duración ${formatTime((outcome.seconds * 48000).toLong(), 48000)}", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Sonoridad ${"%.1f".format(outcome.loudnessLufs)} LUFS · pico real ${"%.1f".format(outcome.truePeakDbtp)} dBTP",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (outcome.limiterDb < -0.5) {
                            Text("El limitador redujo picos hasta ${"%.1f".format(-outcome.limiterDb)} dB", style = MaterialTheme.typography.bodySmall)
                        }
                        if (outcome.others.isNotEmpty()) {
                            TextButton(onClick = { shareFiles(context, outcome.others.map { it.uri }) }) {
                                Text(if (outcome.others.any { it.stem }) "Compartir WAV y pistas" else "Compartir WAV")
                            }
                        }
                    }
                },
                confirmButton = {
                    val main = outcome.shareable
                    TextButton(
                        onClick = { main?.let { shareFiles(context, listOf(it.uri)) } },
                        enabled = main != null
                    ) { Text(if (main?.mime == "audio/mp4") "Compartir audio" else "Compartir") }
                },
                dismissButton = { TextButton(onClick = viewModel::dismissExport) { Text("Cerrar") } }
            )
        }
        is ExportState.Failed -> AlertDialog(
            onDismissRequest = viewModel::dismissExport,
            title = { Text("No se pudo exportar") },
            text = { Text(state.reason) },
            confirmButton = { TextButton(onClick = viewModel::dismissExport) { Text("Cerrar") } }
        )
        ExportState.Idle -> Unit
    }

    deletingTrack?.let { id ->
        val track = project?.tracks?.firstOrNull { it.id == id }
        AlertDialog(
            onDismissRequest = { deletingTrack = null },
            title = { Text("Eliminar pista") },
            text = { Text("Se eliminará \"${track?.name ?: ""}\" y su audio. Esta acción no se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteTrack(id)
                    deletingTrack = null
                }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { deletingTrack = null }) { Text("Cancelar") } }
        )
    }

    renamingTrack?.let { id ->
        val track = project?.tracks?.firstOrNull { it.id == id }
        var name by rememberSaveable(id) { mutableStateOf(track?.name ?: "") }
        AlertDialog(
            onDismissRequest = { renamingTrack = null },
            title = { Text("Nombre de la pista") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameTrack(id, name)
                    renamingTrack = null
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { renamingTrack = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun SectionCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier
            .widthIn(max = 760.dp)
            .fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun TransportSection(
    meters: Meters,
    sampleRate: Int,
    cursor: Long,
    recordingTrackId: Int?,
    enabled: Boolean,
    onToStart: () -> Unit,
    onBack5: () -> Unit,
    onForward5: () -> Unit,
    onPlay: () -> Unit,
    onRecord: () -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit
) {
    SectionCard {
        val recording = recordingTrackId != null
        val stateLabel = when {
            recording && meters.position < cursor -> "Cuenta previa"
            recording -> "Grabando pista $recordingTrackId"
            meters.transport == NativeEngine.TRANSPORT_PLAYING -> "Reproduciendo"
            else -> "Detenido"
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stateLabel, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = onUndo, enabled = canUndo) { Text("Deshacer") }
            TextButton(onClick = onRedo, enabled = canRedo) { Text("Rehacer") }
        }
        Text(
            formatTime(meters.position, sampleRate),
            style = MaterialTheme.typography.displaySmall,
            fontFamily = FontFamily.Monospace
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onToStart, enabled = enabled && !recording) { Text("Inicio") }
            OutlinedButton(onClick = onBack5, enabled = enabled && !recording) { Text("−5 s") }
            OutlinedButton(onClick = onForward5, enabled = enabled && !recording) { Text("+5 s") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onPlay,
                enabled = enabled,
                modifier = Modifier.weight(1f)
            ) {
                Text(if (meters.transport == NativeEngine.TRANSPORT_STOPPED && !recording) "Reproducir" else "Detener")
            }
            Button(
                onClick = onRecord,
                enabled = enabled && (recording || meters.transport == NativeEngine.TRANSPORT_STOPPED),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.weight(1f)
            ) {
                Text(if (recording) "Terminar toma" else "Grabar")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Entrada", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(64.dp))
            LevelMeter(meters.input, Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Salida", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(64.dp))
            LevelMeter(meters.output, Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrackSection(
    track: TrackModel,
    peaks: FloatArray?,
    sampleRate: Int,
    view: TimelineView,
    playhead: Long,
    onSeek: (Long) -> Unit,
    onGain: (Float) -> Unit,
    onPan: (Float) -> Unit,
    onMute: () -> Unit,
    onSolo: () -> Unit,
    onNudge: (Double) -> Unit,
    onResetOffset: () -> Unit,
    onRename: () -> Unit,
    onAdoptOffset: () -> Unit,
    processing: Boolean,
    onProcessingEnabled: (Boolean) -> Unit,
    onProcessingChange: ((ProcessingSettings) -> ProcessingSettings) -> Unit,
    onPreset: (EqPreset) -> Unit,
    tone: ToneControls,
    edit: EditControls,
    onSend: (Float) -> Unit,
    reverbActive: Boolean,
    onDelete: () -> Unit
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(track.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Inicia en ${formatTime(track.startFrame, sampleRate)} · dura ${formatTime(track.lengthFrames, sampleRate)}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            TextButton(onClick = onRename) { Text("Renombrar") }
        }
        TrackWaveform(
            peaks = peaks,
            trackStart = track.startFrame,
            trackLength = track.lengthFrames,
            view = view,
            playhead = playhead,
            active = !track.mute,
            clipStart = track.clipStart,
            clipEnd = track.clipEnd,
            fadeIn = track.fadeInFrames,
            fadeOut = track.fadeOutFrames,
            onSeek = onSeek
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = track.mute, onClick = onMute, label = { Text("Silenciar") })
            FilterChip(selected = track.solo, onClick = onSolo, label = { Text("Solo") })
        }
        Text("Volumen ${"%+.1f".format(track.gainDb)} dB", style = MaterialTheme.typography.labelMedium)
        Slider(value = track.gainDb, onValueChange = onGain, valueRange = -36f..12f)
        val panLabel = when {
            track.pan < -0.02f -> "Izquierda ${(-track.pan * 100).roundToInt()}%"
            track.pan > 0.02f -> "Derecha ${(track.pan * 100).roundToInt()}%"
            else -> "Centro"
        }
        Text("Paneo: $panLabel", style = MaterialTheme.typography.labelMedium)
        Slider(value = track.pan, onValueChange = onPan, valueRange = -1f..1f)
        if (reverbActive) {
            Text("Reverberación: ${(track.send * 100).roundToInt()} %", style = MaterialTheme.typography.labelMedium)
            Slider(value = track.send, onValueChange = onSend, valueRange = 0f..1f)
        }
        val manualMs = track.manualOffsetFrames * 1000.0 / sampleRate
        Text("Ajuste manual: ${"%+.1f".format(manualMs)} ms", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onNudge(-10.0) }, contentPadding = CompactPadding) { Text("−10 ms") }
            OutlinedButton(onClick = { onNudge(-1.0) }, contentPadding = CompactPadding) { Text("−1 ms") }
            OutlinedButton(onClick = { onNudge(1.0) }, contentPadding = CompactPadding) { Text("+1 ms") }
            OutlinedButton(onClick = { onNudge(10.0) }, contentPadding = CompactPadding) { Text("+10 ms") }
            TextButton(onClick = onResetOffset) { Text("Restablecer") }
        }
        if (track.manualOffsetFrames != 0L) {
            TextButton(onClick = onAdoptOffset) { Text("Usar este ajuste en futuras tomas") }
        }
        EditPanel(track = track, sampleRate = sampleRate, edit = edit)
        SoundPanel(
            trackId = track.id,
            settings = track.processing,
            info = track.processingInfo,
            processing = processing,
            onEnabled = onProcessingEnabled,
            onChange = onProcessingChange,
            onPreset = onPreset,
            tone = tone
        )
        TextButton(onClick = onDelete, modifier = Modifier.align(Alignment.End)) { Text("Eliminar pista") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TempoSection(
    project: Project,
    onToggleMetronome: () -> Unit,
    onBpm: (Float) -> Unit,
    onBeats: (Int) -> Unit,
    onCountIn: (Int) -> Unit,
    onClickGain: (Float) -> Unit
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Metrónomo", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Switch(checked = project.metronomeOn, onCheckedChange = { onToggleMetronome() })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
            OutlinedButton(onClick = { onBpm(project.bpm - 5f) }, contentPadding = CompactPadding) { Text("−5") }
            OutlinedButton(onClick = { onBpm(project.bpm - 1f) }, contentPadding = CompactPadding) { Text("−1") }
            Text(
                "${project.bpm.roundToInt()} BPM",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .padding(horizontal = 4.dp)
            )
            OutlinedButton(onClick = { onBpm(project.bpm + 1f) }, contentPadding = CompactPadding) { Text("+1") }
            OutlinedButton(onClick = { onBpm(project.bpm + 5f) }, contentPadding = CompactPadding) { Text("+5") }
        }
        Text("Compás", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(2, 3, 4, 6).forEach { beats ->
                FilterChip(selected = project.beatsPerBar == beats, onClick = { onBeats(beats) }, label = { Text("$beats/4") })
            }
        }
        Text("Cuenta previa al grabar", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Sin cuenta", 1 to "1 compás", 2 to "2 compases").forEach { (bars, label) ->
                FilterChip(selected = project.countInBars == bars, onClick = { onCountIn(bars) }, label = { Text(label) })
            }
        }
        Text("Volumen del clic", style = MaterialTheme.typography.labelMedium)
        Slider(value = project.metronomeGain, onValueChange = onClickGain, valueRange = 0f..1f)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RouteSection(
    status: EngineStatus,
    ui: StudioUiState,
    onCalibrate: () -> Unit,
    onClearCalibration: () -> Unit,
    onAdjustRoute: (Double) -> Unit,
    onSelectInput: (Int) -> Unit,
    onBattery: () -> Unit
) {
    SectionCard {
        Text("Audio", style = MaterialTheme.typography.titleMedium)
        InfoLine("Salida", status.outputName.ifEmpty { "—" })
        InfoLine("Entrada", status.inputName.ifEmpty { "—" })
        InfoLine("Captura", status.presetLabel.ifEmpty { "—" })
        val outMs = if (status.outputLatencyMs >= 0) "%.1f ms".format(status.outputLatencyMs) else "sin dato"
        val inMs = if (status.inputLatencyMs >= 0) "%.1f ms".format(status.inputLatencyMs) else "sin dato"
        InfoLine("Latencia reportada", "salida $outMs · entrada $inMs")
        val path = buildList {
            add(if (status.outputLowLatency) "baja latencia" else "latencia estándar")
            if (status.outputExclusive) add("exclusivo")
            if (status.outputMmap) add("MMAP")
            add("búfer ${status.bufferFrames} / ráfaga ${status.burstFrames}")
        }.joinToString(" · ")
        InfoLine("Ruta de salida", path)
        val calibration = status.correctionMs?.let {
            "ajuste ${"%+.1f".format(it)} ms" + if (status.correctionEstimated) " · tomado de esta misma salida en otro modo" else ""
        } ?: "sin calibrar"
        InfoLine("Calibración de esta ruta", calibration)

        if (status.outputIsSpeaker) {
            Text(
                "Estás escuchando por la bocina: el micrófono captará también las pistas anteriores. Para pistas totalmente aisladas usa audífonos.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
        if (status.inputIsCallMode) {
            Text(
                "El micrófono seleccionado es Bluetooth en modo llamada: la calidad es baja. Para la guitarra usa el micrófono del teléfono.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        if (!status.open && ui.engineReady) {
            Text("El audio se está reconectando…", style = MaterialTheme.typography.bodySmall)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onCalibrate,
                enabled = ui.engineReady && ui.recordingTrackId == null && !status.settling && ui.calibration == CalibrationPhase.Idle
            ) { Text("Calibrar") }
            if (status.correctionFrames != null) {
                OutlinedButton(
                    onClick = onClearCalibration,
                    enabled = !status.settling && ui.calibration == CalibrationPhase.Idle && ui.recordingTrackId == null
                ) { Text("Borrar calibración") }
            }
        }
        if (status.settling) {
            Text("Ajustando la salida de audio a ${status.outputName}…", style = MaterialTheme.typography.bodySmall)
        } else {
            Text(
                "Cada salida (bocina, audífonos con cable, Bluetooth) guarda su propia calibración. Borrar solo afecta a la salida actual: ${status.outputName}.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        Text("Ajuste manual de esta ruta", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onAdjustRoute(-10.0) }, contentPadding = CompactPadding) { Text("−10 ms") }
            OutlinedButton(onClick = { onAdjustRoute(-1.0) }, contentPadding = CompactPadding) { Text("−1 ms") }
            OutlinedButton(onClick = { onAdjustRoute(1.0) }, contentPadding = CompactPadding) { Text("+1 ms") }
            OutlinedButton(onClick = { onAdjustRoute(10.0) }, contentPadding = CompactPadding) { Text("+10 ms") }
        }
        Text(
            "Afecta a las próximas tomas con esta ruta. Las pistas ya grabadas se ajustan desde su propia tarjeta.",
            style = MaterialTheme.typography.bodySmall
        )

        var menuOpen by remember { mutableStateOf(false) }
        Box {
            val selected = if (ui.selectedInputId == 0) "Automático · ${status.inputName}"
            else ui.inputs.firstOrNull { it.id == ui.selectedInputId }?.label ?: "Automático · ${status.inputName}"
            OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Micrófono: $selected")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                ui.inputs.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            menuOpen = false
                            onSelectInput(option.id)
                        }
                    )
                }
            }
        }

        if (!ui.ignoringBatteryOptimizations) {
            Text(
                "El sistema puede cerrar la app en segundo plano durante una toma larga. Exclúyela de la optimización de batería.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(onClick = onBattery) { Text("Excluir de optimización de batería") }
        }
    }
}

private val CompactPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)

private fun shareFiles(context: android.content.Context, uris: List<Uri>) {
    if (uris.isEmpty()) return
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    }
    intent.type = "audio/*"
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(Intent.createChooser(intent, "Compartir")) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MixSection(project: Project, onType: (Int) -> Unit, onAmount: (Float) -> Unit) {
    SectionCard {
        Text("Mezcla", style = MaterialTheme.typography.titleMedium)
        Text("Reverberación", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Project.REVERB_OFF to "Sin reverberación",
                Project.REVERB_ROOM to "Cuarto",
                Project.REVERB_PLATE to "Plate",
                Project.REVERB_HALL to "Sala"
            ).forEach { (type, label) ->
                FilterChip(selected = project.reverbType == type, onClick = { onType(type) }, label = { Text(label) })
            }
        }
        if (project.reverbType != Project.REVERB_OFF) {
            LabeledSlider("Cantidad", "${(project.reverbAmount * 100).roundToInt()} %", project.reverbAmount, 0f..1.5f, onAmount)
            Text(
                "Cada pista decide cuánto envía con su control de reverberación. Cuarto da cercanía natural, Plate el brillo clásico de guitarra acústica y Sala más amplitud. Al cambiar de tipo, la cantidad vuelve a su valor recomendado: Cuarto 50 %, Plate 40 %, Sala 35 %.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExportDialog(loopAvailable: Boolean, onDismiss: () -> Unit, onExport: (ExportOptions) -> Unit) {
    var loopOnly by rememberSaveable { mutableStateOf(false) }
    var wav by rememberSaveable { mutableStateOf(true) }
    var aac by rememberSaveable { mutableStateOf(true) }
    var stems by rememberSaveable { mutableStateOf(false) }
    var target by rememberSaveable { mutableStateOf(-14f) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exportar") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OptionRow("WAV 24 bits", "Calidad de estudio, sin pérdida", wav) { wav = it }
                OptionRow("AAC 256 kbps (.m4a)", "Ligero, para compartir y escuchar", aac) { aac = it }
                OptionRow("Pistas separadas", "Un WAV por pista, alineadas", stems) { stems = it }
                if (loopAvailable) {
                    OptionRow("Solo la región del bucle", "Exporta únicamente la parte marcada", loopOnly) { loopOnly = it }
                }
                Spacer(Modifier.height(8.dp))
                Text("Volumen final", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(-14f to "Streaming −14 LUFS", -16f to "Apple Music −16 LUFS", 1f to "Sin ajustar").forEach { (value, label) ->
                        FilterChip(selected = target == value, onClick = { target = value }, label = { Text(label) })
                    }
                }
                Text("El pico real siempre se limita a −1 dBTP.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onExport(ExportOptions(wav = wav, aac = aac, stems = stems, targetLufs = target, loopOnly = loopOnly && loopAvailable)) },
                enabled = wav || aac || stems
            ) { Text("Exportar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun OptionRow(title: String, detail: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoundPanel(
    trackId: Int,
    settings: ProcessingSettings,
    info: ProcessingInfo?,
    processing: Boolean,
    onEnabled: (Boolean) -> Unit,
    onChange: ((ProcessingSettings) -> ProcessingSettings) -> Unit,
    onPreset: (EqPreset) -> Unit,
    tone: ToneControls
) {
    var expanded by rememberSaveable(trackId) { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) tone.onReference(uri)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Limpieza y ecualización", style = MaterialTheme.typography.titleSmall)
            val detail = when {
                processing -> "Procesando…"
                !settings.enabled -> "Escuchando la toma original"
                info != null -> "Ruido de fondo ${"%.0f".format(info.noiseBeforeDb)} → ${"%.0f".format(info.noiseAfterDb)} dB" +
                        if (info.profileFromPreroll) " · perfil de la cuenta previa" else " · perfil automático"
                else -> "Pendiente de procesar"
            }
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        if (processing) {
            CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp).height(20.dp).width(20.dp), strokeWidth = 2.dp)
        }
        Switch(checked = settings.enabled, onCheckedChange = onEnabled)
    }
    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Ocultar ajustes de sonido" else "Ajustes de sonido") }
    if (!expanded) return

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Reducción de ruido", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Switch(checked = settings.noiseReduction, onCheckedChange = { value -> onChange { it.copy(noiseReduction = value) } })
    }
    if (settings.noiseReduction) {
        Text("Tipo de ruido", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                ProcessingSettings.NOISE_AUTO to "Automático",
                ProcessingSettings.NOISE_CONSTANT to "Constante",
                ProcessingSettings.NOISE_VARIABLE to "Variable"
            ).forEach { (mode, label) ->
                FilterChip(
                    selected = settings.noiseMode == mode,
                    onClick = { onChange { it.copy(noiseMode = mode) } },
                    label = { Text(label) }
                )
            }
        }
        if (settings.noiseMode == ProcessingSettings.NOISE_AUTO && info != null) {
            Text(
                if (info.adaptiveNoise) "Detectado: ruido que cambia durante la toma" else "Detectado: ruido constante",
                style = MaterialTheme.typography.bodySmall
            )
        }
        LabeledSlider("Intensidad", "%.0f dB".format(settings.noiseAmountDb), settings.noiseAmountDb, 0f..30f) { value ->
            onChange { it.copy(noiseAmountDb = value) }
        }
        LabeledSlider("Sensibilidad", "%.1f".format(settings.noiseSensitivityDb), settings.noiseSensitivityDb, 0f..12f) { value ->
            onChange { it.copy(noiseSensitivityDb = value) }
        }
    }
    LabeledSlider(
        "Filtro de graves",
        if (settings.highPassHz < 10f) "Apagado" else "%.0f Hz".format(settings.highPassHz),
        settings.highPassHz,
        0f..200f
    ) { value -> onChange { it.copy(highPassHz = if (value < 10f) 0f else value) } }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Ecualización inteligente", style = MaterialTheme.typography.labelLarge)
            Text(
                "Compara el tono de la toma con una referencia y corrige el balance",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Switch(
            checked = settings.matchAmount > 0.01f,
            onCheckedChange = { on -> onChange { it.copy(matchAmount = if (on) ProcessingSettings.DEFAULT_MATCH else 0f) } }
        )
    }
    if (settings.matchAmount > 0.01f) {
        Text("Referencia", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = settings.matchReference == null,
                onClick = { onChange { it.copy(matchReference = null) } },
                label = { Text("Guitarra de estudio") }
            )
            val reference = settings.matchReference ?: tone.projectReference
            if (reference != null) {
                FilterChip(
                    selected = settings.matchReference != null,
                    onClick = { onChange { it.copy(matchReference = reference) } },
                    label = { Text(reference.name) }
                )
            }
            FilterChip(
                selected = false,
                enabled = !tone.analyzing,
                onClick = { picker.launch(arrayOf("audio/*")) },
                label = { Text(if (tone.analyzing) "Analizando…" else "Elegir audio…") }
            )
        }
        LabeledSlider("Intensidad", "%.0f %%".format(settings.matchAmount * 100f), settings.matchAmount, 0.1f..1f) { value ->
            onChange { it.copy(matchAmount = value) }
        }
        if (info != null && info.matchApplied && settings.enabled) {
            Text(
                "Corrección aplicada: hasta ${"%+.1f".format(info.matchBoostDb)} dB y ${"%+.1f".format(info.matchCutDb)} dB",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Reducir eco del cuarto", style = MaterialTheme.typography.labelLarge)
            Text(
                "Acorta la reverberación de la habitación sin recortar el sustain de las notas",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Switch(
            checked = settings.dereverbAmount > 0.01f,
            onCheckedChange = { on -> onChange { it.copy(dereverbAmount = if (on) ProcessingSettings.DEFAULT_DEREVERB else 0f) } }
        )
    }
    if (settings.dereverbAmount > 0.01f) {
        LabeledSlider("Cantidad", "%.0f %%".format(settings.dereverbAmount * 100f), settings.dereverbAmount, 0.1f..1f) { value ->
            onChange { it.copy(dereverbAmount = value) }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Silenciar pausas", style = MaterialTheme.typography.labelLarge)
            Text(
                "Baja el ruido de fondo en los momentos sin tocar, sin cortar el final de las notas",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Switch(
            checked = settings.silenceDb > 0.5f,
            onCheckedChange = { on -> onChange { it.copy(silenceDb = if (on) ProcessingSettings.DEFAULT_SILENCE else 0f) } }
        )
    }
    if (settings.silenceDb > 0.5f) {
        LabeledSlider("Reducción en pausas", "%.0f dB".format(settings.silenceDb), settings.silenceDb, 6f..36f) { value ->
            onChange { it.copy(silenceDb = value) }
        }
    }
    if (tone.multipleTracks) {
        TextButton(onClick = tone.onApplyAll) { Text("Usar este tono en todas las pistas") }
    }

    Text("Ecualización", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EqPreset.entries.forEach { preset ->
            FilterChip(
                selected = settings.preset == preset.id,
                onClick = { onPreset(preset) },
                label = { Text(preset.label) }
            )
        }
        if (settings.preset == EqPreset.CUSTOM) {
            FilterChip(selected = true, onClick = {}, label = { Text("Personalizado") })
        }
    }
    EqSlider("Graves · 100 Hz", settings.eqLowDb) { v -> onChange { it.copy(eqLowDb = v, preset = EqPreset.CUSTOM) } }
    EqSlider("Cuerpo · 250 Hz", settings.eqMudDb) { v -> onChange { it.copy(eqMudDb = v, preset = EqPreset.CUSTOM) } }
    EqSlider("Caja · 500 Hz", settings.eqBoxDb) { v -> onChange { it.copy(eqBoxDb = v, preset = EqPreset.CUSTOM) } }
    EqSlider("Ataque · 3 kHz", settings.eqAttackDb) { v -> onChange { it.copy(eqAttackDb = v, preset = EqPreset.CUSTOM) } }
    EqSlider("Brillo · 8 kHz", settings.eqAirDb) { v -> onChange { it.copy(eqAirDb = v, preset = EqPreset.CUSTOM) } }

    LabeledSlider("Compresión", "%.0f %%".format(settings.compression * 100f), settings.compression, 0f..1f) { value ->
        onChange { it.copy(compression = value) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Normalizar volumen", style = MaterialTheme.typography.labelLarge)
            val gain = info?.gainDb
            if (gain != null && settings.normalize && info.loudnessLufs > -100f) {
                Text(
                    "Nivel de trabajo ${"%.0f".format(info.loudnessLufs)} LUFS · ganancia ${"%+.1f".format(gain)} dB",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Switch(checked = settings.normalize, onCheckedChange = { value -> onChange { it.copy(normalize = value) } })
    }
    TextButton(onClick = { onChange { ProcessingSettings(enabled = true) } }) { Text("Restablecer sonido") }
}

private class EditControls(
    val onTrimStart: () -> Unit,
    val onTrimEnd: () -> Unit,
    val onClearTrim: () -> Unit,
    val onFadeIn: (Float) -> Unit,
    val onFadeOut: (Float) -> Unit,
    val onLoopTrack: () -> Unit,
    val onAutoTrim: (Boolean, Boolean) -> Unit,
    val punchRange: Pair<Long, Long>?,
    val punchEnabled: Boolean,
    val onPunch: () -> Unit
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimelineSection(
    project: Project,
    view: TimelineView,
    playhead: Long,
    follow: Boolean,
    onFollow: () -> Unit,
    onSeek: (Long) -> Unit,
    onViewChange: (TimelineView) -> Unit,
    onFit: () -> Unit,
    onLoopEnabled: (Boolean) -> Unit,
    onLoopStart: () -> Unit,
    onLoopEnd: () -> Unit,
    onSnap: () -> Unit
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Línea de tiempo", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(
                "${formatTime(view.start, project.sampleRate)} – ${formatTime(view.end, project.sampleRate)}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace
            )
        }
        TimelineRuler(
            view = view,
            sampleRate = project.sampleRate,
            beatFrames = project.beatFrames,
            beatsPerBar = project.beatsPerBar,
            playhead = playhead,
            loopActive = project.loopEnabled && project.hasLoop,
            loopStart = project.loopStart,
            loopEnd = project.loopEnd,
            onSeek = onSeek,
            onViewChange = onViewChange
        )
        Text(
            "Toca para mover el cursor. Pellizca para acercar y arrastra para desplazarte.",
            style = MaterialTheme.typography.bodySmall
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onViewChange(TimelineView(view.start + view.length / 4, view.length / 2)) },
                contentPadding = CompactPadding
            ) { Text("Acercar") }
            OutlinedButton(
                onClick = { onViewChange(TimelineView(view.start - view.length / 2, view.length * 2)) },
                contentPadding = CompactPadding
            ) { Text("Alejar") }
            OutlinedButton(onClick = onFit, contentPadding = CompactPadding) { Text("Ver todo") }
            FilterChip(selected = follow, onClick = onFollow, label = { Text("Seguir reproducción") })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Bucle", style = MaterialTheme.typography.labelLarge)
                val detail = if (project.hasLoop) {
                    val bars = (project.loopEnd - project.loopStart) / project.barFrames
                    "${formatTime(project.loopStart, project.sampleRate)} – ${formatTime(project.loopEnd, project.sampleRate)} · ${"%.1f".format(bars)} compases"
                } else {
                    "Repite una sección mientras ensayas o revisas la mezcla"
                }
                Text(detail, style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = project.loopEnabled && project.hasLoop, onCheckedChange = onLoopEnabled)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onLoopStart, contentPadding = CompactPadding) { Text("Inicio del bucle aquí") }
            OutlinedButton(onClick = onLoopEnd, contentPadding = CompactPadding) { Text("Fin del bucle aquí") }
            FilterChip(selected = project.snapToGrid, onClick = onSnap, label = { Text("Ajustar a tiempos") })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditPanel(track: TrackModel, sampleRate: Int, edit: EditControls) {
    var expanded by rememberSaveable(track.id) { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Ocultar recorte y fundidos" else "Recorte y fundidos") }
    if (!expanded) return
    val range = "${formatTime(track.visibleStart, sampleRate)} – ${formatTime(track.visibleEnd, sampleRate)}"
    Text(
        if (track.trimmed) "Se escucha de $range" else "Toma completa: $range",
        style = MaterialTheme.typography.bodySmall
    )
    Text("Recorte automático", style = MaterialTheme.typography.labelLarge)
    Text(
        "Detecta dónde empieza la primera nota y dónde termina de sonar la última, y quita el silencio o ruido de antes y después. Cada botón se aplica al momento; el resultado se ve arriba en «Se escucha de…» y en la forma de onda.",
        style = MaterialTheme.typography.bodySmall
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { edit.onAutoTrim(true, true) }, contentPadding = CompactPadding) { Text("Inicio y final") }
        OutlinedButton(onClick = { edit.onAutoTrim(true, false) }, contentPadding = CompactPadding) { Text("Solo inicio") }
        OutlinedButton(onClick = { edit.onAutoTrim(false, true) }, contentPadding = CompactPadding) { Text("Solo final") }
    }
    Text("Recorte manual", style = MaterialTheme.typography.labelLarge)
    Text(
        "Usa la posición del cursor rojo, no el bucle: toca la línea de tiempo donde quieres cortar y presiona el botón. La toma original no se modifica.",
        style = MaterialTheme.typography.bodySmall
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = edit.onTrimStart, contentPadding = CompactPadding) { Text("Recortar inicio aquí") }
        OutlinedButton(onClick = edit.onTrimEnd, contentPadding = CompactPadding) { Text("Recortar final aquí") }
        if (track.trimmed) TextButton(onClick = edit.onClearTrim) { Text("Quitar recorte") }
        TextButton(onClick = edit.onLoopTrack) { Text("Repetir esta pista") }
    }
    Text("Regrabar una sección", style = MaterialTheme.typography.labelLarge)
    val punch = edit.punchRange
    Text(
        if (punch != null) {
            "Reemplaza solo ${formatTime(punch.first, sampleRate)} – ${formatTime(punch.second, sampleRate)} (la región del bucle). " +
                "La grabación arranca dos compases antes para que entres a tiempo, escuchas la pista hasta el punto de entrada y se detiene sola al terminar la sección."
        } else {
            "Marca la sección con el bucle en la línea de tiempo para regrabar solo esa parte de la pista."
        },
        style = MaterialTheme.typography.bodySmall
    )
    OutlinedButton(onClick = edit.onPunch, enabled = punch != null && edit.punchEnabled) { Text("Regrabar sección") }
    val fadeInMs = track.fadeInFrames * 1000f / sampleRate
    val fadeOutMs = track.fadeOutFrames * 1000f / sampleRate
    LabeledSlider("Fundido de entrada", "%.0f ms".format(fadeInMs), fadeInMs, 0f..3000f) { edit.onFadeIn(snapFade(it)) }
    LabeledSlider("Fundido de salida", "%.0f ms".format(fadeOutMs), fadeOutMs, 0f..3000f) { edit.onFadeOut(snapFade(it)) }
}

private fun snapFade(value: Float): Float = if (value < 10f) 0f else (value / 10f).roundToInt() * 10f

private class ToneControls(
    val projectReference: ReferenceTone?,
    val analyzing: Boolean,
    val multipleTracks: Boolean,
    val onReference: (Uri) -> Unit,
    val onApplyAll: () -> Unit
)

@Composable
private fun EqSlider(label: String, value: Float, onValue: (Float) -> Unit) {
    LabeledSlider(label, "%+.1f dB".format(value), value, -12f..12f) { v ->
        onValue(if (kotlin.math.abs(v) < 0.25f) 0f else v)
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValue: (Float) -> Unit
) {
    Row {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
        Text(valueLabel, style = MaterialTheme.typography.labelMedium)
    }
    Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onValue, valueRange = range)
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(150.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
    }
}
