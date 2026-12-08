package com.darmix.darmixstudio.audio

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

object WavReader {

    fun readMono(file: File): FloatArray? {
        if (!file.exists() || file.length() < 44) return null
        val bytes = RandomAccessFile(file, "r").use { raf ->
            ByteArray(raf.length().toInt()).also { raf.readFully(it) }
        }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null
        var format = 0
        var channels = 0
        var bits = 0
        var dataOffset = -1
        var dataSize = 0
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4)
            val size = buffer.getInt(pos + 4)
            val body = pos + 8
            if (id == "fmt ") {
                format = buffer.getShort(body).toInt() and 0xFFFF
                channels = buffer.getShort(body + 2).toInt()
                bits = buffer.getShort(body + 14).toInt()
                if (format == 0xFFFE && size >= 26) format = buffer.getShort(body + 24).toInt() and 0xFFFF
            } else if (id == "data") {
                dataOffset = body
                dataSize = if (size <= 0 || body + size > bytes.size) bytes.size - body else size
                break
            }
            if (size < 0) break
            pos = body + size + (size and 1)
        }
        if (dataOffset < 0 || channels <= 0) return null
        val bytesPerSample = bits / 8
        if (bytesPerSample <= 0) return null
        val frames = dataSize / (bytesPerSample * channels)
        val out = FloatArray(frames)
        for (i in 0 until frames) {
            var acc = 0f
            for (c in 0 until channels) {
                val p = dataOffset + (i * channels + c) * bytesPerSample
                acc += when {
                    format == 3 && bits == 32 -> buffer.getFloat(p)
                    format == 1 && bits == 16 -> buffer.getShort(p) / 32768f
                    else -> return null
                }
            }
            out[i] = acc / channels
        }
        return out
    }
}

data class CalibrationResult(
    val correctionFrames: Long?,
    val detected: Int,
    val total: Int,
    val spreadMs: Double?
) {
    val success: Boolean get() = correctionFrames != null
}

private class OnsetWindow(val expected: Long, val from: Int, val to: Int, val peak: Float, val peakIndex: Int)

object CalibrationAnalyzer {

    const val BPM = 100f
    const val BEATS_PER_BAR = 4
    const val COUNT_IN_BEATS = 4
    const val CLICKS = 16
    private const val MIN_DETECTED = 8
    private const val ENVELOPE_WINDOW = 96
    private val CUTOFFS = doubleArrayOf(150.0, 80.0, 400.0)

    fun beatFrames(sampleRate: Int): Double = sampleRate * 60.0 / BPM

    fun analyze(samples: FloatArray, recordingStartTimeline: Long, sampleRate: Int): CalibrationResult {
        var best: CalibrationResult? = null
        var maxDetected = 0
        for (cutoff in CUTOFFS) {
            val result = analyzeWithCutoff(samples, recordingStartTimeline, sampleRate, cutoff)
            maxDetected = max(maxDetected, result.detected)
            if (result.success && (best == null || result.detected > best.detected)) best = result
        }
        return best ?: CalibrationResult(null, maxDetected, CLICKS, null)
    }

    private fun analyzeWithCutoff(
        samples: FloatArray,
        recordingStartTimeline: Long,
        sampleRate: Int,
        cutoff: Double
    ): CalibrationResult {
        val beat = beatFrames(sampleRate)
        val half = (beat * 0.48).toInt()
        val filtered = highPass(samples, sampleRate, cutoff)
        val envelope = rmsEnvelope(filtered)
        val floor = sampledMedian(envelope)

        val windows = mutableListOf<OnsetWindow>()
        for (k in 0 until CLICKS) {
            val expected = (k * beat).roundToLong() - recordingStartTimeline
            val from = max(1L, expected - half).toInt()
            val to = min(envelope.size.toLong(), expected + half).toInt()
            if (to - from < half) continue
            var peak = 0f
            var peakIndex = from
            for (i in from until to) {
                if (envelope[i] > peak) {
                    peak = envelope[i]
                    peakIndex = i
                }
            }
            windows += OnsetWindow(expected, from, to, peak, peakIndex)
        }
        if (windows.isEmpty()) return CalibrationResult(null, 0, CLICKS, null)

        val typicalPeak = median(windows.map { it.peak.toDouble() }).toFloat()
        val minimumPeak = max(max(floor * 2.5f, typicalPeak * 0.25f), 1e-6f)
        val residuals = mutableListOf<Double>()
        for (w in windows) {
            if (w.peak < minimumPeak) continue
            val threshold = floor + 0.25f * (w.peak - floor)
            var onset = w.peakIndex
            while (onset > w.from && envelope[onset - 1] >= threshold) onset--
            residuals += (onset - w.expected).toDouble()
        }

        if (residuals.size < MIN_DETECTED) return coherent(filtered, windows, half, sampleRate, residuals.size)
        val center = median(residuals)
        val mad = median(residuals.map { abs(it - center) })
        val kept = residuals.filter { abs(it - center) <= max(3 * mad, sampleRate * 0.006) }
        if (kept.size < MIN_DETECTED) return coherent(filtered, windows, half, sampleRate, kept.size)
        val spreadMs = (kept.maxOrNull()!! - kept.minOrNull()!!) * 1000.0 / sampleRate
        return CalibrationResult(-median(kept).roundToLong(), kept.size, CLICKS, spreadMs)
    }

    private fun coherent(
        filtered: FloatArray,
        windows: List<OnsetWindow>,
        half: Int,
        sampleRate: Int,
        detected: Int
    ): CalibrationResult {
        val usable = windows.filter { it.expected - half >= 0 && it.expected + half <= filtered.size }
        if (usable.size < MIN_DETECTED) return CalibrationResult(null, detected, CLICKS, null)
        val length = 2 * half
        val sum = DoubleArray(length)
        for (w in usable) {
            val base = (w.expected - half).toInt()
            for (i in 0 until length) sum[i] += filtered[base + i]
        }
        val average = FloatArray(length) { (sum[it] / usable.size).toFloat() }
        val envelope = rmsEnvelope(average)
        val floor = sampledMedian(envelope)
        var peakIndex = 0
        for (i in envelope.indices) if (envelope[i] > envelope[peakIndex]) peakIndex = i
        val peak = envelope[peakIndex]
        if (peak < floor * 3f || peak <= 0f) return CalibrationResult(null, detected, CLICKS, null)
        val threshold = floor + 0.25f * (peak - floor)
        var onset = peakIndex
        while (onset > 0 && envelope[onset - 1] >= threshold) onset--
        return CalibrationResult(-(onset - half).toLong(), usable.size, CLICKS, null)
    }

    private fun highPass(samples: FloatArray, sampleRate: Int, cutoff: Double): FloatArray {
        val w0 = 2.0 * PI * cutoff / sampleRate
        val alpha = sin(w0) / (2.0 * 0.70710678)
        val cosW = cos(w0)
        val a0 = 1.0 + alpha
        val b0 = (1.0 + cosW) / 2.0 / a0
        val b1 = -(1.0 + cosW) / a0
        val b2 = b0
        val a1 = -2.0 * cosW / a0
        val a2 = (1.0 - alpha) / a0
        val out = FloatArray(samples.size)
        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0
        for (i in samples.indices) {
            val x = samples[i].toDouble()
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            out[i] = y.toFloat()
        }
        return out
    }

    private fun rmsEnvelope(signal: FloatArray): FloatArray {
        val n = signal.size
        val prefix = DoubleArray(n + 1)
        for (i in 0 until n) prefix[i + 1] = prefix[i] + signal[i].toDouble() * signal[i]
        val halfWindow = ENVELOPE_WINDOW / 2
        return FloatArray(n) { i ->
            val lo = max(0, i - halfWindow)
            val hi = min(n, i + halfWindow)
            sqrt((prefix[hi] - prefix[lo]) / max(1, hi - lo)).toFloat()
        }
    }

    private fun sampledMedian(data: FloatArray): Float {
        if (data.isEmpty()) return 0f
        val step = max(1, data.size / 8192)
        val sample = ArrayList<Float>(data.size / step + 1)
        var i = 0
        while (i < data.size) {
            sample += data[i]
            i += step
        }
        sample.sort()
        return sample[sample.size / 2]
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }
}
