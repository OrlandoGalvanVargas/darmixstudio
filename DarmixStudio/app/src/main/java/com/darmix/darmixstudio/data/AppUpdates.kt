package com.darmix.darmixstudio.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class AppRelease(
    val tag: String,
    val version: String,
    val notes: String,
    val apkUrl: String,
    val apkName: String,
    val size: Long
)

enum class UpdateCheck { CHECKED, CACHED, OFFLINE }

sealed interface ApkVerification {
    data object Valid : ApkVerification
    data object Damaged : ApkVerification
    data object OtherApp : ApkVerification
    data object NotNewer : ApkVerification
    data object OtherSigner : ApkVerification
}

class AppUpdates(private val context: Context) {

    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val updatesDir = File(context.cacheDir, "updates")

    val enabled: Boolean
        get() = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0

    val installedVersion: String
        get() = installedInfo(0)?.versionName.orEmpty()

    suspend fun latest(force: Boolean = false): Pair<AppRelease?, UpdateCheck> = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext null to UpdateCheck.CACHED
        val now = System.currentTimeMillis()
        val last = prefs.getLong(KEY_CHECKED_AT, 0L)
        val fresh = now - last in 0 until CHECK_INTERVAL_MS
        if (fresh && !force) return@withContext pending() to UpdateCheck.CACHED
        val result = try {
            request()
        } catch (_: IOException) {
            return@withContext pending() to UpdateCheck.OFFLINE
        } catch (_: RuntimeException) {
            return@withContext pending() to UpdateCheck.OFFLINE
        }
        prefs.edit { putLong(KEY_CHECKED_AT, now) }
        when (result) {
            is Response.Found -> store(result.release, result.etag)
            Response.Missing -> store(null, null)
            Response.Unchanged, Response.Refused -> Unit
        }
        pending() to UpdateCheck.CHECKED
    }

    fun pending(): AppRelease? {
        val release = cached() ?: return null
        return if (isNewer(release.version, installedVersion)) release else null
    }

    fun clearDownloads(keep: String? = null) {
        updatesDir.listFiles()?.forEach { if (it.name != keep) it.delete() }
    }

    fun downloaded(release: AppRelease): File? {
        val file = File(updatesDir, release.apkName)
        return if (file.isFile && (release.size <= 0L || file.length() == release.size)) file else null
    }

    suspend fun download(release: AppRelease, onProgress: (Float?) -> Unit): File = withContext(Dispatchers.IO) {
        updatesDir.mkdirs()
        clearDownloads(keep = release.apkName)
        downloaded(release)?.let { return@withContext it }
        val target = File(updatesDir, release.apkName)
        val partial = File(updatesDir, "${release.apkName}.part")
        partial.delete()
        val connection = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", userAgent())
            setRequestProperty("Accept", "application/octet-stream")
        }
        try {
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            val total = connection.contentLengthLong.takeIf { it > 0L } ?: release.size.takeIf { it > 0L }
            var read = 0L
            var reported = -1
            connection.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        read += count
                        if (total != null) {
                            val percent = (read * 100 / total).toInt()
                            if (percent != reported) {
                                reported = percent
                                onProgress((read.toFloat() / total).coerceIn(0f, 1f))
                            }
                        } else {
                            onProgress(null)
                        }
                    }
                }
            }
            if (total != null && read != total) throw IOException("Descarga incompleta")
            if (!partial.renameTo(target)) throw IOException("No se pudo guardar")
            target
        } catch (error: Throwable) {
            partial.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    fun verify(file: File): ApkVerification {
        val archive = archiveInfo(file) ?: return ApkVerification.Damaged
        if (archive.packageName != context.packageName) return ApkVerification.OtherApp
        val installed = installedInfo(PackageManager.GET_SIGNING_CERTIFICATES) ?: return ApkVerification.Damaged
        if (archive.longVersionCode <= installed.longVersionCode) return ApkVerification.NotNewer
        val archiveSigners = signers(archive)
        val installedSigners = signers(installed)
        if (archiveSigners.isEmpty() || archiveSigners.none { it in installedSigners }) return ApkVerification.OtherSigner
        return ApkVerification.Valid
    }

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun installIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private sealed interface Response {
        data class Found(val release: AppRelease?, val etag: String?) : Response
        data object Unchanged : Response
        data object Missing : Response
        data object Refused : Response
    }

    private fun request(): Response {
        val connection = (URL(LATEST_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", userAgent())
            val etag = prefs.getString(KEY_ETAG, null)
            if (etag != null && prefs.contains(KEY_TAG)) setRequestProperty("If-None-Match", etag)
        }
        try {
            return when (connection.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    Response.Found(parse(body), connection.getHeaderField("ETag"))
                }
                HttpURLConnection.HTTP_NOT_MODIFIED -> Response.Unchanged
                HttpURLConnection.HTTP_NOT_FOUND -> Response.Missing
                else -> Response.Refused
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(body: String): AppRelease? {
        val root = Json.parseToJsonElement(body).jsonObject
        val tag = root.text("tag_name") ?: return null
        val asset = root["assets"]?.jsonArray
            ?.map { it.jsonObject }
            ?.filter { it.text("name")?.endsWith(".apk", ignoreCase = true) == true }
            ?.sortedByDescending { it.text("name")?.startsWith(APK_PREFIX, ignoreCase = true) == true }
            ?.firstOrNull()
            ?: return null
        val url = asset.text("browser_download_url") ?: return null
        val name = asset.text("name") ?: return null
        if (!url.startsWith("https://")) return null
        return AppRelease(
            tag = tag,
            version = tag.trimStart('v', 'V'),
            notes = root.text("body").orEmpty().trim(),
            apkUrl = url,
            apkName = name.replace(Regex("[^A-Za-z0-9._-]"), "_"),
            size = asset["size"]?.jsonPrimitive?.longOrNull ?: 0L
        )
    }

    private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

    private fun store(release: AppRelease?, etag: String?) {
        prefs.edit {
            if (release == null) {
                remove(KEY_TAG)
                remove(KEY_VERSION)
                remove(KEY_NOTES)
                remove(KEY_URL)
                remove(KEY_NAME)
                remove(KEY_SIZE)
                remove(KEY_ETAG)
            } else {
                putString(KEY_TAG, release.tag)
                putString(KEY_VERSION, release.version)
                putString(KEY_NOTES, release.notes)
                putString(KEY_URL, release.apkUrl)
                putString(KEY_NAME, release.apkName)
                putLong(KEY_SIZE, release.size)
                if (etag != null) putString(KEY_ETAG, etag) else remove(KEY_ETAG)
            }
        }
        if (release == null) clearDownloads()
    }

    private fun cached(): AppRelease? {
        val tag = prefs.getString(KEY_TAG, null) ?: return null
        return AppRelease(
            tag = tag,
            version = prefs.getString(KEY_VERSION, null) ?: tag.trimStart('v', 'V'),
            notes = prefs.getString(KEY_NOTES, null).orEmpty(),
            apkUrl = prefs.getString(KEY_URL, null) ?: return null,
            apkName = prefs.getString(KEY_NAME, null) ?: return null,
            size = prefs.getLong(KEY_SIZE, 0L)
        )
    }

    private fun installedInfo(flags: Int): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, flags)
        }
    }.getOrNull()

    private fun archiveInfo(file: File): PackageInfo? = runCatching {
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
        }
    }.getOrNull()

    private fun signers(info: PackageInfo): Set<String> {
        val signing = info.signingInfo ?: return emptySet()
        val certificates = if (signing.hasMultipleSigners()) signing.apkContentsSigners else signing.signingCertificateHistory
        val digest = MessageDigest.getInstance("SHA-256")
        return certificates.orEmpty().map { signature ->
            digest.digest(signature.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun userAgent() = "DarmixStudio/${installedVersion.ifEmpty { "0" }} (Android ${Build.VERSION.RELEASE})"

    companion object {
        private const val LATEST_URL = "https://api.github.com/repos/OrlandoGalvanVargas/darmixstudio/releases/latest"
        private const val APK_PREFIX = "DarmixStudio_"
        private const val APK_MIME = "application/vnd.android.package-archive"
        private const val CHECK_INTERVAL_MS = 30L * 60L * 1000L
        private const val TIMEOUT_MS = 15_000
        private const val KEY_CHECKED_AT = "checked_at"
        private const val KEY_ETAG = "etag"
        private const val KEY_TAG = "tag"
        private const val KEY_VERSION = "version"
        private const val KEY_NOTES = "notes"
        private const val KEY_URL = "url"
        private const val KEY_NAME = "name"
        private const val KEY_SIZE = "size"

        fun isNewer(candidate: String, current: String): Boolean {
            val a = parts(candidate)
            val b = parts(current)
            if (a.isEmpty()) return false
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }

        private fun parts(version: String): List<Int> =
            version.trim().trimStart('v', 'V').substringBefore('-').split('.')
                .map { part -> part.takeWhile { it.isDigit() } }
                .takeWhile { it.isNotEmpty() }
                .map { it.toIntOrNull() ?: 0 }
    }
}
