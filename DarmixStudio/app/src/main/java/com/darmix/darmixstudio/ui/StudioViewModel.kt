package com.darmix.darmixstudio.ui

import android.content.Context
import android.net.Uri
import android.media.AudioManager
import android.os.PowerManager
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.darmix.darmixstudio.DarmixStudioApp
import com.darmix.darmixstudio.audio.AudioRoutes
import com.darmix.darmixstudio.audio.AudioSessionService
import com.darmix.darmixstudio.audio.CalibrationAnalyzer
import com.darmix.darmixstudio.audio.EngineStatus
import com.darmix.darmixstudio.audio.ExportOptions
import com.darmix.darmixstudio.audio.ExportOutcome
import com.darmix.darmixstudio.audio.InputOption
import com.darmix.darmixstudio.audio.NativeEngine
import com.darmix.darmixstudio.audio.ReferenceDecoder
import com.darmix.darmixstudio.audio.TakeResult
import com.darmix.darmixstudio.audio.TunerMode
import com.darmix.darmixstudio.audio.TunerState
import com.darmix.darmixstudio.audio.Tuning
import com.darmix.darmixstudio.audio.WavReader
import com.darmix.darmixstudio.data.EqPreset
import com.darmix.darmixstudio.data.ProcessingInfo
import com.darmix.darmixstudio.data.ProcessingSettings
import com.darmix.darmixstudio.data.Project
import com.darmix.darmixstudio.data.ReferenceTone
import com.darmix.darmixstudio.data.TrackModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToLong

data class Meters(
    val transport: Int = NativeEngine.TRANSPORT_STOPPED,
    val position: Long = 0L,
    val input: Float = 0f,
    val output: Float = 0f
)

enum class CalibrationPhase { Idle, Running, Analyzing }

sealed interface ExportState {
    data object Idle : ExportState
    data object Running : ExportState
    data class Done(val outcome: ExportOutcome) : ExportState
    data class Failed(val reason: String) : ExportState
}

data class StudioUiState(
    val project: Project? = null,
    val loading: Boolean = true,
    val engineReady: Boolean = false,
    val permissionDenied: Boolean = false,
    val cursor: Long = 0L,
    val recordingTrackId: Int? = null,
    val calibration: CalibrationPhase = CalibrationPhase.Idle,
    val message: String? = null,
    val peaks: Map<Int, FloatArray> = emptyMap(),
    val processingTracks: Set<Int> = emptySet(),
    val export: ExportState = ExportState.Idle,
    val inputs: List<InputOption> = emptyList(),
    val selectedInputId: Int = 0,
    val ignoringBatteryOptimizations: Boolean = true,
    val analyzingReference: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false
)

class StudioViewModel(private val app: DarmixStudioApp, private val projectId: String) : ViewModel() {

    private val repository = app.repository
    private val engine = app.engine
    private val audioManager = app.getSystemService(AudioManager::class.java)
    private val powerManager = app.getSystemService(Context.POWER_SERVICE) as PowerManager

    val status: StateFlow<EngineStatus> = engine.status

    private val _ui = MutableStateFlow(StudioUiState())
    val ui: StateFlow<StudioUiState> = _ui.asStateFlow()

    private val _meters = MutableStateFlow(Meters())
    val meters: StateFlow<Meters> = _meters.asStateFlow()

    private val tunerPrefs = app.getSharedPreferences("tuner", Context.MODE_PRIVATE)
    private val _tuner = MutableStateFlow(TunerState(reference = tunerPrefs.getFloat("reference", Tuning.DEFAULT_REFERENCE)))
    val tuner: StateFlow<TunerState> = _tuner.asStateFlow()
    private var tunerJob: Job? = null

    private data class PendingTake(
        val trackId: Int,
        val fileName: String,
        val routeKey: String,
        val correctionFrames: Long,
        val fromFrame: Long,
        val countInFrames: Long,
        val routeGeneration: Long = 0L,
        val restarts: Int = 0
    )

    private data class PunchPlan(val trackId: Int, val from: Long, val to: Long)

    private var pendingTake: PendingTake? = null
    private var pendingPunch: PunchPlan? = null
    private var pollJob: Job? = null
    private var saveJob: Job? = null
    private var calibrationJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var engineOpened = false
    private val processingJobs = mutableMapOf<Int, Job>()
    private val undoStack = ArrayDeque<Project>()
    private val redoStack = ArrayDeque<Project>()
    private var lastHistoryKey = ""
    private var lastHistoryAt = 0L
    private val discardedFiles = mutableSetOf<String>()
    private val processingMutex = Mutex()

    private val project: Project? get() = _ui.value.project
    private val sampleRate: Int get() = project?.sampleRate ?: engine.status.value.sampleRate

    init {
        viewModelScope.launch {
            val loaded = repository.load(projectId)
            _ui.update {
                it.copy(
                    project = loaded,
                    loading = false,
                    ignoringBatteryOptimizations = powerManager.isIgnoringBatteryOptimizations(app.packageName)
                )
            }
        }
    }

    fun onPermissions(granted: Boolean) {
        if (!granted) {
            _ui.update { it.copy(permissionDenied = true) }
            return
        }
        _ui.update { it.copy(permissionDenied = false) }
        if (engineOpened) return
        engineOpened = true
        viewModelScope.launch {
            val current = project ?: repository.load(projectId)
            if (current == null) {
                _ui.update { it.copy(message = "No se encontró el proyecto") }
                return@launch
            }
            AudioSessionService.start(app)
            val result = withContext(Dispatchers.Default) {
                val code = engine.open()
                engine.loadProject(current, repository.takesDir(current.id))
                code
            }
            _ui.update {
                it.copy(
                    project = current,
                    engineReady = result == 0,
                    inputs = AudioRoutes.inputOptions(audioManager),
                    selectedInputId = engine.preferredInputId,
                    message = if (result != 0) "No se pudo iniciar el audio (código $result)" else null
                )
            }
            engine.applyMix(current)
            refreshPeaks(current)
            startPolling()
            current.tracks.filter { it.processing.enabled && !it.processedUpToDate }.forEach { scheduleProcessing(it.id, 0L) }
        }
    }

    fun refreshBatteryState() {
        _ui.update { it.copy(ignoringBatteryOptimizations = powerManager.isIgnoringBatteryOptimizations(app.packageName)) }
    }

    fun dismissMessage() {
        _ui.update { it.copy(message = null) }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            var tick = 0
            var inputLevel = 0f
            var outputLevel = 0f
            var lastTransport = NativeEngine.TRANSPORT_STOPPED
            while (isActive) {
                val transport = NativeEngine.transport()
                val position = NativeEngine.position()
                inputLevel = max(NativeEngine.consumeInputPeak(), inputLevel * 0.82f)
                outputLevel = max(NativeEngine.consumeOutputPeak(), outputLevel * 0.82f)
                _meters.value = Meters(
                    transport = transport,
                    position = if (transport == NativeEngine.TRANSPORT_STOPPED) _ui.value.cursor else position,
                    input = inputLevel,
                    output = outputLevel
                )
                val punch = pendingPunch
                if (punch != null && pendingTake != null && transport == NativeEngine.TRANSPORT_RECORDING &&
                    position > punch.to + sampleRate / 2
                ) {
                    stopRecording()
                }
                if (transport == NativeEngine.TRANSPORT_STOPPED && lastTransport != NativeEngine.TRANSPORT_STOPPED &&
                    pendingTake != null
                ) {
                    finalizeTake()
                }
                val end = project?.endFrame ?: 0L
                val looping = project?.let { it.loopEnabled && it.hasLoop } == true
                if (transport == NativeEngine.TRANSPORT_PLAYING && !looping && end > 0L && position > end + 2L * sampleRate) {
                    NativeEngine.stop()
                }
                lastTransport = transport
                if (++tick % 30 == 0) {
                    if (tick % 90 == 0 && pendingTake == null && !isCalibrating) {
                        launch(Dispatchers.Default) { engine.verifyRoute() }
                    }
                    launch(Dispatchers.Default) { engine.refreshStatus() }
                    val inputs = AudioRoutes.inputOptions(audioManager)
                    if (inputs != _ui.value.inputs) _ui.update { it.copy(inputs = inputs) }
                    val selected = _ui.value.selectedInputId
                    if (selected != 0 && inputs.none { it.id == selected } &&
                        transport == NativeEngine.TRANSPORT_STOPPED && pendingTake == null && !isCalibrating
                    ) {
                        _ui.update { it.copy(selectedInputId = 0) }
                        launch(Dispatchers.Default) { engine.selectInput(0) }
                    }
                }
                delay(33)
            }
        }
    }

    private val isStopped: Boolean get() = NativeEngine.transport() == NativeEngine.TRANSPORT_STOPPED
    private val isCalibrating: Boolean get() = _ui.value.calibration != CalibrationPhase.Idle

    fun togglePlay() {
        if (isStopped && pendingTake == null) play() else stop()
    }

    fun play() {
        val p = project ?: return
        if (!_ui.value.engineReady || isCalibrating || pendingTake != null) return
        engine.applyMetronome(p)
        NativeEngine.play(_ui.value.cursor)
    }

    fun stop() {
        if (isCalibrating) return
        if (pendingTake != null) {
            stopRecording()
            return
        }
        NativeEngine.stop()
    }

    fun seek(frame: Long) {
        val target = max(0L, frame)
        _ui.update { it.copy(cursor = target) }
        if (NativeEngine.transport() == NativeEngine.TRANSPORT_PLAYING) NativeEngine.play(target)
    }

    fun seekBy(seconds: Double) {
        val base = if (isStopped) _ui.value.cursor else NativeEngine.position()
        seek(base + (seconds * sampleRate).roundToLong())
    }

    private val editPosition: Long get() = if (isStopped) _ui.value.cursor else NativeEngine.position()

    fun trimStartHere(id: Int) {
        val track = project?.tracks?.firstOrNull { it.id == id } ?: return
        val minimum = (sampleRate / 10).toLong()
        val relative = (editPosition - track.startFrame).coerceIn(0L, maxOf(0L, track.clipEnd - minimum))
        updateTrack(id) { it.copy(trimStartFrames = relative) }
    }

    fun trimEndHere(id: Int) {
        val track = project?.tracks?.firstOrNull { it.id == id } ?: return
        val minimum = (sampleRate / 10).toLong()
        val relative = (editPosition - track.startFrame).coerceIn(minOf(track.lengthFrames, track.clipStart + minimum), track.lengthFrames)
        updateTrack(id) { it.copy(trimEndFrames = if (relative >= track.lengthFrames) -1L else relative) }
    }

    fun clearTrim(id: Int) = updateTrack(id) { it.copy(trimStartFrames = 0L, trimEndFrames = -1L) }

    fun autoTrim(id: Int, start: Boolean, end: Boolean) {
        val p = project ?: return
        val track = p.tracks.firstOrNull { it.id == id } ?: return
        val dir = repository.takesDir(p.id)
        val active = File(dir, track.activeFileName)
        val file = if (active.exists()) active else File(dir, track.fileName)
        viewModelScope.launch {
            val range = withContext(Dispatchers.Default) { NativeEngine.detectActivity(file.absolutePath) }
            if (range.getOrElse(0) { 0L } != 1L) {
                _ui.update { it.copy(message = "No se detectó guitarra clara en ${track.name}; la pista se dejó igual") }
                return@launch
            }
            val minimumFadeIn = (sampleRate * 0.010).roundToLong()
            val minimumFadeOut = (sampleRate * 0.080).roundToLong()
            updateTrack(id) { t ->
                val detectedEnd = range[2].coerceAtMost(t.lengthFrames)
                t.copy(
                    trimStartFrames = if (start) range[1].coerceIn(0L, t.lengthFrames) else t.trimStartFrames,
                    trimEndFrames = if (end) (if (detectedEnd >= t.lengthFrames) -1L else detectedEnd) else t.trimEndFrames,
                    fadeInFrames = if (start) maxOf(t.fadeInFrames, minimumFadeIn) else t.fadeInFrames,
                    fadeOutFrames = if (end) maxOf(t.fadeOutFrames, minimumFadeOut) else t.fadeOutFrames
                )
            }
            val updated = project?.tracks?.firstOrNull { it.id == id } ?: return@launch
            _ui.update {
                it.copy(
                    message = "Recorte automático en ${updated.name}: se escucha de ${formatTime(updated.visibleStart, sampleRate)} a ${formatTime(updated.visibleEnd, sampleRate)}"
                )
            }
        }
    }

    fun setFadeIn(id: Int, milliseconds: Float) =
        updateTrack(id, "fadein:$id") { it.copy(fadeInFrames = (milliseconds.coerceIn(0f, 5000f) * sampleRate / 1000f).toLong()) }

    fun setFadeOut(id: Int, milliseconds: Float) =
        updateTrack(id, "fadeout:$id") { it.copy(fadeOutFrames = (milliseconds.coerceIn(0f, 5000f) * sampleRate / 1000f).toLong()) }

    private fun updateLoop(transform: (Project) -> Project) {
        updateProject(transform = transform)
        project?.let { engine.applyLoop(it) }
    }

    fun setLoopEnabled(enabled: Boolean) {
        val p = project ?: return
        if (enabled && !p.hasLoop) {
            val start = maxOf(0L, p.snap(editPosition))
            val end = start + maxOf((p.barFrames * 4).roundToLong(), (sampleRate * 2).toLong())
            updateLoop { it.copy(loopEnabled = true, loopStart = start, loopEnd = end) }
        } else {
            updateLoop { it.copy(loopEnabled = enabled) }
        }
    }

    fun setLoopStartHere() {
        val p = project ?: return
        val start = maxOf(0L, p.snap(editPosition))
        val minimum = (sampleRate / 10).toLong()
        val end = if (p.loopEnd - start >= minimum) p.loopEnd else start + maxOf((p.barFrames * 4).roundToLong(), minimum)
        updateLoop { it.copy(loopStart = start, loopEnd = end, loopEnabled = true) }
    }

    fun setLoopEndHere() {
        val p = project ?: return
        val end = p.snap(editPosition)
        val minimum = (sampleRate / 10).toLong()
        val start = if (end - p.loopStart >= minimum) p.loopStart else maxOf(0L, end - maxOf((p.barFrames * 4).roundToLong(), minimum))
        if (end - start < minimum) return
        updateLoop { it.copy(loopStart = start, loopEnd = end, loopEnabled = true) }
    }

    fun loopTrack(id: Int) {
        val track = project?.tracks?.firstOrNull { it.id == id } ?: return
        updateLoop { it.copy(loopStart = maxOf(0L, track.visibleStart), loopEnd = track.visibleEnd, loopEnabled = true) }
    }

    fun toggleSnap() = updateProject { it.copy(snapToGrid = !it.snapToGrid) }

    fun toggleRecord() {
        if (pendingTake != null) stopRecording() else startRecording()
    }

    private fun startRecording() {
        val p = project ?: return
        val countIn = if (p.countInBars > 0) (p.countInBars * p.beatsPerBar * p.beatFrames).roundToLong() else 0L
        beginTake(_ui.value.cursor, countIn, p.nextTrackId)
    }

    private fun beginTake(from: Long, countIn: Long, label: Int): Boolean {
        val p = project ?: return false
        if (!_ui.value.engineReady || isCalibrating || !isStopped) return false
        if (_tuner.value.active) setTunerActive(false)
        val status = engine.status.value
        val trackId = p.nextTrackId
        val fileName = "take_${trackId}_${System.currentTimeMillis()}.wav"
        val file = repository.takeFile(p.id, fileName)
        engine.applyMetronome(p)
        if (!NativeEngine.beginRecording(file.absolutePath, from, countIn)) {
            _ui.update { it.copy(message = "No se pudo iniciar la grabación") }
            return false
        }
        pendingTake = PendingTake(
            trackId,
            fileName,
            status.routeKey,
            status.correctionFrames ?: 0L,
            from,
            countIn,
            engine.routeGeneration,
            NativeEngine.restartCount()
        )
        acquireWakeLock()
        _ui.update { it.copy(recordingTrackId = label, message = null) }
        return true
    }

    fun setTunerActive(active: Boolean) {
        tunerJob?.cancel()
        tunerJob = null
        NativeEngine.setReferenceTone(false, 0f)
        val p = project
        val tuning = Tuning.find(p?.tuningId ?: Tuning.STANDARD.id, p?.customTuning)
        val base = _tuner.value.copy(
            active = active,
            listening = false,
            tuning = tuning,
            tonePlaying = false,
            tunedStrings = if (_tuner.value.tuning == tuning) _tuner.value.tunedStrings else emptySet(),
            selectedString = _tuner.value.selectedString.coerceIn(0, 5)
        )
        _tuner.value = base
        if (!active) return
        tunerJob = viewModelScope.launch(Dispatchers.Default) {
            val window = ArrayDeque<Float>()
            var stableFrequency = 0f
            var smoothed = 0f
            var lastHeard = 0L
            var holdString = -1
            var holdSince = 0L
            while (isActive) {
                val reading = NativeEngine.tunerReading()
                val now = SystemClock.elapsedRealtime()
                val state = _tuner.value
                if (reading.getOrElse(0) { 0f } >= 0.5f) {
                    lastHeard = now
                    var frequency = reading[1]
                    val onsetAge = reading.getOrElse(4) { 1000f }
                    if (stableFrequency > 0f) {
                        for (factor in floatArrayOf(2f, 3f, 0.5f)) {
                            if (kotlin.math.abs(Tuning.cents(frequency, stableFrequency * factor)) < 35f) {
                                frequency /= factor
                                break
                            }
                        }
                    }
                    val detectedMidi = Tuning.nearestMidi(frequency, state.reference)
                    if (onsetAge < TUNER_SETTLE_MS) {
                        window.clear()
                        smoothed = 0f
                        _tuner.value = state.copy(
                            listening = true,
                            settling = true,
                            note = Tuning.solfege(detectedMidi),
                            letter = Tuning.letter(detectedMidi),
                            octave = Tuning.octave(detectedMidi)
                        )
                        delay(30)
                        continue
                    }
                    val last = window.lastOrNull()
                    if (last != null && kotlin.math.abs(Tuning.cents(frequency, last)) > 40f) window.clear()
                    window.addLast(frequency)
                    while (window.size > 6) window.removeFirst()
                    val spread = if (window.size >= 2) Tuning.cents(window.max(), window.min()) else Float.MAX_VALUE
                    val stable = window.size >= 4 && spread <= TUNER_STABLE_SPREAD
                    val shown = if (stable) {
                        val average = window.average().toFloat()
                        smoothed = if (smoothed <= 0f || kotlin.math.abs(Tuning.cents(average, smoothed)) > 12f) {
                            average
                        } else {
                            smoothed + 0.4f * (average - smoothed)
                        }
                        smoothed
                    } else {
                        frequency
                    }
                    if (stable) stableFrequency = shown
                    val shownMidi = Tuning.nearestMidi(shown, state.reference)
                    var activeString: Int? = null
                    val target = when (state.mode) {
                        TunerMode.Chromatic -> Tuning.frequency(shownMidi, state.reference)
                        TunerMode.Fixed -> {
                            activeString = state.selectedString
                            Tuning.frequency(state.tuning.strings[state.selectedString], state.reference)
                        }
                        TunerMode.Auto -> {
                            val (index, distance) = Tuning.nearestString(shown, state.tuning, state.reference)
                            val previous = state.activeString
                            val keep = previous != null && previous != index && kotlin.math.abs(
                                Tuning.cents(shown, Tuning.frequency(state.tuning.strings[previous], state.reference))
                            ) <= kotlin.math.abs(distance) + 80f
                            val chosen = if (keep) previous!! else index
                            val chosenDistance = Tuning.cents(shown, Tuning.frequency(state.tuning.strings[chosen], state.reference))
                            if (kotlin.math.abs(chosenDistance) <= 350f) {
                                activeString = chosen
                                Tuning.frequency(state.tuning.strings[chosen], state.reference)
                            } else {
                                Tuning.frequency(shownMidi, state.reference)
                            }
                        }
                    }
                    val cents = Tuning.cents(shown, target)
                    var tuned = state.tunedStrings
                    if (activeString != null && stable) {
                        if (kotlin.math.abs(cents) <= Tuning.IN_TUNE_CENTS) {
                            if (holdString != activeString) {
                                holdString = activeString
                                holdSince = now
                            } else if (now - holdSince >= 600L) {
                                tuned = tuned + activeString
                            }
                        } else {
                            if (holdString == activeString) holdString = -1
                            if (kotlin.math.abs(cents) > 8f) tuned = tuned - activeString
                        }
                    }
                    _tuner.value = state.copy(
                        listening = true,
                        settling = !stable,
                        frequency = shown,
                        note = Tuning.solfege(shownMidi),
                        letter = Tuning.letter(shownMidi),
                        octave = Tuning.octave(shownMidi),
                        cents = cents,
                        activeString = activeString,
                        targetFrequency = target,
                        tunedStrings = tuned
                    )
                } else if (now - lastHeard > 800L && state.listening) {
                    window.clear()
                    stableFrequency = 0f
                    smoothed = 0f
                    holdString = -1
                    _tuner.value = state.copy(listening = false, settling = false)
                }
                delay(30)
            }
        }
    }

    fun adjustTunerReference(delta: Float) {
        val reference = (_tuner.value.reference + delta).coerceIn(430f, 450f)
        tunerPrefs.edit().putFloat("reference", reference).apply()
        _tuner.value = _tuner.value.copy(reference = reference, tunedStrings = emptySet())
        refreshTone()
    }

    fun selectTuning(id: String, custom: List<Int>? = null) {
        val tuning = Tuning.find(id, custom)
        updateProject(history = null) { it.copy(tuningId = tuning.id, customTuning = if (tuning.id == Tuning.CUSTOM_ID) tuning.strings else it.customTuning) }
        _tuner.value = _tuner.value.copy(tuning = tuning, tunedStrings = emptySet(), activeString = null)
        refreshTone()
    }

    fun setTunerMode(mode: TunerMode) {
        _tuner.value = _tuner.value.copy(mode = mode, activeString = null)
        refreshTone()
    }

    fun selectTunerString(index: Int) {
        _tuner.value = _tuner.value.copy(selectedString = index.coerceIn(0, 5), mode = TunerMode.Fixed)
        refreshTone()
    }

    fun toggleReferenceTone() {
        if (pendingTake != null) return
        _tuner.value = _tuner.value.copy(tonePlaying = !_tuner.value.tonePlaying)
        refreshTone()
    }

    private fun refreshTone() {
        val state = _tuner.value
        val midi = state.tuning.strings[state.selectedString.coerceIn(0, 5)]
        NativeEngine.setReferenceTone(state.active && state.tonePlaying, Tuning.frequency(midi, state.reference))
    }

    fun punchRecord(id: Int) {
        val p = project ?: return
        val track = p.tracks.firstOrNull { it.id == id } ?: return
        if (pendingTake != null || !isStopped || isCalibrating) return
        if (!p.hasLoop) {
            _ui.update { it.copy(message = "Marca primero la sección con el bucle en la línea de tiempo") }
            return
        }
        val preroll = maxOf((p.barFrames * 2).roundToLong(), 2L * sampleRate)
        val startAt = maxOf(0L, p.loopStart - preroll)
        val speaker = engine.status.value.outputIsSpeaker
        val gap = if (speaker) (sampleRate * 0.25).roundToLong() else 0L
        val fade = if (speaker) (sampleRate * 0.15).roundToLong() else (sampleRate * 0.03).roundToLong()
        val audibleUntil = (p.loopStart - gap - track.startFrame).coerceIn(track.clipStart, track.clipEnd)
        NativeEngine.setTrackEdit(
            track.id,
            track.clipStart,
            audibleUntil,
            minOf(track.fadeInFrames, maxOf(0L, audibleUntil - track.clipStart)),
            minOf(fade, maxOf(0L, audibleUntil - track.clipStart))
        )
        _ui.update { it.copy(cursor = startAt) }
        pendingPunch = PunchPlan(id, p.loopStart, p.loopEnd)
        if (!beginTake(startAt, 0L, id)) {
            pendingPunch = null
            engine.applyTrack(track)
            return
        }
        if (speaker) {
            _ui.update {
                it.copy(
                    message = "Estás usando la bocina: su sonido entra al micrófono. Para regrabar secciones sin rastros de la toma anterior, usa audífonos."
                )
            }
        }
    }

    private suspend fun finishPunch(p: Project, take: PendingTake, insertStart: Long, punch: PunchPlan) {
        val dir = repository.takesDir(p.id)
        val insert = File(dir, take.fileName)
        val base = p.tracks.firstOrNull { it.id == punch.trackId }
        if (base == null) {
            insert.delete()
            return
        }
        val outName = "take_${base.id}_comp_${System.currentTimeMillis()}.wav"
        val fade = (sampleRate * 0.02).roundToLong()
        val result = withContext(Dispatchers.IO) {
            NativeEngine.punchComposite(
                File(dir, base.fileName).absolutePath,
                base.startFrame,
                insert.absolutePath,
                insertStart,
                punch.from,
                punch.to,
                fade,
                File(dir, outName).absolutePath
            ).also { insert.delete() }
        }
        if (result.getOrElse(0) { 0L } != 1L) {
            engine.applyTrack(base)
            _ui.update { it.copy(message = "La toma no cubrió la sección marcada y se descartó") }
            return
        }
        val newStart = result[1]
        val shift = base.startFrame - newStart
        discardedFiles += base.fileName
        base.processedFileName?.let { discardedFiles += it }
        updateProject { proj ->
            proj.copy(
                nextTrackId = maxOf(proj.nextTrackId, take.trackId + 1),
                tracks = proj.tracks.map { t ->
                    if (t.id != base.id) t else t.copy(
                        fileName = outName,
                        startFrame = newStart,
                        lengthFrames = result[2],
                        measuredStartFrame = t.measuredStartFrame - shift,
                        prerollFrames = if (shift > 0L) 0L else t.prerollFrames,
                        trimStartFrames = if (t.trimStartFrames > 0L) t.trimStartFrames + shift else 0L,
                        trimEndFrames = if (t.trimEndFrames >= 0L) t.trimEndFrames + shift else -1L,
                        processedFileName = null,
                        processedSignature = null,
                        processingInfo = null
                    )
                }
            )
        }
        val updated = project?.tracks?.firstOrNull { it.id == base.id } ?: return
        withContext(Dispatchers.IO) { engine.loadTrack(updated, dir) }
        project?.let { refreshPeaks(it) }
        scheduleProcessing(updated.id, 0L)
        _ui.update {
            it.copy(
                message = "Sección regrabada en ${updated.name}: ${formatTime(punch.from, sampleRate)} – ${formatTime(punch.to, sampleRate)}"
            )
        }
    }

    private fun stopRecording() {
        NativeEngine.stop()
        finalizeTake()
    }

    private fun finalizeTake() {
        val take = pendingTake ?: return
        pendingTake = null
        val punch = pendingPunch
        pendingPunch = null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { TakeResult.from(NativeEngine.finishRecording()) }
            releaseWakeLock()
            _ui.update { it.copy(recordingTrackId = null) }
            val p = project ?: return@launch
            val file = repository.takeFile(p.id, take.fileName)
            if (!result.valid || result.lengthFrames < p.sampleRate / 4) {
                file.delete()
                punch?.let { plan -> p.tracks.firstOrNull { it.id == plan.trackId }?.let { engine.applyTrack(it) } }
                _ui.update { it.copy(message = "La toma quedó vacía o fue demasiado corta y se descartó") }
                return@launch
            }
            val start = result.startFrame + take.correctionFrames
            if (punch != null) {
                finishPunch(p, take, start, punch)
                return@launch
            }
            val track = TrackModel(
                id = take.trackId,
                name = "Pista ${take.trackId}",
                fileName = take.fileName,
                startFrame = start,
                lengthFrames = result.lengthFrames,
                routeKey = take.routeKey,
                measuredStartFrame = result.startFrame,
                appliedCorrectionFrames = take.correctionFrames,
                timestampBased = result.timestampBased,
                prerollFrames = max(0L, take.fromFrame - start),
                processing = ProcessingSettings(enabled = true, matchReference = p.referenceTone)
            )
            val loaded = withContext(Dispatchers.IO) { engine.loadTrack(track, repository.takesDir(p.id)) }
            if (!loaded) {
                _ui.update { it.copy(message = "No se pudo cargar la toma grabada") }
                return@launch
            }
            recordHistory("")
            val latest = project ?: p
            val saved = repository.save(latest.copy(tracks = latest.tracks + track, nextTrackId = take.trackId + 1))
            val compensationMs = (take.fromFrame - take.countInFrames - start) * 1000.0 / p.sampleRate
            val method = if (result.timestampBased) "marcas de tiempo del sistema" else "estimación de latencia"
            val calibrated = if (take.correctionFrames != 0L) " + calibración" else ""
            val overruns = if (result.overruns > 0) " Se perdieron datos ${result.overruns} veces." else ""
            val routeChanged = engine.routeGeneration != take.routeGeneration || NativeEngine.restartCount() != take.restarts
            val routeWarning = if (routeChanged) " La salida de audio cambió durante la toma: revisa que esté sincronizada y ajústala con los botones de ms si hace falta." else ""
            _ui.update {
                it.copy(
                    project = saved,
                    message = "Toma guardada. Compensación ≈ ${"%.1f".format(compensationMs)} ms ($method$calibrated).$overruns$routeWarning"
                )
            }
            refreshPeaks(saved)
            scheduleProcessing(track.id, 0L)
        }
    }

    private fun scheduleProcessing(id: Int, delayMs: Long) {
        processingJobs[id]?.cancel()
        processingJobs[id] = viewModelScope.launch {
            delay(delayMs)
            processNow(id)
        }
    }

    private suspend fun processNow(id: Int) {
        val p = project ?: return
        val track = p.tracks.firstOrNull { it.id == id } ?: return
        val dir = repository.takesDir(p.id)
        if (!track.processing.enabled || track.processedUpToDate) {
            withContext(Dispatchers.IO) { engine.loadTrack(track, dir) }
            project?.let { refreshPeaks(it) }
            return
        }
        _ui.update { it.copy(processingTracks = it.processingTracks + id) }
        val settings = track.processing
        val outName = "${track.fileName.removeSuffix(".wav")}_proc.wav"
        val stats = try {
            runProcessing(dir, track, settings, outName)
        } finally {
            _ui.update { it.copy(processingTracks = it.processingTracks - id) }
        }
        handleProcessed(id, dir, settings, outName, stats)
    }

    private suspend fun runProcessing(dir: File, track: TrackModel, settings: ProcessingSettings, outName: String): FloatArray =
        withContext(Dispatchers.Default) {
            processingMutex.withLock {
                val temp = File(dir, "$outName.tmp")
                val result = NativeEngine.processTake(
                    File(dir, track.fileName).absolutePath,
                    temp.absolutePath,
                    settings.toNative(track.prerollFrames)
                )
                if (result.getOrElse(0) { 0f } >= 0.5f) {
                    val target = File(dir, outName)
                    if (!temp.renameTo(target)) {
                        target.delete()
                        temp.renameTo(target)
                    }
                } else {
                    temp.delete()
                }
                result
            }
        }

    private suspend fun handleProcessed(id: Int, dir: File, settings: ProcessingSettings, outName: String, stats: FloatArray) {
        if (stats.getOrElse(0) { 0f } < 0.5f) {
            _ui.update { it.copy(message = "No se pudo procesar el audio de la pista") }
            return
        }
        val info = ProcessingInfo(
            noiseBeforeDb = stats.getOrElse(1) { -120f },
            noiseAfterDb = stats.getOrElse(2) { -120f },
            gainDb = stats.getOrElse(4) { 0f },
            profileFromPreroll = stats.getOrElse(5) { 0f } >= 0.5f,
            loudnessLufs = stats.getOrElse(6) { -120f },
            adaptiveNoise = stats.getOrElse(7) { 0f } >= 0.5f,
            matchApplied = stats.getOrElse(8) { 0f } >= 0.5f,
            matchBoostDb = stats.getOrElse(9) { 0f },
            matchCutDb = stats.getOrElse(10) { 0f },
            dereverbDb = stats.getOrElse(11) { 0f }
        )
        var current: TrackModel? = null
        project?.tracks?.firstOrNull { it.id == id }?.processedFileName?.let { previous ->
            if (previous != outName) discardedFiles += previous
        }
        updateProject(history = null) { proj ->
            proj.copy(tracks = proj.tracks.map {
                if (it.id == id) {
                    it.copy(
                        processedFileName = outName,
                        processedSignature = settings.signature,
                        processingInfo = info,
                        processedRevision = ProcessingSettings.REVISION
                    )
                        .also { updated -> current = updated }
                } else it
            })
        }
        val latest = current ?: return
        if (latest.processing.enabled && latest.processedUpToDate) {
            withContext(Dispatchers.IO) { engine.loadTrack(latest, dir) }
            project?.let { refreshPeaks(it) }
        } else if (latest.processing.enabled) {
            scheduleProcessing(id, 0L)
        }
    }

    fun setProcessingEnabled(id: Int, enabled: Boolean) {
        updateTrack(id) { it.copy(processing = it.processing.copy(enabled = enabled)) }
        scheduleProcessing(id, 0L)
    }

    fun updateProcessing(id: Int, transform: (ProcessingSettings) -> ProcessingSettings) {
        updateTrack(id, "sound:$id") { it.copy(processing = transform(it.processing)) }
        scheduleProcessing(id, 650L)
    }

    fun applyPreset(id: Int, preset: EqPreset) = updateProcessing(id) { it.withPreset(preset) }

    fun chooseReference(id: Int, uri: Uri) {
        if (_ui.value.analyzingReference) return
        _ui.update { it.copy(analyzingReference = true) }
        viewModelScope.launch {
            val tone = withContext(Dispatchers.Default) {
                val decoded = ReferenceDecoder.decode(app, uri) ?: return@withContext null
                val curve = NativeEngine.analyzeReference(decoded.samples, decoded.sampleRate)
                if (curve.isEmpty()) null else ReferenceTone(decoded.name, curve.toList())
            }
            _ui.update { it.copy(analyzingReference = false) }
            if (tone == null) {
                _ui.update { it.copy(message = "No se pudo leer ese audio. Prueba con un MP3, M4A, WAV u OGG de al menos unos segundos") }
                return@launch
            }
            updateProject(history = null) { it.copy(referenceTone = tone) }
            updateProcessing(id) { it.copy(matchReference = tone, matchAmount = if (it.matchAmount < 0.05f) ProcessingSettings.DEFAULT_MATCH else it.matchAmount) }
            _ui.update { it.copy(message = "Referencia «${tone.name}» analizada") }
        }
    }

    fun applyToneToAll(id: Int) {
        val p = project ?: return
        val source = p.tracks.firstOrNull { it.id == id }?.processing ?: return
        val targets = p.tracks.filter { it.id != id }.map { it.id }
        updateProject { proj ->
            proj.copy(tracks = proj.tracks.map { track ->
                if (track.id == id) track else track.copy(
                    processing = track.processing.copy(
                        matchAmount = source.matchAmount,
                        matchReference = source.matchReference,
                        dereverbAmount = source.dereverbAmount,
                        silenceDb = source.silenceDb
                    )
                )
            })
        }
        targets.forEach { scheduleProcessing(it, 300L) }
        _ui.update { it.copy(message = "Tono aplicado a todas las pistas") }
    }

    fun setTrackSend(id: Int, send: Float) = updateTrack(id, "send:$id") { it.copy(send = send.coerceIn(0f, 1f)) }

    fun setReverbType(type: Int) {
        val current = project ?: return
        if (current.reverbType == type) return
        updateProject {
            if (type == Project.REVERB_OFF) it.copy(reverbType = type)
            else it.copy(reverbType = type, reverbAmount = Project.defaultReverbAmount(type))
        }
        project?.let { engine.applyMix(it) }
    }

    fun setReverbAmount(amount: Float) {
        updateProject(history = "reverb") { it.copy(reverbAmount = amount.coerceIn(0f, 1.5f)) }
        project?.let { engine.applyMix(it) }
    }

    fun export(options: ExportOptions) {
        val p = project ?: return
        if (_ui.value.export == ExportState.Running) return
        if (p.tracks.isEmpty()) {
            _ui.update { it.copy(export = ExportState.Failed("No hay pistas para exportar")) }
            return
        }
        if (pendingTake != null || isCalibrating) return
        NativeEngine.stop()
        _ui.update { it.copy(export = ExportState.Running) }
        viewModelScope.launch {
            processingJobs.values.toList().forEach { it.join() }
            val latest = project ?: p
            val tail = if (latest.reverbType == Project.REVERB_OFF) latest.sampleRate / 2L else (latest.sampleRate * 2.8).toLong()
            val outcome = runCatching { app.exporter.export(latest, options, tail) }.getOrNull()
            _ui.update {
                it.copy(export = if (outcome != null) ExportState.Done(outcome) else ExportState.Failed("No se pudo exportar la mezcla"))
            }
        }
    }

    fun dismissExport() {
        _ui.update { it.copy(export = ExportState.Idle) }
    }

    private fun refreshPeaks(p: Project) {
        viewModelScope.launch {
            val peaks = withContext(Dispatchers.Default) {
                p.tracks.associate { it.id to NativeEngine.trackPeaks(it.id, PEAK_BUCKETS) }
            }
            _ui.update { it.copy(peaks = peaks) }
        }
    }

    private fun recordHistory(key: String) {
        val current = project ?: return
        val now = SystemClock.elapsedRealtime()
        if (key.isNotEmpty() && key == lastHistoryKey && now - lastHistoryAt < HISTORY_MERGE_MS) {
            lastHistoryAt = now
            return
        }
        undoStack.addLast(current)
        while (undoStack.size > HISTORY_LIMIT) undoStack.removeFirst()
        redoStack.clear()
        lastHistoryKey = key
        lastHistoryAt = now
        publishHistory()
    }

    private fun publishHistory() {
        _ui.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty()) }
    }

    fun undo() {
        if (pendingTake != null || isCalibrating) return
        val current = project ?: return
        val target = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(current)
        restore(current, target)
    }

    fun redo() {
        if (pendingTake != null || isCalibrating) return
        val current = project ?: return
        val target = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(current)
        restore(current, target)
    }

    private fun restore(current: Project, target: Project) {
        lastHistoryKey = ""
        val merged = target.copy(
            nextTrackId = maxOf(target.nextTrackId, current.nextTrackId),
            tracks = target.tracks.map { t ->
                val live = current.tracks.firstOrNull { it.id == t.id } ?: return@map t
                if (live.fileName != t.fileName) return@map t
                t.copy(
                    processedFileName = live.processedFileName,
                    processedSignature = live.processedSignature,
                    processingInfo = live.processingInfo,
                    processedRevision = live.processedRevision
                )
            }
        )
        val removed = current.tracks.filter { c -> merged.tracks.none { it.id == c.id } }
        val added = merged.tracks.filter { m -> current.tracks.none { it.id == m.id } }
        val reload = merged.tracks.filter { m ->
            current.tracks.firstOrNull { it.id == m.id }?.let { it.activeFileName != m.activeFileName } == true
        }
        removed.forEach { track ->
            processingJobs.remove(track.id)?.cancel()
            NativeEngine.removeTrack(track.id)
            discardedFiles += track.fileName
            track.processedFileName?.let { discardedFiles += it }
        }
        added.forEach { track ->
            discardedFiles -= track.fileName
            track.processedFileName?.let { discardedFiles -= it }
        }
        _ui.update {
            it.copy(
                project = merged,
                peaks = it.peaks - removed.map { t -> t.id }.toSet(),
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        merged.tracks.forEach { engine.applyTrack(it) }
        engine.applyMix(merged)
        engine.applyLoop(merged)
        applyMetronome()
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(350)
            repository.save(merged)
        }
        viewModelScope.launch {
            val dir = repository.takesDir(merged.id)
            withContext(Dispatchers.IO) { (added + reload).forEach { engine.loadTrack(it, dir) } }
            project?.let { refreshPeaks(it) }
            merged.tracks.filter { it.processing.enabled && !it.processedUpToDate }.forEach { scheduleProcessing(it.id, 0L) }
        }
    }

    private fun updateProject(persist: Boolean = true, history: String? = "", transform: (Project) -> Project) {
        val current = project ?: return
        if (history != null) recordHistory(history)
        val updated = transform(current)
        _ui.update { it.copy(project = updated) }
        if (persist) {
            saveJob?.cancel()
            saveJob = viewModelScope.launch {
                delay(350)
                repository.save(updated)
            }
        }
    }

    private fun updateTrack(id: Int, history: String = "", transform: (TrackModel) -> TrackModel) {
        updateProject(history = history) { p ->
            val tracks = p.tracks.map { if (it.id == id) transform(it) else it }
            tracks.firstOrNull { it.id == id }?.let { engine.applyTrack(it) }
            p.copy(tracks = tracks)
        }
    }

    fun setTrackGain(id: Int, gainDb: Float) = updateTrack(id, "gain:$id") { it.copy(gainDb = gainDb.coerceIn(-36f, 12f)) }

    fun setTrackPan(id: Int, pan: Float) = updateTrack(id, "pan:$id") { it.copy(pan = pan.coerceIn(-1f, 1f)) }

    fun toggleMute(id: Int) = updateTrack(id) { it.copy(mute = !it.mute) }

    fun toggleSolo(id: Int) = updateTrack(id) { it.copy(solo = !it.solo) }

    fun nudgeTrack(id: Int, milliseconds: Double) = updateTrack(id) {
        it.copy(startFrame = it.startFrame + (milliseconds * sampleRate / 1000.0).roundToLong())
    }

    fun resetTrackOffset(id: Int) = updateTrack(id) {
        it.copy(startFrame = it.measuredStartFrame + it.appliedCorrectionFrames)
    }

    fun renameTrack(id: Int, name: String) = updateTrack(id) { it.copy(name = name.trim().ifEmpty { it.name }) }

    fun deleteTrack(id: Int) {
        val p = project ?: return
        val track = p.tracks.firstOrNull { it.id == id } ?: return
        NativeEngine.removeTrack(id)
        processingJobs.remove(id)?.cancel()
        discardedFiles += track.fileName
        track.processedFileName?.let { discardedFiles += it }
        updateProject { it.copy(tracks = it.tracks.filter { t -> t.id != id }) }
        _ui.update { it.copy(peaks = it.peaks - id) }
    }

    fun setBpm(bpm: Float) = updateProject(history = "bpm") { it.copy(bpm = bpm.coerceIn(30f, 300f)) }.also { applyMetronome() }

    fun setBeatsPerBar(beats: Int) = updateProject { it.copy(beatsPerBar = beats.coerceIn(1, 12)) }.also { applyMetronome() }

    fun toggleMetronome() = updateProject { it.copy(metronomeOn = !it.metronomeOn) }.also { applyMetronome() }

    fun setMetronomeGain(gain: Float) = updateProject(history = "click") { it.copy(metronomeGain = gain.coerceIn(0f, 1f)) }.also { applyMetronome() }

    fun setCountInBars(bars: Int) = updateProject { it.copy(countInBars = bars.coerceIn(0, 4)) }

    private fun applyMetronome() {
        if (isCalibrating) return
        project?.let { engine.applyMetronome(it) }
    }

    fun selectInput(id: Int) {
        if (!isStopped || pendingTake != null || isCalibrating) {
            _ui.update { it.copy(message = "Detén la reproducción antes de cambiar el micrófono") }
            return
        }
        _ui.update { it.copy(selectedInputId = id) }
        viewModelScope.launch(Dispatchers.Default) { engine.selectInput(id) }
    }

    fun startCalibration() {
        if (!_ui.value.engineReady || pendingTake != null || !isStopped || isCalibrating) return
        if (engine.status.value.settling) {
            _ui.update { it.copy(message = "La salida de audio está cambiando. Espera un par de segundos y vuelve a calibrar.") }
            return
        }
        val routeAtStart = engine.status.value.routeKey
        val outputAtStart = engine.status.value.outputName
        val generationAtStart = engine.routeGeneration
        val restartsAtStart = NativeEngine.restartCount()
        val sr = engine.status.value.sampleRate
        val beat = CalibrationAnalyzer.beatFrames(sr)
        val file = File(app.cacheDir, "calibration.wav")
        val countIn = (CalibrationAnalyzer.COUNT_IN_BEATS * beat).roundToLong()
        NativeEngine.setMetronome(true, CalibrationAnalyzer.BPM, CalibrationAnalyzer.BEATS_PER_BAR, 0.7f)
        if (!NativeEngine.beginRecording(file.absolutePath, 0L, countIn)) {
            project?.let { engine.applyMetronome(it) }
            _ui.update { it.copy(message = "No se pudo iniciar la calibración") }
            return
        }
        acquireWakeLock()
        _ui.update { it.copy(calibration = CalibrationPhase.Running, message = null) }
        calibrationJob = viewModelScope.launch {
            val startDeadline = SystemClock.elapsedRealtime() + 3000
            while (isActive && NativeEngine.transport() != NativeEngine.TRANSPORT_RECORDING &&
                SystemClock.elapsedRealtime() < startDeadline
            ) delay(10)
            val end = (CalibrationAnalyzer.CLICKS * beat + beat * 0.6).roundToLong()
            val deadline = SystemClock.elapsedRealtime() + 30000
            while (isActive && NativeEngine.transport() == NativeEngine.TRANSPORT_RECORDING &&
                NativeEngine.position() < end && SystemClock.elapsedRealtime() < deadline
            ) delay(20)
            NativeEngine.stop()
            _ui.update { it.copy(calibration = CalibrationPhase.Analyzing) }
            val result = withContext(Dispatchers.IO) { TakeResult.from(NativeEngine.finishRecording()) }
            releaseWakeLock()
            project?.let { engine.applyMetronome(it) }
            val analysis = if (result.valid) withContext(Dispatchers.Default) {
                WavReader.readMono(file)?.let { CalibrationAnalyzer.analyze(it, result.startFrame, sr) }
            } else null
            file.delete()
            val routeChanged = engine.routeGeneration != generationAtStart || NativeEngine.restartCount() != restartsAtStart
            val message = if (routeChanged) {
                "La salida de audio cambió durante la calibración (se conectó o desconectó un dispositivo). No se guardó nada; vuelve a calibrar con la salida que vas a usar."
            } else if (analysis == null) {
                "No se pudo leer la grabación de calibración. Inténtalo de nuevo."
            } else {
                val correction = analysis.correctionFrames
                if (correction == null) {
                    "Solo se detectaron ${analysis.detected} de ${analysis.total} golpes. Da golpes más marcados, acerca la guitarra al micrófono o usa el modo con el audífono junto al micrófono."
                } else {
                    engine.saveCalibrationFor(routeAtStart, correction)
                    val ms = correction * 1000.0 / sr
                    val spread = analysis.spreadMs?.let { ", dispersión ${"%.1f".format(it)} ms" } ?: ""
                    "Calibración guardada para $outputAtStart: ajuste ${"%+.1f".format(ms)} ms, ${analysis.detected}/${analysis.total} detectados$spread"
                }
            }
            _ui.update { it.copy(calibration = CalibrationPhase.Idle, message = message) }
        }
    }

    fun cancelCalibration() {
        if (!isCalibrating) return
        calibrationJob?.cancel()
        NativeEngine.stop()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { NativeEngine.finishRecording() }
            File(app.cacheDir, "calibration.wav").delete()
            releaseWakeLock()
            project?.let { engine.applyMetronome(it) }
            _ui.update { it.copy(calibration = CalibrationPhase.Idle) }
        }
    }

    fun adjustRouteCalibration(milliseconds: Double) {
        engine.adjustCalibration((milliseconds * engine.status.value.sampleRate / 1000.0).roundToLong())
    }

    fun adoptTrackOffset(id: Int) {
        val track = project?.tracks?.firstOrNull { it.id == id } ?: return
        val correction = track.appliedCorrectionFrames + track.manualOffsetFrames
        engine.saveCalibrationFor(track.routeKey, correction)
        val ms = correction * 1000.0 / sampleRate
        _ui.update { it.copy(message = "Ajuste de ${"%+.1f".format(ms)} ms guardado para la ruta con la que se grabó \"${track.name}\". Las próximas tomas con esa ruta ya saldrán sincronizadas.") }
    }

    fun clearCalibration() {
        if (isCalibrating || pendingTake != null) return
        val output = engine.status.value.outputName
        engine.clearCalibration()
        _ui.update { it.copy(message = "Calibración eliminada para $output. Las demás salidas conservan la suya.") }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DarmixStudio:session").apply {
            setReferenceCounted(false)
            acquire(3 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    override fun onCleared() {
        pollJob?.cancel()
        calibrationJob?.cancel()
        tunerJob?.cancel()
        NativeEngine.setReferenceTone(false, 0f)
        val take = pendingTake
        pendingTake = null
        val current = project
        if (take != null || isCalibrating || NativeEngine.recordingPending()) {
            NativeEngine.stop()
            val result = TakeResult.from(NativeEngine.finishRecording())
            File(app.cacheDir, "calibration.wav").delete()
            if (take != null && current != null) {
                val file = repository.takeFile(current.id, take.fileName)
                if (result.valid && result.lengthFrames >= current.sampleRate / 4) {
                    val start = result.startFrame + take.correctionFrames
                    val track = TrackModel(
                        id = take.trackId,
                        name = "Pista ${take.trackId}",
                        fileName = take.fileName,
                        startFrame = start,
                        lengthFrames = result.lengthFrames,
                        routeKey = take.routeKey,
                        measuredStartFrame = result.startFrame,
                        appliedCorrectionFrames = take.correctionFrames,
                        timestampBased = result.timestampBased,
                        prerollFrames = max(0L, take.fromFrame - start),
                        processing = ProcessingSettings(enabled = true, matchReference = current.referenceTone)
                    )
                    val updated = current.copy(tracks = current.tracks + track, nextTrackId = take.trackId + 1)
                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { repository.save(updated) }
                } else {
                    file.delete()
                }
            }
        } else if (current != null) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { repository.save(current) }
        }
        val finalProject = current
        if (finalProject != null && discardedFiles.isNotEmpty()) {
            val keep = finalProject.tracks.flatMap { listOfNotNull(it.fileName, it.processedFileName) }.toSet()
            val doomed = discardedFiles - keep
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                doomed.forEach { repository.takeFile(finalProject.id, it).delete() }
            }
        }
        NativeEngine.stop()
        if (engineOpened) engine.close()
        AudioSessionService.stop(app)
        releaseWakeLock()
    }

    companion object {
        const val PEAK_BUCKETS = 900
        private const val HISTORY_LIMIT = 100
        private const val HISTORY_MERGE_MS = 1500L
        private const val TUNER_SETTLE_MS = 250f
        private const val TUNER_STABLE_SPREAD = 6f
    }
}
