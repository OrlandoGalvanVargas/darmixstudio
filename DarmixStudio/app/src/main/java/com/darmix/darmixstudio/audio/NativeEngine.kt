package com.darmix.darmixstudio.audio

import android.content.res.AssetManager

object NativeEngine {

    init {
        System.loadLibrary("darmixstudio")
    }

    external fun open(sampleRate: Int, inputDeviceId: Int, outputDeviceId: Int, inputPreset: Int, exclusive: Boolean): Int
    external fun close()
    external fun play(fromFrame: Long)
    external fun stop()
    external fun beginRecording(path: String, fromFrame: Long, countInFrames: Long, countClicks: Boolean): Boolean
    external fun finishRecording(): DoubleArray
    external fun recordingPending(): Boolean
    external fun addTrack(id: Int, path: String, startFrame: Long): Boolean
    external fun removeTrack(id: Int)
    external fun clearTracks()
    external fun setTrackParams(id: Int, gain: Float, pan: Float, mute: Boolean, solo: Boolean, send: Float)
    external fun setReverb(type: Int, returnLevel: Float)
    external fun setTrackStart(id: Int, startFrame: Long)
    external fun setTrackEdit(id: Int, trimStart: Long, trimEnd: Long, fadeIn: Long, fadeOut: Long)
    external fun setTrackHole(id: Int, from: Long, to: Long)
    external fun renderDrumPreview(sampleRate: Int, kit: Int, frames: LongArray, notes: IntArray, velocities: IntArray, length: Long, fadeFrames: Long): FloatArray?
    external fun playPreview(samples: FloatArray)
    external fun stopPreview()
    external fun setLoop(enabled: Boolean, start: Long, end: Long)
    external fun setTrackEffects(id: Int, values: FloatArray)
    external fun prepareOctave(id: Int): Boolean
    external fun hasOctave(id: Int): Boolean
    external fun effectsVersion(): Int
    external fun prepareBass(id: Int): Boolean
    external fun hasBass(id: Int): Boolean
    external fun setSoundBank(assets: AssetManager, name: String)
    external fun prepareSoundBank(sampleRate: Int): Boolean
    external fun prepareVoice(id: Int): Boolean
    external fun hasVoice(id: Int): Boolean
    external fun voiceProgress(id: Int): Float
    external fun prepareVocal(id: Int): Boolean
    external fun hasVocal(id: Int): Boolean
    external fun vocalInfo(id: Int): IntArray
    external fun importBegin(path: String, inputRate: Int, outputRate: Int): Long
    external fun importPush(handle: Long, samples: FloatArray, count: Int): Boolean
    external fun importFinish(handle: Long): DoubleArray
    external fun importCancel(handle: Long)
    external fun renderDrums(path: String, sampleRate: Int, kit: Int, frames: LongArray, notes: IntArray, velocities: IntArray, length: Long): Boolean
    external fun trackPeaks(id: Int, buckets: Int): FloatArray
    external fun trackLength(id: Int): Long
    external fun setMetronome(enabled: Boolean, bpm: Float, beatsPerBar: Int, gain: Float)
    external fun setMasterGain(gain: Float)
    external fun position(): Long
    external fun transport(): Int
    external fun consumeInputPeak(): Float
    external fun consumeOutputPeak(): Float
    external fun restartCount(): Int
    external fun streamInfo(): IntArray
    external fun latencyInfo(): DoubleArray
    external fun processTake(inputPath: String, outputPath: String, parameters: FloatArray): FloatArray
    external fun tunerReading(): FloatArray
    external fun detectActivity(path: String): LongArray
    external fun setReferenceTone(enabled: Boolean, frequency: Float)
    external fun analyzeReference(samples: FloatArray, sampleRate: Int): FloatArray
    external fun punchComposite(
        basePath: String,
        baseStart: Long,
        insertPath: String,
        insertStart: Long,
        from: Long,
        to: Long,
        fadeFrames: Long,
        outPath: String
    ): LongArray
    external fun exportReset()
    external fun exportCancel()
    external fun exportProgress(): Float
    external fun exportMix(
        mixPath: String,
        mix16Path: String,
        startFrame: Long,
        endFrame: Long,
        targetLufs: Float,
        ceilingDbtp: Float,
        stemIds: IntArray,
        stemPaths: Array<String>
    ): DoubleArray

    const val EFFECTS_VERSION = 12
    const val TRANSPORT_STOPPED = 0
    const val TRANSPORT_PLAYING = 1
    const val TRANSPORT_RECORDING = 2

    const val PRESET_GENERIC = 1
    const val PRESET_CAMCORDER = 5
    const val PRESET_VOICE_RECOGNITION = 6
    const val PRESET_UNPROCESSED = 9
    const val PRESET_VOICE_PERFORMANCE = 10
}

data class TakeResult(
    val valid: Boolean,
    val startFrame: Long,
    val lengthFrames: Long,
    val timestampBased: Boolean,
    val overruns: Long,
    val estimateCount: Int,
    val spreadFrames: Double
) {
    companion object {
        fun from(values: DoubleArray): TakeResult = TakeResult(
            valid = values.getOrElse(0) { 0.0 } >= 0.5,
            startFrame = values.getOrElse(1) { 0.0 }.toLong(),
            lengthFrames = values.getOrElse(2) { 0.0 }.toLong(),
            timestampBased = values.getOrElse(3) { 0.0 } >= 0.5,
            overruns = values.getOrElse(4) { 0.0 }.toLong(),
            estimateCount = values.getOrElse(5) { 0.0 }.toInt(),
            spreadFrames = values.getOrElse(6) { 0.0 }
        )
    }
}
