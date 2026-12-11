package com.darmix.darmixstudio.data

import kotlinx.serialization.Serializable
import kotlin.math.pow

enum class EqPreset(
    val id: String,
    val label: String,
    val low: Float,
    val mud: Float,
    val box: Float,
    val attack: Float,
    val air: Float
) {
    Natural("natural", "Natural", 0f, -3f, -2f, 1.5f, 2f),
    Warm("calido", "Cálido", 2f, -1.5f, -2.5f, 0f, 0.5f),
    Bright("brillante", "Brillante", -1f, -3.5f, -2f, 3f, 4f),
    Flat("plano", "Plano", 0f, 0f, 0f, 0f, 0f);

    companion object {
        const val CUSTOM = "personalizado"
        fun fromId(id: String): EqPreset? = entries.firstOrNull { it.id == id }
    }
}

@Serializable
data class ProcessingSettings(
    val enabled: Boolean = false,
    val highPassHz: Float = 70f,
    val noiseReduction: Boolean = true,
    val noiseAmountDb: Float = 24f,
    val noiseSensitivityDb: Float = 4f,
    val preset: String = EqPreset.Natural.id,
    val eqLowDb: Float = EqPreset.Natural.low,
    val eqMudDb: Float = EqPreset.Natural.mud,
    val eqBoxDb: Float = EqPreset.Natural.box,
    val eqAttackDb: Float = EqPreset.Natural.attack,
    val eqAirDb: Float = EqPreset.Natural.air,
    val compression: Float = 0.3f,
    val normalize: Boolean = true,
    val noiseMode: Int = NOISE_AUTO,
    val matchAmount: Float = DEFAULT_MATCH,
    val matchReference: ReferenceTone? = null,
    val dereverbAmount: Float = 0f,
    val silenceDb: Float = DEFAULT_SILENCE
) {
    companion object {
        const val NOISE_AUTO = -1
        const val NOISE_CONSTANT = 0
        const val NOISE_VARIABLE = 1
        const val TRACK_TARGET_LUFS = -20f
        const val DEFAULT_MATCH = 0.7f
        const val DEFAULT_DEREVERB = 0.5f
        const val REVISION = 4
        const val DEFAULT_SILENCE = 24f
    }

    fun withPreset(p: EqPreset): ProcessingSettings = copy(
        preset = p.id,
        eqLowDb = p.low,
        eqMudDb = p.mud,
        eqBoxDb = p.box,
        eqAttackDb = p.attack,
        eqAirDb = p.air
    )

    fun toNative(prerollFrames: Long): FloatArray = baseNative(prerollFrames) +
            floatArrayOf(matchAmount, dereverbAmount, silenceDb, (matchReference?.curve?.size ?: 0).toFloat()) +
            (matchReference?.curve?.toFloatArray() ?: FloatArray(0))

    private fun baseNative(prerollFrames: Long): FloatArray = floatArrayOf(
        highPassHz,
        if (noiseReduction) 1f else 0f,
        noiseAmountDb,
        noiseSensitivityDb,
        eqLowDb,
        eqMudDb,
        eqBoxDb,
        eqAttackDb,
        eqAirDb,
        compression,
        if (normalize) 1f else 0f,
        prerollFrames.toFloat(),
        noiseMode.toFloat(),
        TRACK_TARGET_LUFS
    )

    val signature: ProcessingSettings get() = copy(enabled = true)
}

@Serializable
data class ReferenceTone(
    val name: String,
    val curve: List<Float>
)

@Serializable
data class ProcessingInfo(
    val noiseBeforeDb: Float,
    val noiseAfterDb: Float,
    val gainDb: Float,
    val profileFromPreroll: Boolean,
    val loudnessLufs: Float = -120f,
    val adaptiveNoise: Boolean = false,
    val matchApplied: Boolean = false,
    val matchBoostDb: Float = 0f,
    val matchCutDb: Float = 0f,
    val dereverbDb: Float = 0f
)

@Serializable
data class BackingInfo(
    val title: String,
    val bpm: Double = 0.0,
    val firstBeatSeconds: Double = 0.0
)

@Serializable
data class TrackModel(
    val id: Int,
    val name: String,
    val fileName: String,
    val startFrame: Long,
    val lengthFrames: Long,
    val gainDb: Float = 0f,
    val pan: Float = 0f,
    val mute: Boolean = false,
    val solo: Boolean = false,
    val send: Float = 0.25f,
    val routeKey: String = "",
    val measuredStartFrame: Long = startFrame,
    val appliedCorrectionFrames: Long = 0,
    val timestampBased: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val prerollFrames: Long = 0,
    val processing: ProcessingSettings = ProcessingSettings(),
    val processedFileName: String? = null,
    val processedSignature: ProcessingSettings? = null,
    val processingInfo: ProcessingInfo? = null,
    val processedRevision: Int = 0,
    val trimStartFrames: Long = 0,
    val trimEndFrames: Long = -1,
    val fadeInFrames: Long = 0,
    val fadeOutFrames: Long = 0,
    val effects: TrackEffects = TrackEffects(),
    val drums: DrumPart? = null,
    val backing: BackingInfo? = null
) {
    val processedUpToDate: Boolean
        get() = processedFileName != null && processedSignature == processing.signature &&
                processedRevision == ProcessingSettings.REVISION
    val activeFileName: String
        get() = if (processing.enabled && processedUpToDate) processedFileName!! else fileName
    val endFrame: Long get() = startFrame + lengthFrames
    val clipStart: Long get() = trimStartFrames.coerceIn(0L, lengthFrames)
    val clipEnd: Long get() = if (trimEndFrames < 0) lengthFrames else trimEndFrames.coerceIn(clipStart, lengthFrames)
    val visibleStart: Long get() = startFrame + clipStart
    val visibleEnd: Long get() = startFrame + clipEnd
    val trimmed: Boolean get() = clipStart > 0 || clipEnd < lengthFrames
    val linearGain: Float get() = 10f.pow(gainDb / 20f)
    val manualOffsetFrames: Long get() = startFrame - measuredStartFrame - appliedCorrectionFrames
    val retakeFrom: Long get() = maxOf(0L, startFrame + prerollFrames)
    val recorded: Boolean get() = drums == null && backing == null
}

@Serializable
data class Project(
    val id: String,
    val name: String,
    val sampleRate: Int = 48000,
    val bpm: Float = 90f,
    val beatsPerBar: Int = 4,
    val metronomeOn: Boolean = false,
    val metronomeGain: Float = 0.5f,
    val countInBars: Int = 1,
    val reverbType: Int = REVERB_ROOM,
    val reverbAmount: Float = 0.5f,
    val referenceTone: ReferenceTone? = null,
    val loopEnabled: Boolean = false,
    val loopStart: Long = 0,
    val loopEnd: Long = 0,
    val snapToGrid: Boolean = true,
    val tuningId: String = "estandar",
    val customTuning: List<Int>? = null,
    val nextTrackId: Int = 1,
    val tracks: List<TrackModel> = emptyList(),
    val icon: String = ProjectIcon.WAVE,
    val coverFile: String? = null,
    val colorIndex: Int = -1,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val beatFrames: Double get() = sampleRate * 60.0 / bpm

    companion object {
        const val REVERB_OFF = -1
        const val REVERB_ROOM = 0
        const val REVERB_PLATE = 1
        const val REVERB_HALL = 2

        fun defaultReverbAmount(type: Int): Float = when (type) {
            REVERB_PLATE -> 0.4f
            REVERB_HALL -> 0.35f
            else -> 0.5f
        }
    }
    val endFrame: Long get() = tracks.maxOfOrNull { it.visibleEnd } ?: 0L
    val startFrame: Long get() = minOf(0L, tracks.minOfOrNull { it.visibleStart } ?: 0L)
    val hasLoop: Boolean get() = loopEnd - loopStart >= sampleRate / 10
    val barFrames: Double get() = beatFrames * beatsPerBar
    val effectsTailSeconds: Float get() = tracks.maxOfOrNull { it.effects.tailSeconds(bpm) } ?: 0f

    fun snap(frame: Long): Long {
        if (!snapToGrid || beatFrames <= 0.0) return frame
        return (Math.round(frame / beatFrames) * beatFrames).toLong()
    }
}

object ProjectIcon {
    const val WAVE = "onda"
    const val GUITAR = "guitarra"
    const val HEADPHONES = "audifonos"
    const val MIC = "microfono"
    const val IMAGE = "imagen"
    val symbols = listOf(WAVE, GUITAR, HEADPHONES, MIC)
    fun normalize(value: String?): String = when (value) {
        IMAGE -> IMAGE
        GUITAR -> GUITAR
        HEADPHONES -> HEADPHONES
        MIC -> MIC
        else -> WAVE
    }
}
