package com.darmix.darmixstudio.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.nio.ByteOrder

class ImportedSong(
    val title: String,
    val frames: Long,
    val loudness: Double,
    val bpm: Double,
    val firstBeatSeconds: Double,
    val confidence: Double
)

object SongImporter {

    const val MAX_MINUTES = 15
    private const val TIMEOUT_US = 10_000L

    fun import(context: Context, uri: Uri, output: File, outputRate: Int, progress: (Float) -> Unit): ImportedSong? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var handle = 0L
        try {
            extractor.setDataSource(context, uri, null)
            val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(trackIndex)
            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            var encoding = AudioFormat.ENCODING_PCM_16BIT

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            var limit = MAX_MINUTES * 60L * sampleRate
            var written = 0L
            var chunk = FloatArray(16384)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var lastReport = -1

            while (!outputDone && written < limit) {
                if (!inputDone) {
                    val inIndex = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inIndex >= 0) {
                        val buffer = decoder.getInputBuffer(inIndex)
                        if (buffer != null) {
                            val size = extractor.readSampleData(buffer, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIndex = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val changed = decoder.outputFormat
                        if (handle == 0L) {
                            sampleRate = changed.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = changed.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            limit = MAX_MINUTES * 60L * sampleRate
                        }
                        if (changed.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            encoding = changed.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                    outIndex >= 0 -> {
                        val buffer = decoder.getOutputBuffer(outIndex)
                        if (buffer != null && info.size > 0) {
                            if (handle == 0L) {
                                handle = NativeEngine.importBegin(output.absolutePath, sampleRate, outputRate)
                                if (handle == 0L) return null
                            }
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val ordered = buffer.order(ByteOrder.nativeOrder())
                            val frames: Int
                            if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                val floats = ordered.asFloatBuffer()
                                frames = floats.remaining() / channels
                                if (chunk.size < frames) chunk = FloatArray(frames)
                                for (f in 0 until frames) {
                                    var sum = 0f
                                    for (c in 0 until channels) sum += floats.get(f * channels + c)
                                    chunk[f] = sum / channels
                                }
                            } else {
                                val shorts = ordered.asShortBuffer()
                                frames = shorts.remaining() / channels
                                if (chunk.size < frames) chunk = FloatArray(frames)
                                for (f in 0 until frames) {
                                    var sum = 0f
                                    for (c in 0 until channels) sum += shorts.get(f * channels + c) / 32768f
                                    chunk[f] = sum / channels
                                }
                            }
                            val take = minOf(frames.toLong(), limit - written).toInt()
                            if (take > 0 && !NativeEngine.importPush(handle, chunk, take)) {
                                NativeEngine.importCancel(handle)
                                handle = 0L
                                return null
                            }
                            written += take
                            if (durationUs > 0L) {
                                val percent = (written * 1_000_000.0 / sampleRate / durationUs * 100.0).toInt().coerceIn(0, 100)
                                if (percent != lastReport) {
                                    lastReport = percent
                                    progress(percent / 100f)
                                }
                            }
                        }
                        decoder.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            if (handle == 0L) return null
            val result = NativeEngine.importFinish(handle)
            handle = 0L
            if (result.getOrElse(0) { 0.0 } < 0.5 || written < sampleRate * 2L) {
                output.delete()
                return null
            }
            return ImportedSong(
                title = displayName(context, uri),
                frames = result[1].toLong(),
                loudness = result[2],
                bpm = result[3],
                firstBeatSeconds = result[4],
                confidence = result[5]
            )
        } catch (_: Exception) {
            if (handle != 0L) NativeEngine.importCancel(handle)
            output.delete()
            return null
        } finally {
            try {
                codec?.stop()
            } catch (_: Exception) {
            }
            codec?.release()
            extractor.release()
        }
    }

    private fun displayName(context: Context, uri: Uri): String {
        val raw = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        } ?: "Canción"
        return raw.substringBeforeLast('.').take(60)
    }
}
