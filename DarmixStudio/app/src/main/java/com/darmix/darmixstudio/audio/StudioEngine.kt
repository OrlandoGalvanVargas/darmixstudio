package com.darmix.darmixstudio.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import com.darmix.darmixstudio.data.CalibrationStore
import com.darmix.darmixstudio.data.Project
import com.darmix.darmixstudio.data.TrackEffects
import com.darmix.darmixstudio.data.TrackModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class EngineStatus(
    val open: Boolean = false,
    val openError: Int = 0,
    val sampleRate: Int = SAMPLE_RATE,
    val outputName: String = "",
    val outputType: Int = 0,
    val inputName: String = "",
    val inputType: Int = 0,
    val presetLabel: String = "",
    val unprocessedSupported: Boolean = false,
    val outputLowLatency: Boolean = false,
    val outputExclusive: Boolean = false,
    val outputMmap: Boolean = false,
    val inputExclusive: Boolean = false,
    val inputMmap: Boolean = false,
    val burstFrames: Int = 0,
    val bufferFrames: Int = 0,
    val outputLatencyMs: Double = -1.0,
    val inputLatencyMs: Double = -1.0,
    val xruns: Int = 0,
    val routeKey: String = "",
    val correctionFrames: Long? = null,
    val correctionEstimated: Boolean = false,
    val restartCount: Int = 0,
    val settling: Boolean = false
) {
    val outputIsBluetooth: Boolean get() = AudioRoutes.isBluetooth(outputType)
    val outputIsSpeaker: Boolean get() = AudioRoutes.isSpeaker(outputType)
    val inputIsCallMode: Boolean get() = inputType == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
    val correctionMs: Double? get() = correctionFrames?.let { it * 1000.0 / sampleRate }
}

const val SAMPLE_RATE = 48000

class StudioEngine(context: Context, private val calibration: CalibrationStore) {

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _status = MutableStateFlow(EngineStatus())
    val status: StateFlow<EngineStatus> = _status.asStateFlow()

    @Volatile
    var preferredInputId: Int = 0
        private set

    @Volatile
    private var isOpen = false
    private var callbackRegistered = false
    private var knownDevices: Set<Int> = emptySet()
    private var reopenJob: Job? = null
    private var lastRestartCount = 0
    private var lastVerifyReopen = 0L
    private val lowLatencyUnavailable = mutableSetOf<Int>()

    @Volatile
    var routeGeneration: Long = 0L
        private set

    @Volatile
    private var routeSettling = false

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = onDevicesChanged()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = onDevicesChanged()
    }

    @Synchronized
    fun open(): Int {
        val result = openInternal()
        if (!callbackRegistered) {
            knownDevices = currentDeviceIds()
            audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)
            callbackRegistered = true
        }
        return result
    }

    @Synchronized
    fun close() {
        reopenJob?.cancel()
        if (callbackRegistered) {
            audioManager.unregisterAudioDeviceCallback(deviceCallback)
            callbackRegistered = false
        }
        NativeEngine.stop()
        NativeEngine.close()
        NativeEngine.clearTracks()
        isOpen = false
        _status.value = EngineStatus()
    }

    @Synchronized
    fun reopen(): Int = if (isOpen || callbackRegistered) openInternal() else -1

    fun selectInput(id: Int): Int {
        preferredInputId = id
        return reopen()
    }

    private fun openInternal(): Int {
        val input = AudioRoutes.findDevice(audioManager, preferredInputId, true) ?: AudioRoutes.defaultInput(audioManager)
        val preset = if (AudioRoutes.unprocessedSupported(audioManager)) NativeEngine.PRESET_UNPROCESSED
        else NativeEngine.PRESET_VOICE_PERFORMANCE
        val result = NativeEngine.open(SAMPLE_RATE, input?.id ?: 0, 0, preset, true)
        routeGeneration++
        isOpen = result == 0
        lastRestartCount = NativeEngine.restartCount()
        refreshStatus(result)
        return result
    }

    private fun currentDeviceIds(): Set<Int> =
        audioManager.getDevices(AudioManager.GET_DEVICES_ALL).map { it.id }.toSet()

    private fun onDevicesChanged() {
        val ids = currentDeviceIds()
        if (ids == knownDevices) return
        knownDevices = ids
        if (!isOpen) return
        routeGeneration++
        routeSettling = true
        _status.value = _status.value.copy(settling = true)
        reopenJob?.cancel()
        reopenJob = scope.launch {
            try {
                delay(700)
                while (NativeEngine.transport() != NativeEngine.TRANSPORT_STOPPED || NativeEngine.recordingPending()) {
                    delay(250)
                }
                reopen()
                delay(2000)
                verifyRoute()
            } finally {
                routeSettling = false
                refreshStatus()
            }
        }
    }

    private val idle: Boolean
        get() = NativeEngine.transport() == NativeEngine.TRANSPORT_STOPPED && !NativeEngine.recordingPending()

    @Synchronized
    fun verifyRoute() {
        if (!isOpen || !idle) return
        val info = NativeEngine.streamInfo()
        if (info.getOrElse(17) { 0 } != 1) return
        val desired = AudioRoutes.activeMediaOutput(audioManager) ?: return
        val actualType = AudioRoutes.findDevice(audioManager, info.getOrElse(7) { 0 }, false)?.type
        val lowLatency = info.getOrElse(5) { 0 } == 1
        val wrongDevice = actualType != null && actualType != desired.type
        val missedLowLatency = !lowLatency && !AudioRoutes.isBluetooth(desired.type) && desired.type !in lowLatencyUnavailable
        if (!wrongDevice && !missedLowLatency) return
        val now = System.currentTimeMillis()
        if (now - lastVerifyReopen < 3000) return
        lastVerifyReopen = now
        openInternal()
        val after = NativeEngine.streamInfo()
        if (missedLowLatency && after.getOrElse(5) { 0 } != 1) lowLatencyUnavailable += desired.type
    }

    fun refreshStatus(openError: Int = _status.value.openError) {
        val info = NativeEngine.streamInfo()
        val latency = NativeEngine.latencyInfo()
        val restarts = NativeEngine.restartCount()
        val output = AudioRoutes.findDevice(audioManager, info.getOrElse(7) { 0 }, false)
            ?: AudioRoutes.activeMediaOutput(audioManager)
        val input = AudioRoutes.findDevice(audioManager, info.getOrElse(12) { 0 }, true)
            ?: AudioRoutes.findDevice(audioManager, preferredInputId, true)
            ?: AudioRoutes.defaultInput(audioManager)
        val outputName = output?.let { AudioRoutes.deviceName(it) } ?: "Salida predeterminada"
        val inputName = input?.let { AudioRoutes.deviceName(it) } ?: "Entrada predeterminada"
        val pathMode = if (info.getOrElse(5) { 0 } == 1) "LL" else "STD"
        val routeKey = "${output?.type ?: 0}:${output?.productName ?: ""}:$pathMode|${input?.type ?: 0}:${input?.address ?: ""}"
        val stored = calibration.lookup(routeKey)
        _status.value = EngineStatus(
            open = info.getOrElse(17) { 0 } == 1,
            openError = openError,
            sampleRate = info.getOrElse(0) { SAMPLE_RATE },
            outputName = outputName,
            outputType = output?.type ?: 0,
            inputName = inputName,
            inputType = input?.type ?: 0,
            presetLabel = AudioRoutes.presetLabel(info.getOrElse(13) { 0 }),
            unprocessedSupported = AudioRoutes.unprocessedSupported(audioManager),
            outputLowLatency = info.getOrElse(5) { 0 } == 1,
            outputExclusive = info.getOrElse(4) { 0 } == 1,
            outputMmap = info.getOrElse(6) { 0 } == 1,
            inputExclusive = info.getOrElse(9) { 0 } == 1,
            inputMmap = info.getOrElse(11) { 0 } == 1,
            burstFrames = info.getOrElse(1) { 0 },
            bufferFrames = info.getOrElse(2) { 0 },
            outputLatencyMs = latency.getOrElse(0) { -1.0 },
            inputLatencyMs = latency.getOrElse(1) { -1.0 },
            xruns = info.getOrElse(14) { 0 },
            routeKey = routeKey,
            correctionFrames = stored?.frames,
            correctionEstimated = stored?.exact == false,
            restartCount = restarts,
            settling = routeSettling
        )
        if (restarts != lastRestartCount) lastRestartCount = restarts
    }

    fun saveCalibration(correctionFrames: Long) {
        val key = _status.value.routeKey
        if (key.isNotEmpty()) calibration.save(key, correctionFrames)
        refreshStatus()
    }

    fun adjustCalibration(deltaFrames: Long) {
        val key = _status.value.routeKey
        if (key.isEmpty()) return
        calibration.save(key, (calibration.correctionFrames(key) ?: 0L) + deltaFrames)
        refreshStatus()
    }

    fun saveCalibrationFor(routeKey: String, correctionFrames: Long) {
        if (routeKey.isEmpty()) return
        calibration.save(routeKey, correctionFrames)
        refreshStatus()
    }

    fun clearCalibration() {
        val key = _status.value.routeKey
        if (key.isNotEmpty()) calibration.clear(key)
        refreshStatus()
    }

    @Volatile
    private var tempo: Float = 90f

    fun loadProject(project: Project, takesDir: File) {
        tempo = project.bpm
        NativeEngine.clearTracks()
        project.tracks.forEach { loadTrack(it, takesDir) }
        applyMetronome(project)
        applyMix(project)
        applyLoop(project)
    }

    fun loadTrack(track: TrackModel, takesDir: File): Boolean {
        val active = File(takesDir, track.activeFileName)
        val file = if (active.exists()) active else File(takesDir, track.fileName)
        if (!file.exists()) return false
        val ok = NativeEngine.addTrack(track.id, file.absolutePath, track.startFrame)
        if (ok) applyTrack(track)
        return ok
    }

    fun applyTrack(track: TrackModel) {
        NativeEngine.setTrackParams(track.id, track.linearGain, track.pan, track.mute, track.solo, track.send)
        NativeEngine.setTrackStart(track.id, track.startFrame)
        NativeEngine.setTrackEdit(track.id, track.clipStart, track.clipEnd, track.fadeInFrames, track.fadeOutFrames)
        applyEffects(track)
    }

    fun applyEffects(track: TrackModel) {
        NativeEngine.setTrackEffects(track.id, track.effects.toNative(tempo))
    }

    fun applyLoop(project: Project) {
        NativeEngine.setLoop(project.loopEnabled && project.hasLoop, project.loopStart, project.loopEnd)
    }

    fun applyMix(project: Project) {
        if (project.reverbType == Project.REVERB_OFF) {
            NativeEngine.setReverb(0, 0f)
        } else {
            NativeEngine.setReverb(project.reverbType, project.reverbAmount)
        }
    }

    fun applyMetronome(project: Project) {
        NativeEngine.setMetronome(project.metronomeOn, project.bpm, project.beatsPerBar, project.metronomeGain)
        if (project.bpm != tempo) {
            tempo = project.bpm
            project.tracks.filter { it.effects.active && it.effects.delay != TrackEffects.DELAY_OFF }.forEach { applyEffects(it) }
        }
    }
}
