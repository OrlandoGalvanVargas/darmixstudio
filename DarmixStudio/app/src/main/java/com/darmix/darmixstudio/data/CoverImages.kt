package com.darmix.darmixstudio.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import java.io.File
import java.io.IOException

object CoverImages {

    const val SIZE = 512
    private const val QUALITY = 88
    private const val BACKGROUND = 0xFF21262C.toInt()
    private const val PENDING_DIR = "covers_pending"
    private const val PENDING_MAX_AGE = 24L * 60 * 60 * 1000

    fun pendingDir(context: Context): File = File(context.cacheDir, PENDING_DIR).apply { mkdirs() }

    fun newPendingFile(context: Context): File = File(pendingDir(context), "cover_${System.currentTimeMillis()}_${(0..9999).random()}.jpg")

    fun cleanPending(context: Context, keep: File? = null) {
        val now = System.currentTimeMillis()
        pendingDir(context).listFiles()?.forEach { file ->
            if (file != keep && now - file.lastModified() > PENDING_MAX_AGE) file.delete()
        }
    }

    fun prepare(context: Context, uri: Uri, target: File): Boolean {
        val temp = File(target.parentFile, "${target.name}.tmp")
        return try {
            val resolver = context.contentResolver
            val type = resolver.getType(uri)
            if (type != null && !type.startsWith("image/")) return false
            val source = ImageDecoder.createSource(resolver, uri)
            val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val mime = info.mimeType
                if (mime != null && !mime.startsWith("image/")) throw IOException("Formato no compatible")
                val width = info.size.width
                val height = info.size.height
                if (width <= 0 || height <= 0) throw IOException("Imagen vacía")
                var sample = 1
                while (minOf(width, height) / (sample * 2) >= SIZE) sample *= 2
                decoder.setTargetSampleSize(sample)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_LOW_RAM
            }
            val square = squareOf(decoded)
            decoded.recycle()
            target.parentFile?.mkdirs()
            val written = temp.outputStream().use { square.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            square.recycle()
            if (!written || !isValidImage(temp)) {
                temp.delete()
                return false
            }
            target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            true
        } catch (_: Exception) {
            temp.delete()
            target.delete()
            false
        } catch (_: OutOfMemoryError) {
            temp.delete()
            target.delete()
            false
        }
    }

    fun isValidImage(file: File): Boolean {
        if (!file.isFile || file.length() <= 0L) return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.path, bounds) }
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }

    private fun squareOf(source: Bitmap): Bitmap {
        val side = minOf(source.width, source.height)
        val size = minOf(side, SIZE)
        val left = (source.width - side) / 2
        val top = (source.height - side) / 2
        val result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(BACKGROUND)
        canvas.drawBitmap(
            source,
            Rect(left, top, left + side, top + side),
            Rect(0, 0, size, size),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        )
        return result
    }
}
