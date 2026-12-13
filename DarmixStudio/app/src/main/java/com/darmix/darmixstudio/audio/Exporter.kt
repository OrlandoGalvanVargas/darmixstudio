package com.darmix.darmixstudio.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.darmix.darmixstudio.data.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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

data class ExportedFile(val file: File, val uri: Uri, val mime: String, val stem: Boolean)

data class ExportOutcome(
    val name: String,
    val files: List<ExportedFile>,
    val loudnessLufs: Double,
    val truePeakDbtp: Double,
    val limiterDb: Double,
    val seconds: Double
) {
    val shareable: ExportedFile?
        get() = files.firstOrNull { it.mime == "audio/mp4" } ?: files.firstOrNull { !it.stem }
    val others: List<ExportedFile>
        get() = files.filter { it != shareable }
    val preview: ExportedFile?
        get() = shareable
}

class Exporter(private val context: Context) {

    private val root: File get() = File(context.cacheDir, "exports")

    suspend fun export(
        project: Project,
        options: ExportOptions,
        tailFrames: Long,
        cancelled: () -> Boolean,
        onProgress: (Float) -> Unit
    ): ExportOutcome? = withContext(Dispatchers.IO) {
        root.deleteRecursively()
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())
        val base = "${safeName(project.name)}_$stamp"
        val workDir = File(root, base).apply { mkdirs() }
        val mix = File(workDir, "$base.wav")
        val mix16 = File(workDir, "$base.16.tmp")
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
        val mixShare = if (options.aac) 0.85f else 1f
        val result = coroutineScope {
            val poll = launch {
                while (isActive) {
                    onProgress(NativeEngine.exportProgress() * mixShare)
                    delay(100)
                }
            }
            try {
                NativeEngine.exportMix(
                    mix.absolutePath,
                    if (options.aac) mix16.absolutePath else "",
                    start,
                    end,
                    options.targetLufs,
                    -1f,
                    stemTracks.map { it.id }.toIntArray(),
                    stemFiles.map { it.absolutePath }.toTypedArray()
                )
            } finally {
                poll.cancel()
            }
        }
        if (cancelled() || result.getOrElse(0) { 0.0 } < 0.5) {
            workDir.deleteRecursively()
            return@withContext null
        }
        onProgress(mixShare)

        val produced = mutableListOf<Triple<File, String, Boolean>>()
        if (options.aac) {
            val m4a = File(workDir, "$base.m4a")
            val encoded = AacEncoder.encode(mix16, m4a, 256_000, cancelled) { value -> onProgress(mixShare + (1f - mixShare) * value) }
            mix16.delete()
            if (cancelled()) {
                workDir.deleteRecursively()
                return@withContext null
            }
            if (encoded) produced += Triple(m4a, "audio/mp4", false)
        }
        if (options.wav) produced += Triple(mix, "audio/wav", false) else mix.delete()
        stemFiles.filter { it.exists() }.forEach { produced += Triple(it, "audio/wav", true) }
        onProgress(1f)

        val files = produced.mapNotNull { (file, mime, stem) ->
            runCatching { FileProvider.getUriForFile(context, "${context.packageName}.files", file) }.getOrNull()
                ?.let { ExportedFile(file, it, mime, stem) }
        }
        if (files.isEmpty()) {
            workDir.deleteRecursively()
            return@withContext null
        }
        ExportOutcome(
            name = base,
            files = files,
            loudnessLufs = result.getOrElse(2) { -120.0 },
            truePeakDbtp = result.getOrElse(3) { -120.0 },
            limiterDb = result.getOrElse(5) { 0.0 },
            seconds = result.getOrElse(6) { 0.0 } / project.sampleRate
        )
    }

    suspend fun saveTo(tree: Uri, outcome: ExportOutcome): String? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            val rootName = displayName(DocumentsContract.buildDocumentUriUsingTree(tree, rootId)) ?: ""
            val appId = if (rootName == APP_FOLDER) rootId else childFolder(tree, rootId, APP_FOLDER) ?: createFolder(tree, rootId, APP_FOLDER)
            val existing = childNames(tree, appId)
            var folderName = outcome.name
            var index = 2
            while (folderName in existing) folderName = "${outcome.name}_${index++}"
            val exportId = createFolder(tree, appId, folderName)
            val exportUri = DocumentsContract.buildDocumentUriUsingTree(tree, exportId)
            try {
                outcome.files.forEach { exported ->
                    val extension = exported.file.extension
                    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: exported.mime
                    val target = DocumentsContract.createDocument(resolver, exportUri, mime, exported.file.name)
                        ?: error("create")
                    resolver.openOutputStream(target)?.use { output -> exported.file.inputStream().use { it.copyTo(output, 256 * 1024) } }
                        ?: error("write")
                }
            } catch (failure: Exception) {
                runCatching { DocumentsContract.deleteDocument(resolver, exportUri) }
                throw failure
            }
            val parent = if (rootName == APP_FOLDER) rootName else "$rootName/$APP_FOLDER"
            "$parent/$folderName".trimStart('/')
        }.getOrNull()
    }

    private fun createFolder(tree: Uri, parentId: String, name: String): String {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, parentId)
        val created = DocumentsContract.createDocument(context.contentResolver, parent, DocumentsContract.Document.MIME_TYPE_DIR, name)
            ?: error("folder")
        return DocumentsContract.getDocumentId(created)
    }

    private fun childFolder(tree: Uri, parentId: String, name: String): String? =
        children(tree, parentId).firstOrNull { it.second == name && it.third == DocumentsContract.Document.MIME_TYPE_DIR }?.first

    private fun childNames(tree: Uri, parentId: String): Set<String> = children(tree, parentId).map { it.second }.toSet()

    private fun children(tree: Uri, parentId: String): List<Triple<String, String, String>> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        return context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(Triple(cursor.getString(0) ?: "", cursor.getString(1) ?: "", cursor.getString(2) ?: ""))
                }
            }
        } ?: emptyList()
    }

    private fun displayName(document: Uri): String? =
        context.contentResolver.query(document, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun safeName(name: String): String =
        name.trim().replace(Regex("[^\\p{L}\\p{N} _-]"), "").replace(' ', '_').ifEmpty { "DarmixStudio" }.take(60)

    companion object {
        private const val APP_FOLDER = "DarmixStudio"
    }
}

object AacEncoder {

    fun encode(wav: File, output: File, bitrate: Int, cancelled: () -> Boolean = { false }, onProgress: (Float) -> Unit = {}): Boolean {
        if (!wav.exists()) return false
        return runCatching { encodeInternal(wav, output, bitrate, cancelled, onProgress) }.getOrElse {
            output.delete()
            false
        }
    }

    private fun encodeInternal(wav: File, output: File, bitrate: Int, cancelled: () -> Boolean, onProgress: (Float) -> Unit): Boolean {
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
            var reported = 0L
            try {
                while (!outputDone) {
                    if (cancelled()) break
                    if (consumed - reported >= 512 * 1024 && dataSize > 0) {
                        reported = consumed
                        onProgress((consumed.toDouble() / dataSize).toFloat().coerceIn(0f, 1f))
                    }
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
            if (cancelled()) {
                output.delete()
                return false
            }
            return muxerStarted && output.length() > 0
        }
    }
}
