package com.darmix.darmixstudio.ui

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.Surface
import androidx.compose.material3.IconButton
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.darmix.darmixstudio.audio.EngineStatus
import com.darmix.darmixstudio.audio.ExportOptions
import com.darmix.darmixstudio.audio.NativeEngine
import com.darmix.darmixstudio.data.Drums
import com.darmix.darmixstudio.data.EqPreset
import com.darmix.darmixstudio.data.ProcessingInfo
import com.darmix.darmixstudio.data.ProcessingSettings
import com.darmix.darmixstudio.data.Project
import com.darmix.darmixstudio.data.ReferenceTone
import com.darmix.darmixstudio.data.TrackModel
import com.darmix.darmixstudio.ui.components.LevelMeter
import com.darmix.darmixstudio.ui.components.StepSlider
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
    val presets by viewModel.presets.collectAsStateWithLifecycle()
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
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshBatteryState()
        if (viewModel.ui.value.permissionDenied &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) {
            viewModel.onPermissions(true)
        }
    }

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
    var menuOpen by remember { mutableStateOf(false) }
    var panel by rememberSaveable { mutableStateOf<String?>(null) }
    var effectsTrack by rememberSaveable { mutableStateOf<Int?>(null) }
    var drumsEditor by rememberSaveable { mutableStateOf<Int?>(null) }
    val songPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importSong(uri)
    }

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
                    val busy = ui.recordingTrackId != null
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Text("⋮", style = MaterialTheme.typography.titleLarge) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Exportar") },
                                enabled = ui.engineReady && !busy && (project?.tracks?.isNotEmpty() == true),
                                onClick = {
                                    menuOpen = false
                                    showExport = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Agregar música de fondo") },
                                enabled = project != null && !busy && ui.songImport == null,
                                onClick = {
                                    menuOpen = false
                                    songPicker.launch(arrayOf("audio/*"))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Agregar batería") },
                                enabled = project != null && !busy && !ui.drumsBusy,
                                onClick = {
                                    menuOpen = false
                                    drumsEditor = 0
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Afinador") },
                                enabled = ui.engineReady && !busy,
                                onClick = {
                                    menuOpen = false
                                    showTuner = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Metrónomo y tempo") },
                                enabled = project != null,
                                onClick = {
                                    menuOpen = false
                                    panel = PANEL_TEMPO
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Mezcla y reverberación") },
                                enabled = project != null,
                                onClick = {
                                    menuOpen = false
                                    panel = PANEL_MIX
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Audio y sincronía") },
                                enabled = project != null,
                                onClick = {
                                    menuOpen = false
                                    panel = PANEL_AUDIO
                                }
                            )
                        }
                    }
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
                    onLoopRange = viewModel::setLoopRange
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
                    onResetMix = { viewModel.resetTrackMix(track.id) },
                    onRename = { renamingTrack = track.id },
                    processing = track.id in ui.processingTracks,
                    onProcessingEnabled = { viewModel.setProcessingEnabled(track.id, it) },
                    onProcessingChange = { transform -> viewModel.updateProcessing(track.id, transform) },
                    onSend = { viewModel.setTrackSend(track.id, it) },
                    reverbActive = project.reverbType != Project.REVERB_OFF,
                    onPreset = { viewModel.applyPreset(track.id, it) },
                    tone = ToneControls(
                        projectReference = project.referenceTone,
                        analyzing = ui.analyzingReference,
                        onReference = { uri -> viewModel.chooseReference(track.id, uri) }
                    ),
                    edit = EditControls(
                        onTrimStart = { viewModel.trimStartHere(track.id) },
                        onTrimEnd = { viewModel.trimEndHere(track.id) },
                        onClearTrim = { viewModel.clearTrim(track.id) },
                        onFadeIn = { viewModel.setFadeIn(track.id, it) },
                        onFadeOut = { viewModel.setFadeOut(track.id, it) },
                        onLoopTrack = { viewModel.loopTrack(track.id) },
                        onAutoTrim = { start, end -> viewModel.autoTrim(track.id, start, end) },
                        punchRange = if (project.loopEnabled && project.hasLoop) project.loopStart to project.loopEnd else null,
                        punchEnabled = ui.engineReady && ui.recordingTrackId == null && meters.transport == NativeEngine.TRANSPORT_STOPPED,
                        onPunch = { viewModel.punchRecord(track.id) },
                        onRetake = { viewModel.retakeTrack(track.id) },
                        cursor = ui.cursor,
                        onRecordFromCursor = { viewModel.recordFromCursor(track.id) }
                    ),
                    effects = effectsSummary(track.effects, presets),
                    projectBpm = project.bpm,
                    onEditDrums = { drumsEditor = track.id },
                    onBackingTempo = { factor -> viewModel.applyBackingTempo(track.id, factor) },
                    onShiftBacking = { beats -> viewModel.shiftBacking(track.id, beats) },
                    preparingOctave = track.id in ui.preparingOctave && (track.effects.needsOctave || track.effects.needsBass || track.effects.needsVoice),
                    onEffects = { effectsTrack = track.id },
                    onDelete = { deletingTrack = track.id }
                )
            }
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = { songPicker.launch(arrayOf("audio/*")) },
                        enabled = ui.recordingTrackId == null && ui.songImport == null,
                        modifier = Modifier.weight(1f)
                    ) { Text("Música de fondo") }
                    OutlinedButton(
                        onClick = { drumsEditor = 0 },
                        enabled = ui.recordingTrackId == null && !ui.drumsBusy,
                        modifier = Modifier.weight(1f)
                    ) { Text("Batería") }
                }
            }
        }
    }

    val drumsProject = project
    val editorId = drumsEditor
    if (editorId != null && drumsProject != null) {
        val drumTrack = drumsProject.tracks.firstOrNull { it.id == editorId && it.drums != null }
        if (editorId != 0 && drumTrack == null) {
            LaunchedEffect(editorId) { drumsEditor = null }
        } else {
            DrumsDialog(
                project = drumsProject,
                cursor = ui.cursor,
                track = drumTrack,
                onSave = { part ->
                    drumsEditor = null
                    viewModel.saveDrums(drumTrack?.id, part)
                },
                onDismiss = {
                    viewModel.stopPreview()
                    drumsEditor = null
                },
                onPreview = viewModel::previewDrums,
                onStopPreview = viewModel::stopPreview
            )
        }
    }

    ui.songImport?.let { value ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Música de fondo") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("Importando la canción… ${(value * 100f).roundToInt()} %", textAlign = TextAlign.Center)
                }
            },
            confirmButton = {}
        )
    }

    if (ui.drumsBusy) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Batería") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("Generando la pista de batería…", textAlign = TextAlign.Center)
                }
            },
            confirmButton = {}
        )
    }

    val panelProject = project
    if (panel != null && panelProject != null) {
        PanelDialog(onDismiss = { panel = null }) {
            when (panel) {
                PANEL_TEMPO -> TempoSection(
                    project = panelProject,
                    onToggleMetronome = viewModel::toggleMetronome,
                    onBpm = viewModel::setBpm,
                    onBeats = viewModel::setBeatsPerBar,
                    onCountIn = viewModel::setCountInBars,
                    onClickGain = viewModel::setMetronomeGain
                )
                PANEL_MIX -> MixSection(
                    project = panelProject,
                    onType = viewModel::setReverbType,
                    onAmount = viewModel::setReverbAmount
                )
                PANEL_AUDIO -> RouteSection(
                    status = status,
                    ui = ui,
                    onCalibrate = {
                        panel = null
                        showCalibrationIntro = true
                    },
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

    val fxTrack = effectsTrack?.let { id -> project?.tracks?.firstOrNull { it.id == id } }
    LaunchedEffect(effectsTrack, fxTrack == null, project == null) {
        if (effectsTrack != null && fxTrack == null && project != null) effectsTrack = null
    }
    if (fxTrack != null && project != null) {
        EffectsDialog(
            track = fxTrack,
            bpm = project.bpm,
            sampleRate = project.sampleRate,
            position = meters.position,
            playing = meters.transport != NativeEngine.TRANSPORT_STOPPED,
            canPlay = ui.engineReady && ui.recordingTrackId == null && ui.calibration == CalibrationPhase.Idle,
            preparingOctave = fxTrack.id in ui.preparingOctave,
            voiceProgress = ui.voiceProgress[fxTrack.id],
            vocalKey = ui.vocalKeys[fxTrack.id],
            onPlay = viewModel::togglePlay,
            onChange = { transform -> viewModel.updateEffects(fxTrack.id, transform) },
            onStyle = { style -> viewModel.applyEffectStyle(fxTrack.id, style) },
            presets = presets,
            onSavePreset = { name -> viewModel.saveEffectsPreset(fxTrack.id, name) },
            onApplyPreset = { preset -> viewModel.applyEffectsPreset(fxTrack.id, preset) },
            onRenamePreset = { id, name -> viewModel.renameEffectsPreset(id, name) },
            onDeletePreset = { id -> viewModel.deleteEffectsPreset(id) },
            onDismiss = { effectsTrack = null }
        )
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

    if (showExport && project != null) {
        ExportDialog(
            project = project,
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

private const val PANEL_TEMPO = "tempo"
private const val PANEL_MIX = "mezcla"
private const val PANEL_AUDIO = "audio"

@Composable
private fun PanelDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 760.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 720.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                content()
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Cerrar") }
            }
        }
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
    onResetMix: () -> Unit,
    onRename: () -> Unit,
    processing: Boolean,
    onProcessingEnabled: (Boolean) -> Unit,
    onProcessingChange: ((ProcessingSettings) -> ProcessingSettings) -> Unit,
    onPreset: (EqPreset) -> Unit,
    tone: ToneControls,
    edit: EditControls,
    onSend: (Float) -> Unit,
    reverbActive: Boolean,
    effects: String,
    projectBpm: Float,
    onEditDrums: () -> Unit,
    onBackingTempo: (Double) -> Unit,
    onShiftBacking: (Int) -> Unit,
    preparingOctave: Boolean,
    onEffects: () -> Unit,
    onDelete: () -> Unit
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(track.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Inicia en ${formatTime(track.visibleStart, sampleRate)} · dura ${formatTime(track.visibleEnd - track.visibleStart, sampleRate)}",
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
            onSeek = onSeek,
            audioStart = track.audioStart
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = track.mute, onClick = onMute, label = { Text("Silenciar") })
            FilterChip(selected = track.solo, onClick = onSolo, label = { Text("Solo") })
        }
        Text("Volumen ${"%+.1f".format(track.gainDb)} dB", style = MaterialTheme.typography.labelMedium)
        StepSlider(value = track.gainDb, onValueChange = onGain, valueRange = -36f..12f, step = 1f)
        val panLabel = when {
            track.pan < -0.02f -> "Izquierda ${(-track.pan * 100).roundToInt()}%"
            track.pan > 0.02f -> "Derecha ${(track.pan * 100).roundToInt()}%"
            else -> "Centro"
        }
        Text("Paneo: $panLabel", style = MaterialTheme.typography.labelMedium)
        StepSlider(value = track.pan, onValueChange = onPan, valueRange = -1f..1f, step = 0.01f)
        if (reverbActive) {
            Text("Reverberación: ${(track.send * 100).roundToInt()} %", style = MaterialTheme.typography.labelMedium)
            StepSlider(value = track.send, onValueChange = onSend, valueRange = 0f..1f)
        }
        val drums = track.drums
        val backing = track.backing
        if (backing != null) {
            Text("Música de fondo", style = MaterialTheme.typography.titleSmall)
            Text(
                "Suena al reproducir y mientras grabas, en el mismo lugar de la línea de tiempo. Con la cuenta previa activada, la canción entra justo cuando termina la cuenta. Por defecto no se incluye al exportar.",
                style = MaterialTheme.typography.bodySmall
            )
            if (backing.bpm > 0.0) {
                Text("Tempo detectado: ${"%.1f".format(backing.bpm)} BPM", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onBackingTempo(1.0) }, contentPadding = CompactPadding) { Text("Usar en el metrónomo") }
                    OutlinedButton(onClick = { onBackingTempo(0.5) }, contentPadding = CompactPadding) { Text("Mitad · ${"%.1f".format(backing.bpm / 2.0)}") }
                    OutlinedButton(onClick = { onBackingTempo(2.0) }, contentPadding = CompactPadding) { Text("Doble · ${"%.1f".format(backing.bpm * 2.0)}") }
                }
                Text(
                    "Ajusta el metrónomo al tempo de la canción y la acomoda para que sus tiempos caigan en los del metrónomo. Si la canción se grabó sin metrónomo, su tempo puede variar un poco a lo largo de la pieza.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text("Posición de la canción", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onShiftBacking(-1) }, contentPadding = CompactPadding) { Text("−1 tiempo") }
                OutlinedButton(onClick = { onShiftBacking(1) }, contentPadding = CompactPadding) { Text("+1 tiempo") }
                OutlinedButton(onClick = { onNudge(-10.0) }, contentPadding = CompactPadding) { Text("−10 ms") }
                OutlinedButton(onClick = { onNudge(10.0) }, contentPadding = CompactPadding) { Text("+10 ms") }
            }
            EditPanel(track = track, sampleRate = sampleRate, edit = edit, recordable = false)
        } else if (drums != null) {
            TextButton(onClick = onResetMix) { Text("Restablecer volumen, paneo y reverberación") }
            EditPanel(track = track, sampleRate = sampleRate, edit = edit, recordable = false)
            val style = Drums.find(drums.style)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Batería", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${style?.name ?: "Ritmo"} · ${drums.bars} compases · ${drums.bpm.roundToInt()} BPM · desde el compás ${drums.startBar + 1}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (drums.sticks && drums.startBar > 0) {
                        Text(
                            if (drums.sticksInTake) "Cuenta con baquetas en el compás ${drums.startBar}; al grabar desde ahí, la toma incluye las baquetas."
                            else "Cuenta con baquetas en el compás ${drums.startBar}; al grabar desde ahí, la toma empieza cuando entra la batería.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                OutlinedButton(onClick = onEditDrums) { Text("Editar") }
            }
            if (kotlin.math.abs(drums.bpm - projectBpm) > 0.01f) {
                Text(
                    "El metrónomo está a ${projectBpm.roundToInt()} BPM y esta batería a ${drums.bpm.roundToInt()} BPM. Ábrela con Editar y elige el tempo del proyecto si quieres que coincidan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
        } else {
            val manualMs = track.manualOffsetFrames * 1000.0 / sampleRate
            Text("Ajuste manual: ${"%+.1f".format(manualMs)} ms", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onNudge(-10.0) }, contentPadding = CompactPadding) { Text("−10 ms") }
                OutlinedButton(onClick = { onNudge(-1.0) }, contentPadding = CompactPadding) { Text("−1 ms") }
                OutlinedButton(onClick = { onNudge(1.0) }, contentPadding = CompactPadding) { Text("+1 ms") }
                OutlinedButton(onClick = { onNudge(10.0) }, contentPadding = CompactPadding) { Text("+10 ms") }
                TextButton(onClick = onResetMix) { Text("Restablecer") }
            }
            Text(
                "Restablecer devuelve el volumen a 0 dB, el paneo al centro, la reverberación a 25 % y el ajuste manual a 0 ms.",
                style = MaterialTheme.typography.bodySmall
            )
            EditPanel(track = track, sampleRate = sampleRate, edit = edit)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Efectos", style = MaterialTheme.typography.titleSmall)
                    Text(if (preparingOctave) "Preparando el sonido…" else effects, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = onEffects) { Text("Abrir") }
            }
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
        }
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
    val drumsSetTempo = project.tracks.any { it.drums != null }
    val sticksCount = project.tracks.any { t -> t.drums?.let { Drums.leadFrames(it, project.sampleRate) > 0L } == true }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Metrónomo", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Switch(checked = project.metronomeOn, onCheckedChange = { onToggleMetronome() })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
            OutlinedButton(onClick = { onBpm(project.bpm - 5f) }, enabled = !drumsSetTempo, contentPadding = CompactPadding) { Text("−5") }
            OutlinedButton(onClick = { onBpm(project.bpm - 1f) }, enabled = !drumsSetTempo, contentPadding = CompactPadding) { Text("−1") }
            Text(
                "${project.bpm.roundToInt()} BPM",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .padding(horizontal = 4.dp)
            )
            OutlinedButton(onClick = { onBpm(project.bpm + 1f) }, enabled = !drumsSetTempo, contentPadding = CompactPadding) { Text("+1") }
            OutlinedButton(onClick = { onBpm(project.bpm + 5f) }, enabled = !drumsSetTempo, contentPadding = CompactPadding) { Text("+5") }
        }
        if (drumsSetTempo) {
            Text(
                "El tempo y el compás los marca la batería. Para cambiarlos usa Editar en su tarjeta; todas las baterías se ajustan juntas.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Text("Compás", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(2, 3, 4, 6).forEach { beats ->
                FilterChip(
                    selected = project.beatsPerBar == beats,
                    onClick = { onBeats(beats) },
                    enabled = !drumsSetTempo || project.beatsPerBar == beats,
                    label = { Text("$beats/4") }
                )
            }
        }
        Text("Cuenta previa al grabar", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Sin cuenta", 1 to "1 compás", 2 to "2 compases").forEach { (bars, label) ->
                FilterChip(
                    selected = project.countInBars == bars,
                    onClick = { onCountIn(bars) },
                    enabled = !sticksCount || bars == 0,
                    label = { Text(label) }
                )
            }
        }
        if (sticksCount) {
            Text(
                "La batería cuenta con baquetas antes de entrar, así que la cuenta del metrónomo queda apagada. Para usarla, desactiva la cuenta con baquetas en la batería.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Text("Volumen del clic", style = MaterialTheme.typography.labelMedium)
        StepSlider(value = project.metronomeGain, onValueChange = onClickGain, valueRange = 0f..1f)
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
            LabeledSlider("Cantidad", "${(project.reverbAmount * 100).roundToInt()} %", project.reverbAmount, 0f..1.5f, onValue = onAmount)
            Text(
                "Cada pista decide cuánto envía con su control de reverberación. Cuarto da cercanía natural, Plate el brillo clásico de guitarra acústica y Sala más amplitud. Al cambiar de tipo, la cantidad vuelve a su valor recomendado: Cuarto 50 %, Plate 40 %, Sala 35 %.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExportDialog(project: Project, onDismiss: () -> Unit, onExport: (ExportOptions) -> Unit) {
    val hasBacking = project.tracks.any { it.backing != null }
    var includeBacking by rememberSaveable { mutableStateOf(false) }
    val stemCandidates = project.tracks.filter { includeBacking || it.backing == null }
    val defaultStems = remember(project.tracks, includeBacking) {
        val audible = stemCandidates.filter { !it.mute }.map { it.id }
        (audible.ifEmpty { stemCandidates.map { it.id } }).toIntArray()
    }
    var wav by rememberSaveable { mutableStateOf(true) }
    var aac by rememberSaveable { mutableStateOf(true) }
    var stems by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(defaultStems) }
    var target by rememberSaveable { mutableStateOf(-14f) }
    val chosen = stemCandidates.map { it.id }.filter { it in selected }
    val loopOnly = project.loopEnabled && project.hasLoop
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exportar") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())
            ) {
                if (loopOnly) {
                    Text(
                        "El bucle está activado: se exportará solo ${formatTime(project.loopStart, project.sampleRate)} – ${formatTime(project.loopEnd, project.sampleRate)}. " +
                            "Desactívalo en la línea de tiempo para exportar la canción completa.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Spacer(Modifier.height(4.dp))
                }
                OptionRow("WAV 24 bits", "Calidad de estudio, sin pérdida", wav) { wav = it }
                OptionRow("AAC 256 kbps (.m4a)", "Ligero, para compartir y escuchar", aac) { aac = it }
                if (hasBacking) {
                    OptionRow("Incluir la música de fondo", "Si está apagado, la canción importada solo sirve de guía y no sale en la exportación", includeBacking) { on ->
                        includeBacking = on
                        selected = if (on) (selected.toList() + project.tracks.filter { it.backing != null && !it.mute }.map { it.id }).distinct().toIntArray()
                        else selected.filter { id -> project.tracks.none { it.id == id && it.backing != null } }.toIntArray()
                    }
                }
                OptionRow("Pistas separadas", "Un WAV por pista, alineadas", stems) { on ->
                    stems = on
                    if (on) selected = defaultStems
                }
                if (stems) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${chosen.size} de ${stemCandidates.size} pistas",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { selected = stemCandidates.map { it.id }.toIntArray() }) { Text("Todas") }
                        TextButton(onClick = { selected = IntArray(0) }) { Text("Ninguna") }
                    }
                    stemCandidates.forEach { track ->
                        val checked = track.id in selected
                        val toggle: (Boolean) -> Unit = { on ->
                            selected = if (on) (selected.toList() + track.id).distinct().toIntArray()
                            else selected.filter { it != track.id }.toIntArray()
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = checked, onCheckedChange = toggle)
                            Column(Modifier.weight(1f)) {
                                Text(track.name, style = MaterialTheme.typography.bodyMedium)
                                if (track.mute) Text("Silenciada en la mezcla", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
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
            val stemList = if (stems) chosen else emptyList()
            TextButton(
                onClick = {
                    onExport(
                        ExportOptions(
                            wav = wav,
                            aac = aac,
                            stems = stemList.isNotEmpty(),
                            targetLufs = target,
                            loopOnly = loopOnly,
                            stemIds = stemList,
                            includeBacking = includeBacking
                        )
                    )
                },
                enabled = wav || aac || stemList.isNotEmpty()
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
        Switch(
            checked = settings.noiseReduction,
            onCheckedChange = { value ->
                onChange {
                    if (value) {
                        val defaults = ProcessingSettings()
                        it.copy(
                            noiseReduction = true,
                            noiseMode = defaults.noiseMode,
                            noiseAmountDb = defaults.noiseAmountDb,
                            noiseSensitivityDb = defaults.noiseSensitivityDb
                        )
                    } else {
                        it.copy(noiseReduction = false)
                    }
                }
            }
        )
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
    ) { value ->
        onChange {
            val next = when {
                value >= 10f -> value
                it.highPassHz < 10f && value > it.highPassHz -> 10f
                else -> 0f
            }
            it.copy(highPassHz = next)
        }
    }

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
    val onPunch: () -> Unit,
    val onRetake: () -> Unit,
    val cursor: Long,
    val onRecordFromCursor: () -> Unit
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
    onLoopRange: (Long, Long) -> Unit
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
            onViewChange = onViewChange,
            onLoopChange = onLoopRange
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
        if (project.tracks.isNotEmpty()) {
            val loopOn = project.loopEnabled && project.hasLoop
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Bucle", style = MaterialTheme.typography.labelLarge)
                    val detail = if (loopOn) {
                        val bars = (project.loopEnd - project.loopStart) / project.barFrames
                        "${formatTime(project.loopStart, project.sampleRate)} – ${formatTime(project.loopEnd, project.sampleRate)} · ${"%.1f".format(bars)} compases. Arrastra los extremos azules para ajustarlo."
                    } else {
                        "Repite una sección mientras ensayas o revisas la mezcla"
                    }
                    Text(detail, style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = loopOn, onCheckedChange = onLoopEnabled)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditPanel(track: TrackModel, sampleRate: Int, edit: EditControls, recordable: Boolean = true) {
    var expanded by rememberSaveable(track.id) { mutableStateOf(false) }
    val title = if (recordable) "recorte, fundidos y regrabación" else "recorte y fundidos"
    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Ocultar $title" else title.replaceFirstChar { it.uppercase() }) }
    if (!expanded) return
    val range = "${formatTime(track.visibleStart, sampleRate)} – ${formatTime(track.visibleEnd, sampleRate)}"
    Text(
        if (track.trimmed) "Se escucha de $range" else "Toma completa: $range",
        style = MaterialTheme.typography.bodySmall
    )
    Text("Recorte automático", style = MaterialTheme.typography.labelLarge)
    Text(
        "Detecta dónde empieza la primera nota y dónde termina de sonar la última, y quita el silencio o ruido de antes y después. Cada botón se aplica al momento; el resultado se ve arriba, en el rango que se escucha, y en la forma de onda.",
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
    if (recordable) {
    Text("Regrabar una sección", style = MaterialTheme.typography.labelLarge)
    val punch = edit.punchRange
    Text(
        if (punch != null) {
            "Reemplaza solo ${formatTime(punch.first, sampleRate)} – ${formatTime(punch.second, sampleRate)}, la región del bucle. " +
                "Arranca dos compases antes para que entres a tiempo: la toma anterior se corta en seco al llegar a la sección y vuelve a sonar en cuanto termina. " +
                "Presiona detener cuando quieras terminar."
        } else {
            "Activa el bucle y arrastra sus extremos para marcar la sección que quieres regrabar."
        },
        style = MaterialTheme.typography.bodySmall
    )
    OutlinedButton(onClick = edit.onPunch, enabled = punch != null && edit.punchEnabled) { Text("Regrabar sección") }
    Text("Grabar desde el cursor", style = MaterialTheme.typography.labelLarge)
    Text(
        "Graba sobre esta pista a partir de ${formatTime(edit.cursor, sampleRate)}, la posición del cursor rojo. Sirve para regrabar desde ese punto o para seguir grabando después del final. " +
            "Lo anterior al cursor se conserva y lo que grabes reemplaza a la toma desde ahí hasta donde detengas.",
        style = MaterialTheme.typography.bodySmall
    )
    OutlinedButton(onClick = edit.onRecordFromCursor, enabled = edit.punchEnabled) { Text("Grabar desde aquí") }
    var confirmRetake by rememberSaveable(track.id) { mutableStateOf(false) }
    Text("Regrabar toda la pista", style = MaterialTheme.typography.labelLarge)
    Text(
        "Graba la pista de nuevo desde ${formatTime(track.retakeFrom, sampleRate)}, donde empezó la toma original, con la cuenta previa del proyecto. " +
            "La toma nueva reemplaza a la anterior y conserva el nombre, volumen, paneo, reverberación, fundidos, limpieza, ecualización y efectos.",
        style = MaterialTheme.typography.bodySmall
    )
    OutlinedButton(onClick = { confirmRetake = true }, enabled = edit.punchEnabled) { Text("Regrabar pista completa") }
    if (confirmRetake) {
        AlertDialog(
            onDismissRequest = { confirmRetake = false },
            title = { Text("Regrabar ${track.name}") },
            text = {
                Text(
                    "Mientras grabas, esta pista no se escucha; las demás sí. Presiona Terminar toma al acabar. " +
                        "Si no te convence el resultado, Deshacer recupera la toma anterior."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRetake = false
                    edit.onRetake()
                }) { Text("Grabar") }
            },
            dismissButton = { TextButton(onClick = { confirmRetake = false }) { Text("Cancelar") } }
        )
    }
    }
    val fadeInMs = track.fadeInFrames * 1000f / sampleRate
    val fadeOutMs = track.fadeOutFrames * 1000f / sampleRate
    LabeledSlider("Fundido de entrada", "%.0f ms".format(fadeInMs), fadeInMs, 0f..3000f, step = 10f) { edit.onFadeIn(snapFade(it)) }
    LabeledSlider("Fundido de salida", "%.0f ms".format(fadeOutMs), fadeOutMs, 0f..3000f, step = 10f) { edit.onFadeOut(snapFade(it)) }
}

private fun snapFade(value: Float): Float = if (value < 10f) 0f else (value / 10f).roundToInt() * 10f

private class ToneControls(
    val projectReference: ReferenceTone?,
    val analyzing: Boolean,
    val onReference: (Uri) -> Unit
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
    step: Float = com.darmix.darmixstudio.ui.components.defaultSliderStep(range),
    onValue: (Float) -> Unit
) {
    Row {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
        Text(valueLabel, style = MaterialTheme.typography.labelMedium)
    }
    StepSlider(value = value, onValueChange = onValue, valueRange = range, step = step)
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(150.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
    }
}
