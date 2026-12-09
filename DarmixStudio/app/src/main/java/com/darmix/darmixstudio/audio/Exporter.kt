package com.darmix.darmixstudio.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.darmix.darmixstudio.data.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportOptions(
    val wav: Boolean = true,
    val aac: Boolean = true,
    val stems: Boolean = false,
    val targetLufs: Float = -14f,
    val loopOnly: Boolean = false,
    val stemIds: List<Int> = emptyList(),
    val includeBacking: Boolean = false
)

data class ExportedFile(val uri: Uri, val mime: String, val stem: Boolean)

data class ExportOutcome(
    val files: List<ExportedFile>,
    val folder: String,
    val loudnessLufs: Double,
    val truePeakDbtp: Double,
    val limiterDb: Double,
    val seconds: Double
) {
    val shareable: ExportedFile?
        get() = files.firstOrNull { it.mime == "audio/mp4" } ?: files.firstOrNull { !it.stem }
    val others: List<ExportedFile>
        get() = files.filter { it != shareable }
}

class Exporter(private val context: Context) {

    suspend fun export(project: Project, options: ExportOptions, tailFrames: Long): ExportOutcome? = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())
        val base = "${safeName(project.name)}_$stamp"
        val workDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "exports/$base").apply { mkdirs() }
        val mix = File(workDir, "$base.wav")
        val mix16 = File(context.cacheDir, "$base.16.wav")
        val stemTracks = if (options.stems) project.tracks.filter { it.id in options.stemIds } else emptyList()
        val stemNames = stemTracks.map { safeName(it.name) }
        val stemFiles = stemTracks.mapIndexed { index, track ->
            val name = stemNames[index]
            val unique = if (stemNames.count { it == name } > 1) "${name}_${track.id}" else name
            File(workDir, "${base}_$unique.wav")
        }
        val useLoop = options.loopOnly && project.hasLoop
        val start = if (useLoop) project.loopStart else maxOf(0L, project.tracks.minOfOrNull { it.visibleStart } ?: 0L)
        val end = if (useLoop) project.loopEnd else project.endFrame + tailFrames
        val result = NativeEngine.exportMix(
            mix.absolutePath,
            if (options.aac) mix16.absolutePath else "",
            start,
            end,
            options.targetLufs,
            -1f,
            stemTracks.map { it.id }.toIntArray(),
            stemFiles.map { it.absolutePath }.toTypedArray()
        )
        if (result.getOrElse(0) { 0.0 } < 0.5) {
            workDir.deleteRecursively()
            mix16.delete()
            return@withContext null
        }

        val produced = mutableListOf<Triple<File, String, Boolean>>()
        if (options.aac) {
            val m4a = File(workDir, "$base.m4a")
            if (AacEncoder.encode(mix16, m4a, 256_000)) produced += Triple(m4a, "audio/mp4", false)
            mix16.delete()
        }
        if (options.wav) produced += Triple(mix, "audio/wav", false) else mix.delete()
        stemFiles.filter { it.exists() }.forEach { produced += Triple(it, "audio/wav", true) }

        val files = produced.mapNotNull { (file, mime, stem) -> publish(file, mime, base)?.let { ExportedFile(it, mime, stem) } }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && files.size == produced.size) workDir.deleteRecursively()
        val folder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) "Music/DarmixStudio/$base" else workDir.absolutePath
        ExportOutcome(
            files = files,
            folder = folder,
            loudnessLufs = result.getOrElse(2) { -120.0 },
            truePeakDbtp = result.getOrElse(3) { -120.0 },
            limiterDb = result.getOrElse(5) { 0.0 },
            seconds = result.getOrElse(6) { 0.0 } / project.sampleRate
        )
    }

    private fun publish(file: File, mime: String, subfolder: String): Uri? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/DarmixStudio/$subfolder")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values) ?: return null
            return runCatching {
                resolver.openOutputStream(uri)?.use { output -> file.inputStream().use { it.copyTo(output) } }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            }.getOrElse {
                resolver.delete(uri, null, null)
                null
            }
        }
        return runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        }.getOrNull()
    }

    private fun safeName(name: String): String =
        name.trim().replace(Regex("[^\\p{L}\\p{N} _-]"), "").replace(' ', '_').ifEmpty { "DarmixStudio" }.take(60)
}

object AacEncoder {

    fun encode(wav: File, output: File, bitrate: Int): Boolean {
        if (!wav.exists()) return false
        return runCatching { encodeInternal(wav, output, bitrate) }.getOrElse {
            output.delete()
            false
        }
    }

    private fun encodeInternal(wav: File, output: File, bitrate: Int): Boolean {
        RandomAccessFile(wav, "r").use { raf ->
            val header = ByteArray(minOf(raf.length(), 4096L).toInt())
            raf.readFully(header)
            val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            var channels = 2
            var sampleRate = 48000
            var dataOffset = -1L
            var dataSize = 0L
            var pos = 12
            while (pos + 8 <= header.size) {
                val id = String(header, pos, 4)
                val size = buffer.getInt(pos + 4).toLong() and 0xFFFFFFFFL
                if (id == "fmt ") {
                    channels = buffer.getShort(pos + 10).toInt()
                    sampleRate = buffer.getInt(pos + 12)
                } else if (id == "data") {
                    dataOffset = pos + 8L
                    dataSize = minOf(size, raf.length() - dataOffset)
                    break
                }
                pos += 8 + size.toInt() + (size.toInt() and 1)
            }
            if (dataOffset < 0) return false

            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var track = -1
            var muxerStarted = false
            val info = MediaCodec.BufferInfo()
            val bytesPerFrame = 2 * channels
            var consumed = 0L
            var inputDone = false
            var outputDone = false
            val chunk = ByteArray(16 * 1024)
            raf.seek(dataOffset)
            try {
                while (!outputDone) {
                    if (!inputDone) {
                        val inIndex = codec.dequeueInputBuffer(10_000)
                        if (inIndex >= 0) {
                            val inBuffer = codec.getInputBuffer(inIndex)!!
                            inBuffer.clear()
                            val capacity = minOf(inBuffer.remaining(), chunk.size) / bytesPerFrame * bytesPerFrame
                            val remaining = dataSize - consumed
                            val toRead = minOf(capacity.toLong(), remaining).toInt()
                            val presentationUs = consumed / bytesPerFrame * 1_000_000L / sampleRate
                            if (toRead <= 0) {
                                codec.queueInputBuffer(inIndex, 0, 0, presentationUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                raf.readFully(chunk, 0, toRead)
                                inBuffer.put(chunk, 0, toRead)
                                codec.queueInputBuffer(inIndex, 0, toRead, presentationUs, 0)
                                consumed += toRead
                            }
                        }
                    }
                    val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                    when {
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            track = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        outIndex >= 0 -> {
                            val outBuffer = codec.getOutputBuffer(outIndex)!!
                            val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                            if (!isConfig && info.size > 0 && muxerStarted) {
                                outBuffer.position(info.offset)
                                outBuffer.limit(info.offset + info.size)
                                muxer.writeSampleData(track, outBuffer, info)
                            }
                            codec.releaseOutputBuffer(outIndex, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                        }
                    }
                }
            } finally {
                runCatching { codec.stop() }
                codec.release()
                if (muxerStarted) runCatching { muxer.stop() }
                muxer.release()
            }
            return muxerStarted && output.length() > 0
        }
    }
}
