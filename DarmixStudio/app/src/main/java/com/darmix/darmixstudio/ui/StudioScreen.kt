package com.darmix.darmixstudio.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.darmix.darmixstudio.R
import com.darmix.darmixstudio.audio.CalibrationAnalyzer
import com.darmix.darmixstudio.audio.EngineStatus
import com.darmix.darmixstudio.audio.ExportOptions
import com.darmix.darmixstudio.audio.ExportedFile
import com.darmix.darmixstudio.audio.NativeEngine
import com.darmix.darmixstudio.data.Drums
import com.darmix.darmixstudio.data.EqPreset
import com.darmix.darmixstudio.data.ProcessingInfo
import com.darmix.darmixstudio.data.ProcessingSettings
import com.darmix.darmixstudio.data.Project
import com.darmix.darmixstudio.data.ReferenceTone
import com.darmix.darmixstudio.data.TrackModel
import com.darmix.darmixstudio.ui.components.StepSlider
import com.darmix.darmixstudio.ui.components.TimelineView
import com.darmix.darmixstudio.ui.components.TrackSlider
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(viewModel: StudioViewModel, onBack: () -> Unit) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val metersState = viewModel.meters.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val presets by viewModel.presets.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current

    val permissionPrefs = remember { context.getSharedPreferences("permissions", Context.MODE_PRIVATE) }
    val activity = remember(context) { context.findActivity() }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val granted = result[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val blocked = !granted && activity?.let {
            !ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
        } == true && permissionPrefs.getBoolean(MIC_ASKED, false)
        permissionPrefs.edit().putBoolean(MIC_ASKED, true).apply()
        viewModel.onPermissions(granted, blocked)
    }
    val requestPermissions: () -> Unit = {
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                !permissionPrefs.getBoolean(NOTIFICATIONS_ASKED, false)
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
                permissionPrefs.edit().putBoolean(NOTIFICATIONS_ASKED, true).apply()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED &&
                !permissionPrefs.getBoolean(BLUETOOTH_ASKED, false) &&
                bluetoothAudioConnected(context)
            ) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
                permissionPrefs.edit().putBoolean(BLUETOOTH_ASKED, true).apply()
            }
        }
        micLauncher.launch(wanted.toTypedArray())
    }
    val openAppSettings: () -> Unit = {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
    val askMicrophone: () -> Unit = {
        if (viewModel.ui.value.permissionBlocked) openAppSettings() else requestPermissions()
    }
    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            viewModel.onPermissions(true)
            val extra = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                    !permissionPrefs.getBoolean(NOTIFICATIONS_ASKED, false)
                ) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                    permissionPrefs.edit().putBoolean(NOTIFICATIONS_ASKED, true).apply()
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED &&
                    !permissionPrefs.getBoolean(BLUETOOTH_ASKED, false) &&
                    bluetoothAudioConnected(context)
                ) {
                    add(Manifest.permission.BLUETOOTH_CONNECT)
                    permissionPrefs.edit().putBoolean(BLUETOOTH_ASKED, true).apply()
                }
            }
            if (extra.isNotEmpty()) micLauncher.launch(extra.toTypedArray())
        } else {
            requestPermissions()
        }
    }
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
    var calibrationMethod by rememberSaveable { mutableStateOf(CALIBRATION_EARPHONE) }
    var showExport by rememberSaveable { mutableStateOf(false) }
    var deletingTrack by rememberSaveable { mutableStateOf<Int?>(null) }
    var renamingTrack by rememberSaveable { mutableStateOf<Int?>(null) }
    var viewStart by rememberSaveable { mutableLongStateOf(0L) }
    var viewLength by rememberSaveable { mutableLongStateOf(0L) }
    var showTuner by rememberSaveable { mutableStateOf(false) }
    var panel by rememberSaveable { mutableStateOf<String?>(null) }
    var effectsTrack by rememberSaveable { mutableStateOf<Int?>(null) }
    var drumsEditor by rememberSaveable { mutableStateOf<Int?>(null) }
    var detailTrack by rememberSaveable { mutableStateOf<Int?>(null) }
    val songPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importSong(uri)
    }

    if (showTuner) {
        TunerScreen(viewModel, onBack = { showTuner = false })
        return
    }

    LightSystemBarIcons()

    val project = ui.project
    val sampleRate = project?.sampleRate ?: 48000
    val transport by remember { derivedStateOf { metersState.value.transport } }
    val stopped = transport == NativeEngine.TRANSPORT_STOPPED
    val busy = ui.recordingTrackId != null
    val idle = ui.calibration == CalibrationPhase.Idle

    val playExtent by remember(sampleRate) {
        derivedStateOf {
            val bucket = 10L * sampleRate
            (metersState.value.position.coerceAtLeast(0L) / bucket + 1L) * bucket
        }
    }
    val fullStart = project?.startFrame ?: 0L
    val timelineLength = maxOf(project?.endFrame ?: 0L, playExtent, ui.cursor, project?.loopEnd ?: 0L, 20L * sampleRate) + 2L * sampleRate - fullStart
    val minimumView = sampleRate.toLong() / 2
    val effectiveLength = if (viewLength <= 0L) timelineLength else viewLength.coerceIn(minimumView, timelineLength)
    val effectiveStart = viewStart.coerceIn(fullStart, fullStart + timelineLength - effectiveLength)
    val timelineView = TimelineView(effectiveStart, effectiveLength)
    val setView: (TimelineView) -> Unit = { v ->
        val length = v.length.coerceIn(minimumView, timelineLength)
        viewLength = if (length >= timelineLength) 0L else length
        viewStart = v.start.coerceIn(fullStart, fullStart + timelineLength - length)
    }
    val followWindow by rememberUpdatedState(Triple(effectiveStart, effectiveLength, timelineLength))
    LaunchedEffect(Unit) {
        snapshotFlow { metersState.value }.collect { m ->
            if (m.transport == NativeEngine.TRANSPORT_STOPPED) return@collect
            val (start, length, total) = followWindow
            if (length >= total) return@collect
            if (m.position > start + length * 9 / 10 || m.position < start) {
                viewStart = m.position - length / 10
                viewLength = length
            }
        }
    }

    val liveSamples = remember { mutableStateListOf<LiveSample>() }
    val takeFrom by rememberUpdatedState(ui.takeFrom)
    LaunchedEffect(ui.recordingTrackId, sampleRate) {
        liveSamples.clear()
        if (ui.recordingTrackId == null) return@LaunchedEffect
        val minStep = (sampleRate / 40).toLong().coerceAtLeast(1L)
        snapshotFlow { metersState.value }.collect { m ->
            if (m.transport == NativeEngine.TRANSPORT_RECORDING && m.position >= takeFrom) {
                val last = liveSamples.lastOrNull()
                if (last == null || m.position - last.frame >= minStep) liveSamples.add(LiveSample(m.position, m.input))
            }
        }
    }

    val detail = detailTrack?.let { id -> project?.tracks?.firstOrNull { it.id == id } }
    LaunchedEffect(detailTrack, detail == null, project == null, busy) {
        if (detailTrack != null && project != null && (detail == null || busy)) detailTrack = null
    }
    BackHandler(enabled = detail != null) { detailTrack = null }
    BackHandler(enabled = panel == PANEL_MIX || panel == PANEL_AUDIO || panel == PANEL_TEMPO) { panel = null }
    BackHandler(enabled = showCalibrationIntro && idle) { showCalibrationIntro = false }
    BackHandler(enabled = !idle) {}
    val exportState = ui.export
    var exportShared by remember(exportState is ExportState.Done) { mutableStateOf(false) }
    var confirmExportClose by remember { mutableStateOf(false) }
    var duplicatingTrack by rememberSaveable { mutableStateOf<Int?>(null) }
    val closeExport: () -> Unit = {
        val done = ui.export as? ExportState.Done
        if (done != null && done.savedTo == null && !exportShared && !done.saving) confirmExportClose = true
        else viewModel.dismissExport()
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.saveExport(uri)
    }
    BackHandler(enabled = showExport && exportState == ExportState.Idle) { showExport = false }
    BackHandler(enabled = exportState is ExportState.Running) {}
    BackHandler(enabled = exportState is ExportState.Done) { closeExport() }
    BackHandler(enabled = exportState is ExportState.Failed) { viewModel.dismissExport() }
    BackHandler(enabled = effectsTrack != null) { effectsTrack = null }
    BackHandler(enabled = drumsEditor != null) {
        viewModel.stopPreview()
        drumsEditor = null
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(St.Fondo)
    ) {
        CompositionLocalProvider(
            LocalContentColor provides St.Texto,
            LocalTextStyle provides LocalTextStyle.current.merge(TextStyle(fontFamily = DsSans))
        ) {
            if (project == null) {
                Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.Center) {
                    if (ui.loading) CircularProgressIndicator(color = St.Verde) else Text("No se encontró el proyecto", color = St.Tenue)
                }
            } else {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val tileCount = if (maxHeight < 520.dp) 0 else (((maxWidth - StudioInset * 2).value + 8f) / (76f + 8f)).toInt().coerceIn(0, 4)
                    val layout = transportLayout(maxWidth)
                    val loopOn = project.loopEnabled && project.hasLoop
                    val tiles = listOf(
                        TileEntry(R.drawable.st_fork, "Afinador", "Afinador", !busy && idle) {
                            if (ui.permissionDenied) {
                                askMicrophone()
                            } else {
                                showTuner = true
                            }
                        },
                        TileEntry(R.drawable.st_metronome, "Metrónomo", "Metrónomo y tempo", true) { panel = PANEL_TEMPO },
                        TileEntry(R.drawable.st_drum, "Batería", "Agregar batería", !busy && !ui.drumsBusy && idle) { drumsEditor = 0 },
                        TileEntry(R.drawable.st_note, "Canción", "Importar canción", !busy && ui.songImport == null && idle, R.drawable.st_song_add) {
                            runCatching { songPicker.launch(arrayOf("audio/*")) }
                                .onFailure { viewModel.showMessage("No hay una app de archivos disponible.") }
                        }
                    )
                    val menu = buildList {
                        tiles.drop(tileCount).forEach { add(MenuEntry(it.menuLabel, it.menuIcon, it.enabled, moved = true, onClick = it.onClick)) }
                        if (!layout.showStart) add(MenuEntry("Ir al inicio", R.drawable.st_start, !busy && idle, moved = true) { viewModel.seek(0L) })
                        if (!layout.showUndo) add(MenuEntry("Deshacer", R.drawable.st_undo, ui.canUndo && !busy, moved = true) { viewModel.undo() })
                        if (!layout.showRedo) add(MenuEntry("Rehacer", R.drawable.st_redo, ui.canRedo && !busy, moved = true) { viewModel.redo() })
                        if (project.tracks.isNotEmpty()) {
                            add(
                                MenuEntry(
                                    if (loopOn) "Quitar bucle" else "Activar bucle",
                                    if (loopOn) R.drawable.st_loop_off else R.drawable.st_loop,
                                    !busy
                                ) { viewModel.setLoopEnabled(!loopOn) }
                            )
                        }
                        add(MenuEntry("Mezcla y reverberación", R.drawable.st_mix, true) { panel = PANEL_MIX })
                        add(MenuEntry("Audio y sincronía", R.drawable.st_speaker, true) { panel = PANEL_AUDIO })
                        add(MenuEntry("Exportar", R.drawable.st_export, ui.engineReady && !busy && project.tracks.isNotEmpty()) { showExport = true })
                    }
                    val recordingId = ui.recordingTrackId
                    val live = recordingId?.let { id ->
                        LiveTake(id, project.tracks.none { it.id == id }, ui.takeFrom, liveSamples)
                    }
                    Column(
                        Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    ) {
                        StudioTopBar(name = project.name, recording = busy, onBack = onBack, menu = menu)
                        InfoBar(project)
                        QuickTiles(tiles.take(tileCount))
                        if (ui.permissionDenied) {
                            PermissionBanner(
                                blocked = ui.permissionBlocked,
                                onGrant = requestPermissions,
                                onSettings = openAppSettings
                            )
                        }
                        if (busy) {
                            RecordStatus(
                                meters = metersState,
                                takeFrom = ui.takeFrom,
                                countIn = ui.takeCountIn,
                                beatFrames = project.beatFrames,
                                inputName = status.inputName.ifEmpty { "Micrófono del teléfono" }
                            )
                        }
                        StudioTimeline(
                            project = project,
                            view = timelineView,
                            meters = metersState,
                            peaks = ui.peaks,
                            live = live,
                            onView = setView,
                            onFit = {
                                viewLength = 0L
                                viewStart = fullStart
                            },
                            onSeek = { frame -> if (!busy) viewModel.seek(frame) },
                            onLoopRange = { start, end -> if (!busy) viewModel.setLoopRange(start, end) },
                            onOpenTrack = { id -> if (!busy) detailTrack = id },
                            onDuplicateTrack = { id -> if (!busy) duplicatingTrack = id },
                            onMute = viewModel::toggleMute,
                            onSolo = viewModel::toggleSolo,
                            onMoveTrack = { id, delta -> if (!busy) viewModel.moveTrack(id, delta) },
                            onDrumsMoveBlocked = {
                                viewModel.showMessage("La batería se mueve por compases: usa Editar en sus opciones.")
                            },
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            empty = { EmptyStudio() }
                        )
                        StudioTransport(
                            meters = metersState,
                            sampleRate = sampleRate,
                            layout = layout,
                            recording = busy,
                            playEnabled = ui.engineReady && idle && !busy && (project.tracks.isNotEmpty() || !stopped),
                            recordEnabled = (ui.engineReady || ui.permissionDenied) && idle && stopped,
                            canUndo = ui.canUndo && !busy,
                            canRedo = ui.canRedo && !busy,
                            onStart = { viewModel.seek(0L) },
                            onPlay = viewModel::togglePlay,
                            onRecord = { if (ui.permissionDenied) askMicrophone() else viewModel.toggleRecord() },
                            onUndo = viewModel::undo,
                            onRedo = viewModel::redo
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = detail != null && project != null,
            enter = slideInVertically(animationSpec = tween(260)) { it },
            exit = ExitTransition.None
        ) {
            val track = detail
            if (track != null && project != null) {
                val trackIndex = project.tracks.indexOfFirst { it.id == track.id }
                MaterialTheme(colorScheme = studioColorScheme(), typography = MaterialTheme.typography) {
                    CompositionLocalProvider(
                        LocalContentColor provides St.Texto,
                        LocalTextStyle provides LocalTextStyle.current.merge(TextStyle(fontFamily = DsSans))
                    ) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .background(St.Fondo)
                                .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                        ) {
                            TrackSheetHeader(
                                track = track,
                                color = trackColor(trackIndex),
                                sampleRate = sampleRate,
                                onRename = { renamingTrack = track.id },
                                onClose = { detailTrack = null }
                            )
                            Box(Modifier.fillMaxWidth().height(1.dp).background(St.Divisor))
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .navigationBarsPadding()
                                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp)
                            ) {
                        TrackSheet(
                            track = track,
                            sampleRate = sampleRate,
                            onGain = { viewModel.setTrackGain(track.id, it) },
                            onPan = { viewModel.setTrackPan(track.id, it) },
                            onNudge = { viewModel.nudgeTrack(track.id, it) },
                            onResetLevels = { viewModel.resetTrackLevels(track.id) },
                            onResetSync = { viewModel.resetTrackSync(track.id) },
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
                                punchEnabled = ui.engineReady && !busy && stopped,
                                onPunch = {
                                    detailTrack = null
                                    viewModel.punchRecord(track.id)
                                },
                                onRetake = {
                                    detailTrack = null
                                    viewModel.retakeTrack(track.id)
                                },
                                cursor = ui.cursor,
                                onRecordFromCursor = {
                                    detailTrack = null
                                    viewModel.recordFromCursor(track.id)
                                }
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
                        }
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = panel == PANEL_MIX && project != null,
            enter = slideInVertically(animationSpec = tween(260)) { it },
            exit = ExitTransition.None
        ) {
            val mixProject = project
            if (mixProject != null) {
                StudioPage(title = "Mezcla y reverberación", onClose = { panel = null }) {
                    MixPage(
                        project = mixProject,
                        onType = viewModel::setReverbType,
                        onAmount = viewModel::setReverbAmount
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = panel == PANEL_TEMPO && project != null,
            enter = slideInVertically(animationSpec = tween(260)) { it },
            exit = ExitTransition.None
        ) {
            val tempoProject = project
            if (tempoProject != null) {
                StudioPage(title = "Metrónomo", onClose = { panel = null }) {
                    MetronomePage(
                        project = tempoProject,
                        onToggleMetronome = viewModel::toggleMetronome,
                        onBpm = viewModel::setBpm,
                        onBeats = viewModel::setBeatsPerBar,
                        onCountIn = viewModel::setCountInBars,
                        onClickGain = viewModel::setMetronomeGain
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = panel == PANEL_AUDIO && !showCalibrationIntro && idle,
            enter = slideInVertically(animationSpec = tween(260)) { it },
            exit = ExitTransition.None
        ) {
            StudioPage(title = "Audio y sincronía", onClose = { panel = null }) {
                AudioPage(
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
        AnimatedVisibility(
            visible = showCalibrationIntro && idle,
            enter = slideInVertically(animationSpec = tween(260)) { it },
            exit = ExitTransition.None
        ) {
            val canStart = ui.engineReady && ui.recordingTrackId == null && !status.settling
            StudioPage(
                title = "Calibrar sincronía",
                onClose = { showCalibrationIntro = false },
                footer = {
                    SheetButton(
                        "Iniciar calibración",
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        enabled = canStart,
                        accent = true,
                        onClick = {
                            showCalibrationIntro = false
                            viewModel.startCalibration()
                        }
                    )
                }
            ) {
                CalibrationIntro(status = status, method = calibrationMethod, onMethod = { calibrationMethod = it })
            }
        }
        if (!idle) {
            StudioPage(
                title = "Calibrando",
                onClose = null,
                footer = {
                    SheetButton(
                        "Cancelar",
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        enabled = ui.calibration == CalibrationPhase.Running,
                        onClick = viewModel::cancelCalibration
                    )
                }
            ) {
                CalibrationProgress(
                    phase = ui.calibration,
                    meters = metersState,
                    sampleRate = status.sampleRate,
                    hint = when {
                        status.outputIsSpeaker -> "Mantén el teléfono quieto y en silencio."
                        calibrationMethod == CALIBRATION_GUITAR -> "Da un golpe seco sobre las cuerdas apagadas en cada clic."
                        else -> "Mantén el audífono pegado al micrófono sin moverlo."
                    }
                )
            }
        }
        val exportProject = project
        AnimatedVisibility(
            visible = showExport && exportProject != null && exportState == ExportState.Idle,
            enter = slideInVertically(animationSpec = tween(260)) { it },
            exit = ExitTransition.None
        ) {
            if (exportProject != null) {
                ExportOptionsPage(
                    project = exportProject,
                    onClose = { showExport = false },
                    onExport = { options ->
                        showExport = false
                        viewModel.export(options)
                    }
                )
            }
        }
        when (exportState) {
            is ExportState.Running -> ExportProgressPage(
                progress = viewModel.exportProgress,
                cancelling = exportState.cancelling,
                onCancel = viewModel::cancelExport
            )
            is ExportState.Done -> ExportDonePage(
                state = exportState,
                sampleRate = project?.sampleRate ?: 48000,
                onClose = closeExport,
                onSave = {
                    runCatching { folderPicker.launch(viewModel.lastExportFolder) }
                        .onFailure { viewModel.showMessage("No hay una app de archivos disponible. Usa Compartir.") }
                },
                onShare = { files ->
                    exportShared = true
                    shareFiles(context, files.map { it.uri })
                }
            )
            is ExportState.Failed -> StudioPage(
                title = "No se pudo exportar",
                onClose = viewModel::dismissExport,
                footer = { SheetButton("Cerrar", Modifier.fillMaxWidth().heightIn(min = 50.dp), onClick = viewModel::dismissExport) }
            ) {
                StudioNotice(exportState.reason, St.RojoTexto)
            }
            ExportState.Idle -> Unit
        }
        val drumsProject = project
        val editorId = drumsEditor
        if (editorId != null && drumsProject != null) {
            val drumTrack = drumsProject.tracks.firstOrNull { it.id == editorId && it.drums != null }
            if (editorId != 0 && drumTrack == null) {
                LaunchedEffect(editorId) { drumsEditor = null }
            } else {
                LaunchedEffect(Unit) { viewModel.prepareDrums() }
                DrumsPage(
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
        val fxTrack = effectsTrack?.let { id -> project?.tracks?.firstOrNull { it.id == id } }
        LaunchedEffect(effectsTrack, fxTrack == null, project == null) {
            if (effectsTrack != null && fxTrack == null && project != null) effectsTrack = null
        }
        if (fxTrack != null && project != null) {
            EffectsPage(
                track = fxTrack,
                bpm = project.bpm,
                sampleRate = project.sampleRate,
                meters = metersState,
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
        duplicatingTrack?.let { id ->
            val source = project?.tracks?.firstOrNull { it.id == id }
            if (source == null) {
                LaunchedEffect(id) { duplicatingTrack = null }
            } else {
                StudioDialog(
                    title = "Duplicar pista",
                    onDismiss = { duplicatingTrack = null },
                    confirm = {
                        SheetButton("Duplicar", accent = true) {
                            duplicatingTrack = null
                            viewModel.duplicateTrack(id)
                        }
                    },
                    dismiss = { SheetButton("Cancelar") { duplicatingTrack = null } }
                ) {
                    Text(
                        buildAnnotatedString {
                            append("Se creará una copia de ")
                            withStyle(SpanStyle(color = St.Texto, fontWeight = FontWeight.SemiBold)) { append(source.name) }
                            append(" con su audio, recortes, efectos y mezcla, en la misma posición.")
                        },
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                }
            }
        }
        if (confirmExportClose) {
            StudioDialog(
                title = "¿Cerrar sin guardar?",
                onDismiss = { confirmExportClose = false },
                confirm = {
                    SheetButton("Cerrar sin guardar", danger = true) {
                        confirmExportClose = false
                        viewModel.dismissExport()
                    }
                },
                dismiss = { SheetButton("Seguir aquí") { confirmExportClose = false } }
            ) {
                Text("Los archivos exportados todavía no están en tu teléfono. Si cierras, tendrás que exportar de nuevo.")
            }
        }
        val message = ui.message
        var shownMessage by remember { mutableStateOf("") }
        LaunchedEffect(message) {
            if (message != null) {
                shownMessage = message
                delay(messageDuration(message))
                viewModel.dismissMessage()
            }
        }
        AnimatedVisibility(
            visible = message != null,
            enter = fadeIn(tween(160)) + slideInVertically(animationSpec = tween(220)) { it / 2 },
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 12.dp, end = 12.dp, bottom = 87.dp)
        ) {
            StudioMessage(text = message ?: shownMessage, onClose = viewModel::dismissMessage)
        }
    }

    ui.songImport?.let { value ->
        StudioProgressDialog("Música de fondo", "Importando la canción… ${(value * 100f).roundToInt()} %", value)
    }

    if (ui.drumsBusy) {
        StudioProgressDialog("Batería", "Generando la pista de batería…", null)
    }

    deletingTrack?.let { id ->
        val track = project?.tracks?.firstOrNull { it.id == id }
        StudioDialog(
            title = "Eliminar pista",
            onDismiss = { deletingTrack = null },
            confirm = {
                SheetButton("Eliminar", danger = true) {
                    viewModel.deleteTrack(id)
                    deletingTrack = null
                }
            },
            dismiss = { SheetButton("Cancelar") { deletingTrack = null } }
        ) {
            Text(
                buildAnnotatedString {
                    append("Se eliminará ")
                    withStyle(SpanStyle(color = St.Texto, fontWeight = FontWeight.SemiBold)) { append(track?.name ?: "la pista") }
                    append(" y su audio. Esta acción no se puede deshacer.")
                },
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }
    }

    renamingTrack?.let { id ->
        val track = project?.tracks?.firstOrNull { it.id == id }
        var name by rememberSaveable(id) { mutableStateOf(track?.name ?: "") }
        StudioDialog(
            title = "Nombre de la pista",
            onDismiss = { renamingTrack = null },
            confirm = {
                SheetButton("Guardar", enabled = name.isNotBlank(), accent = true) {
                    viewModel.renameTrack(id, name)
                    renamingTrack = null
                }
            },
            dismiss = { SheetButton("Cancelar") { renamingTrack = null } }
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                singleLine = true,
                colors = studioTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private const val PANEL_TEMPO = "tempo"
private const val PANEL_MIX = "mezcla"
private const val PANEL_AUDIO = "audio"
private const val MIC_ASKED = "mic_asked"
private const val NOTIFICATIONS_ASKED = "notifications_asked"
private const val BLUETOOTH_ASKED = "bluetooth_asked"

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun bluetoothAudioConnected(context: Context): Boolean = runCatching {
    val manager = context.getSystemService(AudioManager::class.java) ?: return@runCatching false
    (manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) + manager.getDevices(AudioManager.GET_DEVICES_INPUTS)).any {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
    }
}.getOrDefault(false)
private const val CALIBRATION_EARPHONE = 0
private const val CALIBRATION_GUITAR = 1

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrackSheet(
    track: TrackModel,
    sampleRate: Int,
    onGain: (Float) -> Unit,
    onPan: (Float) -> Unit,
    onNudge: (Double) -> Unit,
    onResetLevels: () -> Unit,
    onResetSync: () -> Unit,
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        SheetCard(title = "Mezcla") {
            SheetSlider("Volumen", "%+.1f dB".format(track.gainDb), track.gainDb, -36f..12f, step = 1f, onValue = onGain)
            val panLabel = when {
                track.pan < -0.02f -> "Izq. ${(-track.pan * 100).roundToInt()} %"
                track.pan > 0.02f -> "Der. ${(track.pan * 100).roundToInt()} %"
                else -> "Centro"
            }
            SheetSlider("Paneo", panLabel, track.pan, -1f..1f, step = 0.01f, onValue = onPan)
            if (reverbActive) {
                SheetSlider("Reverberación", "${(track.send * 100).roundToInt()} %", track.send, 0f..1f, onValue = onSend)
            }
            SheetButton("Restablecer", modifier = Modifier.fillMaxWidth(), onClick = onResetLevels)
        }

        val drums = track.drums
        val backing = track.backing
        when {
            backing != null -> {
                if (backing.bpm > 0.0) {
                    SheetCard(title = "Tempo") {
                        SheetNote("Tempo detectado: ${"%.1f".format(backing.bpm)} BPM")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SheetButton("Usar en el metrónomo", accent = true) { onBackingTempo(1.0) }
                            SheetButton("Mitad · ${"%.1f".format(backing.bpm / 2.0)}") { onBackingTempo(0.5) }
                            SheetButton("Doble · ${"%.1f".format(backing.bpm * 2.0)}") { onBackingTempo(2.0) }
                        }
                    }
                }
                SheetCard(title = "Posición") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SheetButton("−1 tiempo") { onShiftBacking(-1) }
                        SheetButton("+1 tiempo") { onShiftBacking(1) }
                        SheetButton("−10 ms") { onNudge(-10.0) }
                        SheetButton("+10 ms") { onNudge(10.0) }
                    }
                }
                EditSection(track = track, sampleRate = sampleRate, edit = edit, recordable = false)
            }
            drums != null -> {
                val style = Drums.find(drums.style)
                SheetCard(title = "Batería") {
                    SheetNote("${style?.name ?: "Ritmo"} · ${drums.bars} compases · ${drums.bpm.roundToInt()} BPM · desde el compás ${drums.startBar + 1}")
                    if (drums.sticks && drums.startBar > 0) {
                        SheetNote(
                            if (drums.sticksInTake) "Cuenta con baquetas · la toma incluye las baquetas"
                            else "Cuenta con baquetas · la toma empieza al entrar la batería"
                        )
                    }
                    if (kotlin.math.abs(drums.bpm - projectBpm) > 0.01f) {
                        Text(
                            "El metrónomo está a ${projectBpm.roundToInt()} BPM y esta batería a ${drums.bpm.roundToInt()} BPM.",
                            color = St.Ambar,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        )
                    }
                    SheetButton("Editar", modifier = Modifier.fillMaxWidth(), accent = true, onClick = onEditDrums)
                }
                EditSection(track = track, sampleRate = sampleRate, edit = edit, recordable = false)
            }
            else -> {
                SheetCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SheetTitle("Sincronía", Modifier.weight(1f))
                        val manualMs = track.manualOffsetFrames * 1000.0 / sampleRate
                        Text("${"%+.1f".format(manualMs)} ms", color = St.Texto, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SheetButton("−10 ms") { onNudge(-10.0) }
                        SheetButton("−1 ms") { onNudge(-1.0) }
                        SheetButton("+1 ms") { onNudge(1.0) }
                        SheetButton("+10 ms") { onNudge(10.0) }
                        SheetButton("Restablecer", onClick = onResetSync)
                    }
                }
                SheetCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            SheetTitle("Efectos")
                            Text(
                                if (preparingOctave) "Preparando el sonido…" else effects,
                                color = St.Tenue,
                                fontSize = 13.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        SheetButton("Abrir", accent = true, onClick = onEffects)
                    }
                }
                EditSection(track = track, sampleRate = sampleRate, edit = edit, recordable = true)
                SoundSection(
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
        }

        SheetButton(
            "Eliminar pista",
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 46.dp),
            danger = true,
            icon = R.drawable.st_delete,
            onClick = onDelete
        )
    }
}

@Composable
private fun TrackSheetHeader(track: TrackModel, color: Color, sampleRate: Int, onRename: () -> Unit, onClose: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
    ) {
        Icon(painterResource(trackIcon(track)), contentDescription = null, tint = color, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f)) {
            Text(track.name, color = St.Texto, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "Inicia en ${formatTime(track.visibleStart, sampleRate)} · dura ${formatTime(track.visibleEnd - track.visibleStart, sampleRate)}",
                color = St.Tenue,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        SheetButton("Renombrar", onClick = onRename)
        IconButton(onClick = onClose) {
            Icon(painterResource(R.drawable.st_close), contentDescription = "Cerrar", tint = St.Texto, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
internal fun StudioPage(
    title: String,
    onClose: (() -> Unit)?,
    footer: (@Composable () -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    actions: (@Composable () -> Unit)? = null,
    toolbar: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    MaterialTheme(colorScheme = studioColorScheme(), typography = MaterialTheme.typography) {
        CompositionLocalProvider(
            LocalContentColor provides St.Texto,
            LocalTextStyle provides LocalTextStyle.current.merge(TextStyle(fontFamily = DsSans))
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(St.Fondo)
                    .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = if (onBack != null) 4.dp else 16.dp, end = 6.dp)
                ) {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.st_back), contentDescription = "Volver", tint = St.Texto, modifier = Modifier.size(24.dp))
                        }
                    }
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(
                            title,
                            color = St.Texto,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subtitle != null) {
                            Text(subtitle, color = St.Tenue, fontSize = 12.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (actions != null) actions()
                    if (onClose != null) {
                        IconButton(onClick = onClose) {
                            Icon(painterResource(R.drawable.st_close), contentDescription = "Cerrar", tint = St.Texto, modifier = Modifier.size(24.dp))
                        }
                    } else if (onBack == null) {
                        Spacer(Modifier.size(48.dp))
                    }
                }
                if (toolbar != null) {
                    Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) { toolbar() }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(St.Divisor))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .then(if (footer == null) Modifier.navigationBarsPadding() else Modifier)
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
                    content = content
                )
                if (footer != null) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(St.Divisor))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) { footer() }
                }
            }
        }
    }
}

@Composable
private fun MixPage(project: Project, onType: (Int) -> Unit, onAmount: (Float) -> Unit) {
    val types = listOf(
        Project.REVERB_OFF to "Sin reverberación",
        Project.REVERB_ROOM to "Cuarto",
        Project.REVERB_PLATE to "Plate",
        Project.REVERB_HALL to "Sala"
    )
    Text("Reverberación", color = St.Tenue, fontSize = 13.sp)
    Spacer(Modifier.height(10.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().selectableGroup()) {
        types.forEach { (type, label) ->
            val selected = project.reverbType == type
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) St.Verde.copy(alpha = 0.16f) else St.Tarjeta)
                    .border(if (selected) 1.5.dp else 1.dp, if (selected) St.Verde else St.BordeBoton, RoundedCornerShape(12.dp))
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { if (!selected) onType(type) })
                    .padding(start = 4.dp, end = 14.dp)
            ) {
                RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(horizontal = 10.dp))
                Text(label, color = St.Texto, fontSize = 14.5.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
    if (project.reverbType != Project.REVERB_OFF) {
        Spacer(Modifier.height(18.dp))
        SheetSlider("Cantidad", "${(project.reverbAmount * 100).roundToInt()} %", project.reverbAmount, 0f..1.5f, onValue = onAmount)
        Spacer(Modifier.height(6.dp))
        SheetNote("Cada pista decide cuánto envía con su control de reverberación. Al cambiar de tipo, la cantidad vuelve a su valor recomendado.")
    }
}

@Composable
private fun AudioPage(
    status: EngineStatus,
    ui: StudioUiState,
    onCalibrate: () -> Unit,
    onClearCalibration: () -> Unit,
    onAdjustRoute: (Double) -> Unit,
    onSelectInput: (Int) -> Unit,
    onBattery: () -> Unit
) {
    val output = status.outputName.ifEmpty { "Sin salida" }
    val free = ui.calibration == CalibrationPhase.Idle && ui.recordingTrackId == null && !status.settling
    val narrow = LocalConfiguration.current.screenWidthDp < 360
    var details by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        if (status.outputIsSpeaker) {
            StudioNotice(
                "Estás escuchando por la bocina: el micrófono también captará las pistas anteriores. Usa audífonos para pistas aisladas.",
                St.Ambar
            )
        }
        if (status.inputIsCallMode) {
            StudioNotice(
                "El micrófono seleccionado es Bluetooth en modo llamada y su calidad es baja. Para la guitarra usa el micrófono del teléfono.",
                St.RojoTexto
            )
        }
        if (status.settling) {
            StudioNotice("Ajustando la salida de audio a $output…", St.Tenue, R.drawable.st_info)
        } else if (!status.open && ui.engineReady) {
            StudioNotice("El audio se está reconectando…", St.Tenue, R.drawable.st_info)
        }

        SheetCard("Dispositivos") {
            InfoRow("Salida", output)
            SheetDivider()
            InputPicker(status = status, ui = ui, onSelectInput = onSelectInput)
        }

        SheetCard("Sincronía") {
            InfoRow(
                "Calibración de esta salida",
                status.correctionMs?.let { "Ajuste ${"%+.1f".format(it)} ms" } ?: "Sin calibrar",
                accent = status.correctionMs != null
            )
            if (status.correctionMs != null && status.correctionEstimated) {
                SheetNote("Estimada a partir de esta salida en otro modo. Calibra otra vez para máxima precisión.")
            }
            val calibrate: @Composable (Modifier) -> Unit = { modifier ->
                SheetButton("Calibrar", modifier, enabled = free && ui.engineReady, accent = true, onClick = onCalibrate)
            }
            val clear: @Composable (Modifier) -> Unit = { modifier ->
                SheetButton("Borrar calibración", modifier, enabled = free, onClick = onClearCalibration)
            }
            if (status.correctionFrames == null) {
                calibrate(Modifier.fillMaxWidth())
            } else if (narrow) {
                calibrate(Modifier.fillMaxWidth())
                clear(Modifier.fillMaxWidth())
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    calibrate(Modifier.weight(1f))
                    clear(Modifier.weight(1f))
                }
            }
            SheetNote("Cada salida guarda su propia calibración. Borrar solo afecta a $output.")
            SheetGroup("Ajuste manual")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(-10.0 to "−10 ms", -1.0 to "−1 ms", 1.0 to "+1 ms", 10.0 to "+10 ms").forEach { (amount, label) ->
                    SheetButton(label, Modifier.weight(1f), enabled = free, padding = 2.dp, onClick = { onAdjustRoute(amount) })
                }
            }
            SheetNote("Aplica a las próximas tomas. Las pistas grabadas se ajustan desde sus opciones.")
        }

        CollapsibleCard(icon = null, title = "Detalles técnicos", detail = null, expanded = details, onToggle = { details = !details }) {
            InfoRow("Captura", status.presetLabel.ifEmpty { "Sin dato" })
            SheetDivider()
            val outMs = if (status.outputLatencyMs >= 0) "%.1f ms".format(status.outputLatencyMs) else "sin dato"
            val inMs = if (status.inputLatencyMs >= 0) "%.1f ms".format(status.inputLatencyMs) else "sin dato"
            InfoRow("Latencia", "Salida $outMs · Entrada $inMs")
            SheetDivider()
            val path = buildList {
                add(if (status.outputLowLatency) "Baja latencia" else "Latencia estándar")
                if (status.outputExclusive) add("Exclusivo")
                if (status.outputMmap) add("MMAP")
                add("Búfer ${status.bufferFrames} / Ráfaga ${status.burstFrames}")
            }.joinToString(" · ")
            InfoRow("Ruta de salida", path)
        }

        if (!ui.ignoringBatteryOptimizations) {
            SheetCard("Batería") {
                SheetNote("Android puede cerrar la app durante una toma larga.")
                SheetButton("Excluir de la optimización de batería", Modifier.fillMaxWidth(), onClick = onBattery)
            }
        }
    }
}

@Composable
private fun InputPicker(status: EngineStatus, ui: StudioUiState, onSelectInput: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val automatic = "Automático · ${status.inputName.ifEmpty { "sin entrada" }}"
    val selected = if (ui.selectedInputId == 0) automatic
    else ui.inputs.firstOrNull { it.id == ui.selectedInputId }?.label ?: automatic
    Box(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = "Elegir micrófono") { open = true }
        ) {
            Text("Micrófono", color = St.Tenue, fontSize = 13.5.sp, maxLines = 1)
            Spacer(Modifier.width(12.dp))
            Text(
                selected,
                color = St.Texto,
                fontSize = 13.5.sp,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                painterResource(R.drawable.st_chevron_down),
                contentDescription = null,
                tint = St.Tenue,
                modifier = Modifier.padding(start = 4.dp).size(20.dp)
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = St.Elevado,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, St.Divisor),
            modifier = Modifier.widthIn(min = 236.dp)
        ) {
            ui.inputs.forEach { option ->
                val current = option.id == ui.selectedInputId
                DropdownMenuItem(
                    text = {
                        Text(
                            option.label,
                            color = if (current) St.Verde else St.Texto,
                            fontSize = 15.sp,
                            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Medium
                        )
                    },
                    onClick = {
                        open = false
                        if (!current) onSelectInput(option.id)
                    }
                )
            }
        }
    }
}

@Composable
internal fun InfoRow(label: String, value: String, accent: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp)
    ) {
        Text(label, color = St.Tenue, fontSize = 13.5.sp, modifier = Modifier.padding(end = 12.dp))
        Text(
            value,
            color = if (accent) St.Verde else St.Texto,
            fontSize = 13.5.sp,
            fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun StudioNotice(text: String, color: Color, icon: Int = R.drawable.st_warning) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.10f))
            .border(1.dp, color.copy(alpha = 0.40f), RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Text(text, color = if (color == St.Tenue) St.Texto else color, fontSize = 13.5.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun CalibrationIntro(status: EngineStatus, method: Int, onMethod: (Int) -> Unit) {
    val output = status.outputName.ifEmpty { "Sin salida" }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        SheetCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    painterResource(if (status.outputIsSpeaker) R.drawable.st_speaker else R.drawable.st_headphones),
                    contentDescription = null,
                    tint = St.Verde,
                    modifier = Modifier.size(26.dp)
                )
                Column(Modifier.weight(1f)) {
                    Text("Salida", color = St.Tenue, fontSize = 12.5.sp)
                    Text(output, color = St.Texto, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            SheetNote("Sonarán 4 clics de entrada y 16 de medición. La app los graba y calcula el retraso exacto de esta salida. Tarda unos 15 segundos.")
        }
        if (status.correctionEstimated) {
            StudioNotice(
                "Esta salida cambió de modo y usa una calibración estimada. Calibra otra vez para máxima precisión.",
                St.Tenue,
                R.drawable.st_info
            )
        }
        if (status.settling) {
            StudioNotice("Ajustando la salida de audio a $output…", St.Tenue, R.drawable.st_info)
        }
        if (status.outputIsSpeaker) {
            SheetCard("Antes de iniciar") {
                listOf(
                    "Deja el teléfono quieto sobre una superficie firme.",
                    "Busca un lugar silencioso.",
                    "No toques el teléfono hasta que termine."
                ).forEachIndexed { index, line -> CalibrationStep(index + 1, line) }
            }
        } else {
            Text("Método", color = St.Tenue, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().selectableGroup()) {
                CalibrationMethod(
                    selected = method == CALIBRATION_EARPHONE,
                    icon = R.drawable.st_headphones,
                    title = "Audífono junto al micrófono",
                    tag = "Más preciso",
                    text = "Sube el volumen, saca un audífono y pégalo al micrófono inferior del teléfono sin moverlo hasta que termine.",
                    onClick = { onMethod(CALIBRATION_EARPHONE) }
                )
                CalibrationMethod(
                    selected = method == CALIBRATION_GUITAR,
                    icon = R.drawable.st_guitar,
                    title = "Golpes con la guitarra",
                    tag = null,
                    text = "Con los audífonos puestos, da un golpe seco sobre las cuerdas apagadas en cada uno de los 16 clics, cerca del micrófono.",
                    onClick = { onMethod(CALIBRATION_GUITAR) }
                )
            }
        }
    }
}

@Composable
private fun CalibrationStep(number: Int, text: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Text("$number.", color = St.Verde, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(18.dp))
        Text(text, color = St.Texto, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun CalibrationMethod(
    selected: Boolean,
    icon: Int,
    title: String,
    tag: String?,
    text: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) St.Verde.copy(alpha = 0.16f) else St.Tarjeta)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) St.Verde else St.BordeBoton, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(14.dp)
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = if (selected) St.Verde else St.Tenue, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = St.Texto, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
            if (tag != null) Text(tag, color = St.Verde, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            Text(text, color = St.Tenue, fontSize = 13.sp, lineHeight = 18.sp)
        }
        RadioButton(selected = selected, onClick = null)
    }
}

@Composable
private fun CalibrationProgress(phase: CalibrationPhase, meters: State<Meters>, sampleRate: Int, hint: String) {
    val beat = CalibrationAnalyzer.beatFrames(sampleRate)
    val total = CalibrationAnalyzer.CLICKS
    val countIn = CalibrationAnalyzer.COUNT_IN_BEATS
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 32.dp)
    ) {
        if (phase == CalibrationPhase.Analyzing) {
            CircularProgressIndicator(color = St.Verde, trackColor = St.Boton, modifier = Modifier.size(56.dp))
            Text("Midiendo el desfase…", color = St.Texto, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text("Tarda unos segundos.", color = St.Tenue, fontSize = 14.sp)
        } else {
            val step by remember(beat) {
                derivedStateOf {
                    val position = meters.value.position
                    if (position < 0) {
                        -(countIn - ceil(-position / beat).toInt() + 1).coerceIn(1, countIn)
                    } else {
                        ((position / beat).toInt() + 1).coerceIn(1, total)
                    }
                }
            }
            val counting = step < 0
            Text(if (counting) "Entrada" else "Golpe", color = St.Tenue, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                "${kotlin.math.abs(step)}",
                color = if (counting) St.Texto else St.Verde,
                fontSize = 72.sp,
                lineHeight = 76.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(if (counting) "de $countIn · escucha el tempo" else "de $total", color = St.Tenue, fontSize = 15.sp)
            Box(
                Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(St.Boton)
                    .drawBehind {
                        val fraction = (meters.value.position / (total * beat)).toFloat().coerceIn(0f, 1f)
                        drawRect(St.Verde, size = Size(size.width * fraction, size.height))
                    }
            )
            StudioNotice(hint, St.Tenue, R.drawable.st_info)
        }
    }
}

@Composable
private fun ExportOptionsPage(project: Project, onClose: () -> Unit, onExport: (ExportOptions) -> Unit) {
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
    val stemList = if (stems) chosen else emptyList()
    val ready = wav || aac || stemList.isNotEmpty()
    StudioPage(
        title = "Exportar",
        onClose = onClose,
        footer = {
            SheetButton(
                "Exportar",
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                enabled = ready,
                accent = true,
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
                }
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            if (loopOnly) {
                StudioNotice(
                    "El bucle está activado: se exportará solo ${formatTime(project.loopStart, project.sampleRate)} – ${formatTime(project.loopEnd, project.sampleRate)}. Desactívalo en la línea de tiempo para exportar la canción completa.",
                    St.Ambar
                )
            }
            SheetCard("Formato") {
                SheetSwitchRow("WAV 24 bits", wav, { wav = it }, note = "Calidad de estudio, sin pérdida")
                SheetDivider()
                SheetSwitchRow("AAC 256 kbps (.m4a)", aac, { aac = it }, note = "Ligero, para compartir y escuchar")
            }
            SheetCard("Contenido") {
                if (hasBacking) {
                    SheetSwitchRow("Incluir la música de fondo", includeBacking, { on ->
                        includeBacking = on
                        selected = if (on) (selected.toList() + project.tracks.filter { it.backing != null && !it.mute }.map { it.id }).distinct().toIntArray()
                        else selected.filter { id -> project.tracks.none { it.id == id && it.backing != null } }.toIntArray()
                    }, note = "Si está apagado, la canción importada solo sirve de guía.")
                    SheetDivider()
                }
                SheetSwitchRow("Pistas separadas", stems, { on ->
                    stems = on
                    if (on) selected = defaultStems
                }, note = "Un WAV por pista, alineadas")
                if (stems) {
                    SheetDivider()
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("${chosen.size} de ${stemCandidates.size} pistas", color = St.Tenue, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        SheetButton("Todas", padding = 12.dp, enabled = chosen.size < stemCandidates.size) { selected = stemCandidates.map { it.id }.toIntArray() }
                        SheetButton("Ninguna", padding = 12.dp, enabled = chosen.isNotEmpty()) { selected = IntArray(0) }
                    }
                    stemCandidates.forEach { track ->
                        val checked = track.id in selected
                        val index = project.tracks.indexOfFirst { it.id == track.id }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .toggleable(value = checked, role = Role.Checkbox) { on ->
                                    selected = if (on) (selected.toList() + track.id).distinct().toIntArray()
                                    else selected.filter { it != track.id }.toIntArray()
                                }
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Icon(painterResource(trackIcon(track)), contentDescription = null, tint = trackColor(index), modifier = Modifier.size(20.dp))
                            Column(Modifier.weight(1f)) {
                                Text(track.name, color = St.Texto, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (track.mute) Text("Silenciada en la mezcla", color = St.Tenue, fontSize = 12.5.sp)
                            }
                        }
                    }
                    if (chosen.isEmpty()) SheetNote("Marca al menos una pista para exportarlas por separado.")
                }
            }
            SheetCard("Volumen final") {
                val levels = listOf(
                    Triple(-14f, "Streaming", "−14 LUFS"),
                    Triple(-16f, "Apple Music", "−16 LUFS"),
                    Triple(1f, "Sin ajustar", null)
                )
                val option: @Composable (Triple<Float, String, String?>, Modifier) -> Unit = { (value, title, detail), modifier ->
                    ChoiceCard(selected = target == value, title = title, detail = detail, modifier = modifier) { target = value }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    levels.forEach { option(it, Modifier.fillMaxWidth()) }
                }
                SheetNote("El pico real siempre se limita a −1 dBTP.")
            }
        }
    }
}

@Composable
private fun ChoiceCard(selected: Boolean, title: String, detail: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(if (selected) St.Verde.copy(alpha = 0.16f) else St.Boton)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) St.Verde else St.BordeBoton, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(start = 2.dp, end = 10.dp, top = 6.dp, bottom = 6.dp)
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(horizontal = 6.dp))
        Text(
            title,
            color = St.Texto,
            fontSize = 14.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        if (detail != null) Text(detail, color = St.Tenue, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun ExportProgressPage(progress: StateFlow<Float>, cancelling: Boolean, onCancel: () -> Unit) {
    val value by progress.collectAsStateWithLifecycle()
    StudioPage(
        title = "Exportar",
        onClose = null,
        footer = {
            SheetButton(
                if (cancelling) "Cancelando…" else "Cancelar",
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                enabled = !cancelling,
                onClick = onCancel
            )
        }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 72.dp)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(96.dp)) {
                if (value <= 0f || cancelling) {
                    CircularProgressIndicator(color = St.Verde, trackColor = St.Boton, strokeWidth = 5.dp, modifier = Modifier.fillMaxSize())
                } else {
                    val animated by animateFloatAsState(value, animationSpec = tween(140), label = "exportar")
                    CircularProgressIndicator(
                        progress = { animated },
                        color = St.Verde,
                        trackColor = St.Boton,
                        strokeWidth = 5.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                    Text("${(value * 100).roundToInt()} %", color = St.Texto, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Text(if (cancelling) "Cancelando" else "Exportando", color = St.Texto, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(
                when {
                    cancelling -> "Deteniendo el proceso y borrando los archivos."
                    value <= 0f -> "Preparando las pistas…"
                    else -> "Mezclando, ajustando volumen y limitando picos…"
                },
                color = St.Tenue,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Text("Mantén la app abierta hasta que termine.", color = St.Tenue, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun ExportDonePage(
    state: ExportState.Done,
    sampleRate: Int,
    onClose: () -> Unit,
    onSave: () -> Unit,
    onShare: (List<ExportedFile>) -> Unit
) {
    val outcome = state.outcome
    val main = outcome.shareable
    val others = outcome.others
    val narrow = LocalConfiguration.current.screenWidthDp < 360
    StudioPage(
        title = "Exportación lista",
        onClose = onClose,
        footer = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SheetButton(
                    when {
                        state.saving -> "Guardando…"
                        state.savedTo != null -> "Guardar en otra carpeta"
                        else -> "Guardar en el teléfono"
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    enabled = !state.saving,
                    accent = state.savedTo == null,
                    icon = R.drawable.st_folder_save,
                    onClick = onSave
                )
                val shareMain: @Composable (Modifier) -> Unit = { modifier ->
                    SheetButton(
                        if (main?.mime == "audio/mp4") "Compartir audio" else "Compartir",
                        modifier = modifier.heightIn(min = 46.dp),
                        enabled = main != null && !state.saving,
                        icon = R.drawable.st_share,
                        onClick = { main?.let { onShare(listOf(it)) } }
                    )
                }
                val shareOthers: @Composable (Modifier) -> Unit = { modifier ->
                    val mixWav = others.any { !it.stem }
                    val stems = others.any { it.stem }
                    SheetButton(
                        when {
                            mixWav && stems -> "Compartir WAV y pistas"
                            stems -> "Compartir pistas"
                            else -> "Compartir WAV"
                        },
                        modifier = modifier.heightIn(min = 46.dp),
                        enabled = !state.saving,
                        onClick = { onShare(others) }
                    )
                }
                if (others.isEmpty()) {
                    shareMain(Modifier.fillMaxWidth())
                } else if (narrow) {
                    shareMain(Modifier.fillMaxWidth())
                    shareOthers(Modifier.fillMaxWidth())
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        shareMain(Modifier.weight(1f))
                        shareOthers(Modifier.weight(1f))
                    }
                }
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            if (state.savedTo != null) {
                StudioNotice("Guardado en ${state.savedTo}", St.Verde, R.drawable.st_check)
            } else {
                StudioNotice("Los archivos aún no están en tu teléfono. Guárdalos en la carpeta que elijas o compártelos.", St.Tenue, R.drawable.st_info)
            }
            outcome.preview?.let { ExportPreview(it.file) }
            SheetCard {
                InfoRow("Duración", formatTime((outcome.seconds * sampleRate).toLong(), sampleRate))
                SheetDivider()
                InfoRow("Sonoridad", "${"%.1f".format(outcome.loudnessLufs)} LUFS")
                SheetDivider()
                InfoRow("Pico real", "${"%.1f".format(outcome.truePeakDbtp)} dBTP")
            }
            if (outcome.limiterDb < -0.5) {
                SheetNote("El limitador redujo picos hasta ${"%.1f".format(-outcome.limiterDb)} dB.")
            }
            SheetCard("Archivos") {
                outcome.files.forEachIndexed { index, exported ->
                    if (index > 0) SheetDivider()
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(exported.file.name, color = St.Texto, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        val kind = when {
                            exported.mime == "audio/mp4" -> "AAC"
                            exported.stem -> "WAV · pista"
                            else -> "WAV · mezcla"
                        }
                        Text("$kind · ${fileSize(exported.file.length())}", color = St.Tenue, fontSize = 12.5.sp)
                    }
                }
            }
        }
    }
}

private fun fileSize(bytes: Long): String = when {
    bytes >= 1_048_576L -> "%.1f MB".format(bytes / 1_048_576.0)
    else -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
}

@Composable
private fun ExportPreview(file: File) {
    val player = remember(file) {
        runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(file.absolutePath)
                prepare()
            }
        }.getOrNull()
    }
    var playing by remember(file) { mutableStateOf(false) }
    var position by remember(file) { mutableStateOf(0) }
    val duration = remember(player) { player?.duration?.coerceAtLeast(1) ?: 1 }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player, lifecycle) {
        player?.setOnCompletionListener {
            playing = false
            position = 0
            it.seekTo(0)
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && player?.isPlaying == true) {
                player.pause()
                playing = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            player?.release()
        }
    }
    LaunchedEffect(playing, player) {
        while (playing && player != null) {
            position = player.currentPosition
            delay(50)
        }
    }
    SheetCard("Vista previa") {
        if (player == null) {
            SheetNote("No se pudo cargar la vista previa de este archivo.")
            return@SheetCard
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (pressed) lerp(St.Verde, Color.Black, 0.22f) else St.Verde)
                    .clickable(interactionSource = interaction, indication = null, onClickLabel = if (playing) "Pausar" else "Reproducir") {
                        if (playing) {
                            player.pause()
                            playing = false
                        } else {
                            player.start()
                            playing = true
                        }
                    }
            ) {
                Icon(
                    painterResource(if (playing) R.drawable.st_pause else R.drawable.st_play),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
            Column(Modifier.weight(1f)) {
                TrackSlider(
                    value = position.toFloat().coerceIn(0f, duration.toFloat()),
                    onValueChange = { value ->
                        position = value.toInt()
                        player.seekTo(value.toInt())
                    },
                    valueRange = 0f..duration.toFloat(),
                    enabled = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth()) {
                    Text(clockText(position), color = St.Tenue, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text(clockText(duration), color = St.Tenue, fontSize = 12.sp)
                }
            }
        }
    }
}

private fun clockText(milliseconds: Int): String {
    val total = (milliseconds / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

@Composable
internal fun StudioDialog(
    title: String,
    onDismiss: () -> Unit,
    confirm: (@Composable () -> Unit)? = null,
    dismiss: (@Composable () -> Unit)? = null,
    dismissible: Boolean = true,
    content: @Composable () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = St.Superficie,
        titleContentColor = St.Texto,
        textContentColor = St.Tenue,
        shape = RoundedCornerShape(20.dp),
        properties = DialogProperties(dismissOnBackPress = dismissible, dismissOnClickOutside = dismissible),
        title = { Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold) },
        text = content,
        confirmButton = { confirm?.invoke() },
        dismissButton = dismiss
    )
}

@Composable
internal fun StudioProgressDialog(title: String, text: String, progress: Float?) {
    StudioDialog(title = title, onDismiss = {}, dismissible = false) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        ) {
            if (progress != null && progress > 0f) {
                CircularProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, color = St.Verde, trackColor = St.Boton, modifier = Modifier.size(44.dp))
            } else {
                CircularProgressIndicator(color = St.Verde, trackColor = St.Boton, modifier = Modifier.size(44.dp))
            }
            Text(text, color = St.Texto, fontSize = 14.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun studioTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = St.Verde,
    unfocusedBorderColor = St.BordeBoton,
    focusedLabelColor = St.Verde,
    unfocusedLabelColor = St.Tenue,
    cursorColor = St.Verde,
    focusedTextColor = St.Texto,
    unfocusedTextColor = St.Texto
)

private fun messageDuration(text: String): Long = (1500L + 45L * text.length).coerceIn(2500L, 5500L)

@Composable
internal fun SheetCard(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(St.Tarjeta)
            .padding(14.dp)
    ) {
        if (title != null) SheetTitle(title)
        content()
    }
}

@Composable
internal fun SheetTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = St.Texto, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = modifier)
}

@Composable
internal fun SheetGroup(text: String) {
    Text(text, color = St.Texto, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
}

@Composable
internal fun SheetNote(text: String) {
    Text(text, color = St.Tenue, fontSize = 12.5.sp, lineHeight = 17.sp)
}

@Composable
internal fun SheetButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Boolean = false,
    danger: Boolean = false,
    icon: Int? = null,
    padding: Dp = 14.dp,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val solid = accent || danger
    val base = when {
        danger -> St.Rojo
        accent -> St.Verde
        else -> St.Boton
    }
    val container by animateColorAsState(
        targetValue = when {
            !enabled -> St.Tarjeta
            pressed && solid -> lerp(base, Color.Black, 0.22f)
            pressed -> St.BordeBoton
            else -> base
        },
        animationSpec = tween(90),
        label = "boton"
    )
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        shape = RoundedCornerShape(10.dp),
        border = if (solid && enabled) null else BorderStroke(1.dp, if (enabled) St.BordeBoton else St.Divisor),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = if (solid) Color.White else St.Texto,
            disabledContainerColor = container,
            disabledContentColor = St.Desactivado
        ),
        elevation = null,
        contentPadding = PaddingValues(horizontal = padding),
        modifier = modifier.heightIn(min = 40.dp)
    ) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun SheetSwitchRow(title: String, checked: Boolean, onChecked: (Boolean) -> Unit, note: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, color = St.Texto, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (note != null) SheetNote(note)
        }
        Switch(checked = checked, onCheckedChange = onChecked, colors = studioSwitchColors())
    }
}

@Composable
internal fun SheetSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float = com.darmix.darmixstudio.ui.components.defaultSliderStep(range),
    onValue: (Float) -> Unit
) {
    val wide = LocalConfiguration.current.screenWidthDp >= 380
    Box(Modifier.fillMaxWidth()) {
        if (wide) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
                Text(label, color = St.Tenue, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(112.dp))
                StepSlider(value = value, onValueChange = onValue, valueRange = range, step = step, modifier = Modifier.weight(1f))
                Text(
                    valueLabel,
                    color = St.Texto,
                    fontSize = 13.sp,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    modifier = Modifier.width(66.dp)
                )
            }
        } else {
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth()) {
                    Text(label, color = St.Tenue, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text(valueLabel, color = St.Texto, fontSize = 13.sp)
                }
                StepSlider(value = value, onValueChange = onValue, valueRange = range, step = step)
            }
        }
    }
}

@Composable
internal fun CollapsibleCard(
    icon: Int?,
    title: String,
    detail: String?,
    expanded: Boolean,
    onToggle: () -> Unit,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(St.Tarjeta)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = if (expanded) "Ocultar" else "Mostrar", onClick = onToggle)
                .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp)
        ) {
            if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = St.Tenue, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                SheetTitle(title)
                if (detail != null) Text(detail, color = St.Tenue, fontSize = 12.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (trailing != null) trailing()
            Icon(
                painterResource(R.drawable.st_chevron_down),
                contentDescription = null,
                tint = St.Tenue,
                modifier = Modifier.size(24.dp).graphicsLayer { rotationZ = if (expanded) 180f else 0f }
            )
        }
        if (expanded) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(St.Divisor))
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                content = content
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditSection(track: TrackModel, sampleRate: Int, edit: EditControls, recordable: Boolean) {
    var expanded by rememberSaveable(track.id) { mutableStateOf(false) }
    var confirmRetake by rememberSaveable(track.id) { mutableStateOf(false) }
    val range = "${formatTime(track.visibleStart, sampleRate)} a ${formatTime(track.visibleEnd, sampleRate)}"
    CollapsibleCard(
        icon = R.drawable.st_cut,
        title = if (recordable) "Recorte, fundidos y regrabación" else "Recorte y fundidos",
        detail = if (track.trimmed) "Se escucha de $range" else "Toma completa, de $range",
        expanded = expanded,
        onToggle = { expanded = !expanded }
    ) {
        SheetGroup("Recorte automático")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SheetButton("Inicio y final") { edit.onAutoTrim(true, true) }
            SheetButton("Solo inicio") { edit.onAutoTrim(true, false) }
            SheetButton("Solo final") { edit.onAutoTrim(false, true) }
        }
        SheetGroup("Recorte manual")
        SheetNote("Corta en la posición del cursor.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SheetButton("Recortar inicio aquí", onClick = edit.onTrimStart)
            SheetButton("Recortar final aquí", onClick = edit.onTrimEnd)
            if (track.trimmed) SheetButton("Quitar recorte", onClick = edit.onClearTrim)
            SheetButton("Repetir esta pista", onClick = edit.onLoopTrack)
        }
        SheetGroup("Fundidos")
        val fadeInMs = track.fadeInFrames * 1000f / sampleRate
        val fadeOutMs = track.fadeOutFrames * 1000f / sampleRate
        SheetSlider("Entrada", "%.0f ms".format(fadeInMs), fadeInMs, 0f..3000f, step = 10f) { edit.onFadeIn(snapFade(it)) }
        SheetSlider("Salida", "%.0f ms".format(fadeOutMs), fadeOutMs, 0f..3000f, step = 10f) { edit.onFadeOut(snapFade(it)) }
        if (recordable) {
            val punch = edit.punchRange
            SheetGroup("Regrabar sección")
            SheetNote(
                if (punch != null) "Sección del bucle: ${formatTime(punch.first, sampleRate)} – ${formatTime(punch.second, sampleRate)}"
                else "Activa el bucle para marcar la sección."
            )
            SheetButton("Regrabar sección", modifier = Modifier.fillMaxWidth(), enabled = punch != null && edit.punchEnabled, onClick = edit.onPunch)
            SheetGroup("Grabar desde el cursor")
            SheetNote("Desde ${formatTime(edit.cursor, sampleRate)}. Reemplaza lo que sigue al cursor.")
            SheetButton("Grabar desde aquí", modifier = Modifier.fillMaxWidth(), enabled = edit.punchEnabled, onClick = edit.onRecordFromCursor)
            SheetGroup("Regrabar pista completa")
            SheetNote("Desde ${formatTime(track.retakeFrom, sampleRate)}. Conserva sus ajustes y efectos.")
            SheetButton("Regrabar pista completa", modifier = Modifier.fillMaxWidth(), enabled = edit.punchEnabled) { confirmRetake = true }
        }
    }
    if (confirmRetake) {
        StudioDialog(
            title = "Regrabar ${track.name}",
            onDismiss = { confirmRetake = false },
            confirm = {
                SheetButton("Grabar", accent = true) {
                    confirmRetake = false
                    edit.onRetake()
                }
            },
            dismiss = { SheetButton("Cancelar") { confirmRetake = false } }
        ) {
            Text(
                "Mientras grabas, esta pista no se escucha; las demás sí. Presiona Terminar toma al acabar. Si no te convence, Deshacer recupera la toma anterior.",
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoundSection(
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
    val detail = when {
        processing -> "Procesando…"
        !settings.enabled -> "Escuchando la toma original"
        info != null -> "Ruido de fondo ${"%.0f".format(info.noiseBeforeDb)} → ${"%.0f".format(info.noiseAfterDb)} dB"
        else -> "Pendiente de procesar"
    }
    CollapsibleCard(
        icon = R.drawable.st_clean,
        title = "Limpieza y ecualización",
        detail = detail,
        expanded = expanded,
        onToggle = { expanded = !expanded },
        trailing = {
            if (processing) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = St.Verde)
            Switch(checked = settings.enabled, onCheckedChange = onEnabled, colors = studioSwitchColors())
        }
    ) {
        SheetSwitchRow(
            title = "Reducción de ruido",
            checked = settings.noiseReduction,
            onChecked = { value ->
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
        if (settings.noiseReduction) {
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
                SheetNote(if (info.adaptiveNoise) "Detectado: ruido que cambia durante la toma" else "Detectado: ruido constante")
            }
            SheetSlider("Intensidad", "%.0f dB".format(settings.noiseAmountDb), settings.noiseAmountDb, 0f..30f) { value ->
                onChange { it.copy(noiseAmountDb = value) }
            }
            SheetSlider("Sensibilidad", "%.1f".format(settings.noiseSensitivityDb), settings.noiseSensitivityDb, 0f..12f) { value ->
                onChange { it.copy(noiseSensitivityDb = value) }
            }
        }
        SheetSlider(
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
        SheetDivider()
        SheetSwitchRow(
            title = "Ecualización inteligente",
            note = "Iguala el tono a una referencia.",
            checked = settings.matchAmount > 0.01f,
            onChecked = { on -> onChange { it.copy(matchAmount = if (on) ProcessingSettings.DEFAULT_MATCH else 0f) } }
        )
        if (settings.matchAmount > 0.01f) {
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
                    onClick = { runCatching { picker.launch(arrayOf("audio/*")) } },
                    label = { Text(if (tone.analyzing) "Analizando…" else "Elegir audio…") }
                )
            }
            SheetSlider("Intensidad", "%.0f %%".format(settings.matchAmount * 100f), settings.matchAmount, 0.1f..1f) { value ->
                onChange { it.copy(matchAmount = value) }
            }
        }
        SheetDivider()
        SheetSwitchRow(
            title = "Reducir eco del cuarto",
            checked = settings.dereverbAmount > 0.01f,
            onChecked = { on -> onChange { it.copy(dereverbAmount = if (on) ProcessingSettings.DEFAULT_DEREVERB else 0f) } }
        )
        if (settings.dereverbAmount > 0.01f) {
            SheetSlider("Cantidad", "%.0f %%".format(settings.dereverbAmount * 100f), settings.dereverbAmount, 0.1f..1f) { value ->
                onChange { it.copy(dereverbAmount = value) }
            }
        }
        SheetSwitchRow(
            title = "Silenciar pausas",
            checked = settings.silenceDb > 0.5f,
            onChecked = { on -> onChange { it.copy(silenceDb = if (on) ProcessingSettings.DEFAULT_SILENCE else 0f) } }
        )
        if (settings.silenceDb > 0.5f) {
            SheetSlider("Reducción", "%.0f dB".format(settings.silenceDb), settings.silenceDb, 6f..36f) { value ->
                onChange { it.copy(silenceDb = value) }
            }
        }
        SheetDivider()
        SheetGroup("Ecualización")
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
        SheetDivider()
        SheetSlider("Compresión", "%.0f %%".format(settings.compression * 100f), settings.compression, 0f..1f) { value ->
            onChange { it.copy(compression = value) }
        }
        SheetSwitchRow(
            title = "Normalizar volumen",
            checked = settings.normalize,
            onChecked = { value -> onChange { it.copy(normalize = value) } }
        )
        SheetButton("Restablecer sonido", modifier = Modifier.fillMaxWidth()) { onChange { ProcessingSettings(enabled = true) } }
    }
}

@Composable
internal fun SheetDivider() {
    Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(St.Divisor))
}

@Composable
private fun EqSlider(label: String, value: Float, onValue: (Float) -> Unit) {
    SheetSlider(label, "%+.1f dB".format(value), value, -12f..12f) { v ->
        onValue(if (kotlin.math.abs(v) < 0.25f) 0f else v)
    }
}

@Composable
internal fun studioSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = St.Verde,
    checkedBorderColor = St.Verde,
    uncheckedThumbColor = St.Tenue,
    uncheckedTrackColor = St.Boton,
    uncheckedBorderColor = St.Tenue,
    disabledCheckedThumbColor = Color.White.copy(alpha = 0.6f),
    disabledCheckedTrackColor = St.Verde.copy(alpha = 0.4f),
    disabledCheckedBorderColor = St.Verde.copy(alpha = 0.4f),
    disabledUncheckedThumbColor = St.Desactivado,
    disabledUncheckedTrackColor = St.Tarjeta,
    disabledUncheckedBorderColor = St.Divisor
)

internal fun studioColorScheme() = darkColorScheme(
    primary = St.Verde,
    onPrimary = St.Fondo,
    primaryContainer = St.Verde.copy(alpha = 0.22f),
    onPrimaryContainer = St.Texto,
    secondary = St.Verde,
    onSecondary = St.Fondo,
    secondaryContainer = St.Verde.copy(alpha = 0.20f),
    onSecondaryContainer = St.Texto,
    tertiary = St.Ambar,
    background = St.Fondo,
    onBackground = St.Texto,
    surface = St.Superficie,
    onSurface = St.Texto,
    surfaceVariant = St.Elevado,
    onSurfaceVariant = St.Tenue,
    surfaceContainerLowest = St.Fondo,
    surfaceContainerLow = St.Superficie,
    surfaceContainer = St.Superficie,
    surfaceContainerHigh = St.Elevado,
    surfaceContainerHighest = St.BordeBoton,
    outline = St.Divisor,
    outlineVariant = St.Divisor,
    error = St.Rojo,
    onError = Color.White
)

@Composable
private fun MetronomePage(
    project: Project,
    onToggleMetronome: () -> Unit,
    onBpm: (Float) -> Unit,
    onBeats: (Int) -> Unit,
    onCountIn: (Int) -> Unit,
    onClickGain: (Float) -> Unit
) {
    val drumsSetTempo = project.tracks.any { it.drums != null }
    val sticksCount = project.tracks.any { t -> t.drums?.let { Drums.leadFrames(it, project.sampleRate) > 0L } == true }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        SheetCard {
            SheetSwitchRow("Metrónomo", project.metronomeOn, { onToggleMetronome() })
        }
        SheetCard("Tempo") {
            Text(
                "${project.bpm.roundToInt()} BPM",
                color = if (drumsSetTempo) St.Tenue else St.Texto,
                fontSize = 38.sp,
                lineHeight = 44.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(-5f to "−5", -1f to "−1", 1f to "+1", 5f to "+5").forEach { (amount, label) ->
                    SheetButton(
                        label,
                        Modifier.weight(1f).heightIn(min = 44.dp),
                        enabled = !drumsSetTempo,
                        padding = 2.dp,
                        onClick = { onBpm(project.bpm + amount) }
                    )
                }
            }
            if (drumsSetTempo) {
                SheetNote("El tempo y el compás los marca la batería. Para cambiarlos usa Editar en su tarjeta; todas las baterías se ajustan juntas.")
            }
        }
        SheetCard("Compás") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().selectableGroup()) {
                listOf(2, 3, 4, 6).forEach { beats ->
                    OptionButton(
                        text = "$beats/4",
                        selected = project.beatsPerBar == beats,
                        enabled = !drumsSetTempo,
                        modifier = Modifier.weight(1f),
                        onClick = { onBeats(beats) }
                    )
                }
            }
        }
        SheetCard("Cuenta previa al grabar") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().selectableGroup()) {
                listOf(0 to "Sin cuenta", 1 to "1 compás", 2 to "2 compases").forEach { (bars, label) ->
                    OptionButton(
                        text = label,
                        selected = project.countInBars == bars,
                        enabled = !sticksCount,
                        modifier = Modifier.weight(1f),
                        onClick = { onCountIn(bars) }
                    )
                }
            }
            if (sticksCount) {
                SheetNote("La batería cuenta con baquetas antes de entrar, así que la cuenta del metrónomo queda apagada. Para usarla, desactiva la cuenta con baquetas en la batería.")
            }
        }
        SheetCard("Volumen del clic") {
            TrackSlider(
                value = project.metronomeGain,
                onValueChange = onClickGain,
                valueRange = 0f..1f,
                enabled = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
internal fun OptionButton(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    padding: Dp = 4.dp,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(10.dp)
    val container = when {
        selected && pressed -> lerp(St.Verde, Color.Black, 0.22f)
        selected -> St.Verde
        !enabled -> St.Tarjeta
        pressed -> St.BordeBoton
        else -> St.Boton
    }
    val border = when {
        selected -> St.Verde
        !enabled -> St.Divisor
        else -> St.BordeBoton
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(container)
            .border(1.dp, border, shape)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                interactionSource = interaction,
                indication = null,
                onClick = { if (!selected) onClick() }
            )
            .padding(horizontal = padding, vertical = 6.dp)
    ) {
        Text(
            text,
            color = when {
                selected -> Color.White
                !enabled -> St.Desactivado
                else -> St.Texto
            },
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            lineHeight = 17.sp
        )
    }
}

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

private fun snapFade(value: Float): Float = if (value < 10f) 0f else (value / 10f).roundToInt() * 10f

private class ToneControls(
    val projectReference: ReferenceTone?,
    val analyzing: Boolean,
    val onReference: (Uri) -> Unit
)

