package com.darmix.darmixstudio.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ProjectRepository(context: Context) {

    private val appContext = context.applicationContext
    private val root = File(context.filesDir, "projects").apply { mkdirs() }
    private val trash = File(context.filesDir, "projects_trash")
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val mutex = Mutex()
    private val _projects = MutableStateFlow<List<Project>>(emptyList())
    val projects: StateFlow<List<Project>> = _projects.asStateFlow()
    @Volatile
    private var cleaned = false
    private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun projectDir(projectId: String): File = File(root, projectId).apply { mkdirs() }

    fun takesDir(projectId: String): File = File(projectDir(projectId), TAKES_DIR).apply { mkdirs() }

    fun takeFile(projectId: String, fileName: String): File = File(takesDir(projectId), fileName)

    fun coverFile(project: Project): File? {
        val name = project.coverFile ?: return null
        if (project.icon != ProjectIcon.IMAGE || !isSafeName(name)) return null
        return File(File(root, project.id), name)
    }

    private fun existingCover(project: Project): File? = coverFile(project)?.takeIf { it.isFile }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        if (!cleaned) {
            cleaned = true
            trash.deleteRecursively()
            CoverImages.cleanPending(appContext)
        }
        mutex.withLock {
            _projects.value = root.listFiles()
                ?.filter { it.isDirectory }
                ?.mapNotNull { loadUnlocked(it.name) }
                ?.sortedByDescending { it.updatedAt }
                ?: emptyList()
        }
    }

    fun isNameTaken(name: String, excludeId: String? = null): Boolean {
        val key = nameKey(cleanName(name))
        if (key.isEmpty()) return false
        return _projects.value.any { it.id != excludeId && nameKey(it.name) == key }
    }

    fun nextUntitledName(): String = uniqueName(DEFAULT_NAME, null, _projects.value)

    suspend fun create(name: String, icon: String = ProjectIcon.WAVE, pendingCover: File? = null): Project = withContext(Dispatchers.IO) {
        val project = mutex.withLock {
            val now = System.currentTimeMillis()
            val current = _projects.value
            val id = UUID.randomUUID().toString()
            val dir = projectDir(id)
            val cover = placeCover(dir, icon, pendingCover)
            val created = Project(
                id = id,
                name = uniqueName(cleanName(name).ifEmpty { DEFAULT_NAME }, null, current),
                icon = if (cover != null) ProjectIcon.IMAGE else symbolOrWave(icon),
                coverFile = cover,
                colorIndex = pickColor(current),
                createdAt = now,
                updatedAt = now
            )
            writeUnlocked(created)
            _projects.value = listOf(created) + current.filter { it.id != id }
            created
        }
        pendingCover?.delete()
        project
    }

    suspend fun load(projectId: String): Project? = withContext(Dispatchers.IO) {
        mutex.withLock { loadUnlocked(projectId) }
    }

    suspend fun save(project: Project): Project = withContext(Dispatchers.IO) {
        val updated = project.copy(updatedAt = System.currentTimeMillis())
        mutex.withLock { writeUnlocked(updated) }
        _projects.value = (_projects.value.filter { it.id != updated.id } + updated).sortedByDescending { it.updatedAt }
        updated
    }

    suspend fun touch(projectId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val project = loadUnlocked(projectId) ?: return@withLock
            val updated = project.copy(updatedAt = System.currentTimeMillis())
            writeUnlocked(updated)
            _projects.value = (_projects.value.filter { it.id != projectId } + updated).sortedByDescending { it.updatedAt }
        }
    }

    suspend fun delete(projectId: String) = withContext(Dispatchers.IO + NonCancellable) {
        val removed = mutex.withLock {
            val dir = File(root, projectId)
            _projects.value = _projects.value.filter { it.id != projectId }
            if (!dir.exists()) return@withLock null
            trash.mkdirs()
            val target = File(trash, "${projectId}_${System.currentTimeMillis()}")
            if (dir.renameTo(target)) target else {
                dir.deleteRecursively()
                null
            }
        }
        if (removed != null) cleanup.launch { removed.deleteRecursively() }
        Unit
    }

    suspend fun rename(projectId: String, name: String) {
        val project = load(projectId) ?: return
        update(projectId, name, project.icon, null)
    }

    suspend fun update(projectId: String, name: String, icon: String, pendingCover: File?): Project? = withContext(Dispatchers.IO) {
        val updated = mutex.withLock {
            val project = loadUnlocked(projectId) ?: return@withLock null
            val dir = File(root, projectId)
            val cleanedName = cleanName(name)
            val finalName = when {
                cleanedName.isEmpty() -> project.name
                nameKey(cleanedName) == nameKey(project.name) -> cleanedName
                else -> uniqueName(cleanedName, projectId, _projects.value)
            }
            val oldCover = project.coverFile
            val newCover = when {
                icon != ProjectIcon.IMAGE -> null
                pendingCover != null -> placeCover(dir, icon, pendingCover) ?: oldCover?.takeIf { isSafeName(it) && File(dir, it).isFile }
                else -> oldCover?.takeIf { isSafeName(it) && File(dir, it).isFile }
            }
            if (oldCover != null && oldCover != newCover && isSafeName(oldCover)) File(dir, oldCover).delete()
            val result = project.copy(
                name = finalName,
                icon = if (newCover != null) ProjectIcon.IMAGE else symbolOrWave(icon),
                coverFile = newCover,
                updatedAt = System.currentTimeMillis()
            )
            writeUnlocked(result)
            _projects.value = (_projects.value.filter { it.id != projectId } + result).sortedByDescending { it.updatedAt }
            result
        }
        pendingCover?.delete()
        updated
    }

    suspend fun duplicate(projectId: String): Project? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val source = loadUnlocked(projectId) ?: return@withLock null
            val now = System.currentTimeMillis()
            val current = _projects.value
            val id = UUID.randomUUID().toString()
            val targetDir = File(root, id)
            try {
                val from = File(File(root, projectId), TAKES_DIR)
                val to = File(targetDir, TAKES_DIR).apply { mkdirs() }
                for (name in referencedFiles(source)) {
                    val file = File(from, name)
                    if (file.isFile) copyCancellable(file, File(to, name))
                }
                val sourceCover = existingCover(source)
                val coverName = if (sourceCover != null) {
                    val name = newCoverName()
                    copyCancellable(sourceCover, File(targetDir, name))
                    name
                } else {
                    null
                }
                currentCoroutineContext().ensureActive()
                val target = source.copy(
                    id = id,
                    name = suffixedName(source.name, COPY_SUFFIX, current),
                    icon = if (coverName != null) ProjectIcon.IMAGE else symbolOrWave(source.icon),
                    coverFile = coverName,
                    colorIndex = pickColor(current, source.paletteIndex()),
                    createdAt = now,
                    updatedAt = now
                )
                withContext(NonCancellable) { writeUnlocked(target) }
                _projects.value = listOf(target) + current
                target
            } catch (e: CancellationException) {
                targetDir.deleteRecursively()
                throw e
            } catch (_: Exception) {
                targetDir.deleteRecursively()
                null
            }
        }
    }

    suspend fun exportBackup(projectId: String, output: OutputStream): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val project = loadUnlocked(projectId) ?: return@withLock false
            val takes = File(File(root, projectId), TAKES_DIR)
            ZipOutputStream(output.buffered()).use { zip ->
                zip.setLevel(Deflater.BEST_SPEED)
                zip.putNextEntry(ZipEntry(PROJECT_FILE))
                zip.write(json.encodeToString(Project.serializer(), project).toByteArray())
                zip.closeEntry()
                for (name in referencedFiles(project)) {
                    val file = File(takes, name)
                    if (!file.isFile) continue
                    zip.putNextEntry(ZipEntry("$TAKES_DIR/$name"))
                    file.inputStream().use { copyCancellable(it, zip) }
                    zip.closeEntry()
                }
                val cover = existingCover(project)
                if (cover != null) {
                    zip.putNextEntry(ZipEntry("$COVER_DIR/${cover.name}"))
                    cover.inputStream().use { copyCancellable(it, zip) }
                    zip.closeEntry()
                }
            }
            true
        }
    }

    suspend fun importBackup(input: InputStream): Project? = withContext(Dispatchers.IO) {
        val staging = File(root.parentFile, "restore_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            var manifest: String? = null
            var stagedCover: File? = null
            val stagedTakes = File(staging, TAKES_DIR).apply { mkdirs() }
            val stagedCovers = File(staging, COVER_DIR).apply { mkdirs() }
            var entries = 0
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val entry = zip.nextEntry ?: break
                    entries++
                    if (entries > MAX_ENTRIES) return@withContext null
                    val name = entry.name
                    when {
                        entry.isDirectory -> Unit
                        name == PROJECT_FILE -> {
                            val bytes = readLimited(zip, MAX_MANIFEST) ?: return@withContext null
                            manifest = bytes.decodeToString()
                        }
                        name.startsWith("$TAKES_DIR/") -> {
                            val fileName = name.removePrefix("$TAKES_DIR/")
                            if (isSafeName(fileName)) {
                                File(stagedTakes, fileName).outputStream().use { copyCancellable(zip, it) }
                            }
                        }
                        name.startsWith("$COVER_DIR/") -> {
                            val fileName = name.removePrefix("$COVER_DIR/")
                            if (isSafeName(fileName) && stagedCover == null) {
                                val file = File(stagedCovers, fileName)
                                val bytes = readLimited(zip, MAX_COVER)
                                if (bytes != null) {
                                    file.writeBytes(bytes)
                                    if (CoverImages.isValidImage(file)) stagedCover = file else file.delete()
                                }
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
            val text = manifest ?: return@withContext null
            val original = runCatching { json.decodeFromString(Project.serializer(), text) }.getOrNull() ?: return@withContext null
            val usable = original.tracks.filter { isSafeName(it.fileName) && File(stagedTakes, it.fileName).isFile }.map { track ->
                val processed = track.processedFileName
                if (processed != null && (!isSafeName(processed) || !File(stagedTakes, processed).isFile)) {
                    track.copy(processedFileName = null, processedSignature = null, processingInfo = null)
                } else {
                    track
                }
            }
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
                mutex.withLock {
                    val current = _projects.value
                    val now = System.currentTimeMillis()
                    val baseName = cleanName(original.name).ifEmpty { DEFAULT_NAME }
                    val cover = stagedCover
                    val coverName = if (cover != null) newCoverName() else null
                    val restored = original.copy(
                        id = UUID.randomUUID().toString(),
                        name = if (isTaken(baseName, null, current)) suffixedName(baseName, RESTORED_SUFFIX, current) else baseName,
                        tracks = usable,
                        icon = if (coverName != null) ProjectIcon.IMAGE else symbolOrWave(original.icon),
                        coverFile = coverName,
                        colorIndex = pickColor(current),
                        updatedAt = now
                    )
                    val dir = File(root, restored.id)
                    val target = File(dir, TAKES_DIR).apply { mkdirs() }
                    stagedTakes.listFiles()?.forEach { file ->
                        if (!file.renameTo(File(target, file.name))) file.copyTo(File(target, file.name), overwrite = true)
                    }
                    if (cover != null && coverName != null) {
                        val destination = File(dir, coverName)
                        if (!cover.renameTo(destination)) cover.copyTo(destination, overwrite = true)
                    }
                    writeUnlocked(restored)
                    _projects.value = listOf(restored) + current
                    restored
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } finally {
            withContext(NonCancellable) { staging.deleteRecursively() }
        }
    }

    private fun placeCover(dir: File, icon: String, pending: File?): String? {
        if (icon != ProjectIcon.IMAGE || pending == null || !CoverImages.isValidImage(pending)) return null
        val name = newCoverName()
        val target = File(dir, name)
        return try {
            pending.copyTo(target, overwrite = true)
            name
        } catch (_: Exception) {
            target.delete()
            null
        }
    }

    private fun symbolOrWave(icon: String): String {
        val normalized = ProjectIcon.normalize(icon)
        return if (normalized == ProjectIcon.IMAGE) ProjectIcon.WAVE else normalized
    }

    private fun pickColor(current: List<Project>, avoid: Int? = null): Int {
        val blocked = setOfNotNull(avoid, current.firstOrNull()?.paletteIndex())
        val options = (0 until PALETTE_SIZE).filter { it !in blocked }.ifEmpty { (0 until PALETTE_SIZE).toList() }
        return options.random()
    }

    private fun suffixedName(base: String, suffix: String, current: List<Project>): String {
        val clean = cleanName(base).ifEmpty { DEFAULT_NAME }
        var attempt = 1
        while (true) {
            val tail = if (attempt == 1) " ($suffix)" else " ($suffix $attempt)"
            val candidate = fit(clean, tail)
            if (!isTaken(candidate, null, current)) return candidate
            attempt++
        }
    }

    private fun uniqueName(base: String, excludeId: String?, current: List<Project>): String {
        val clean = cleanName(base).ifEmpty { DEFAULT_NAME }
        if (!isTaken(clean, excludeId, current)) return clean
        var attempt = 2
        while (true) {
            val candidate = fit(clean, " $attempt")
            if (!isTaken(candidate, excludeId, current)) return candidate
            attempt++
        }
    }

    private fun fit(base: String, tail: String): String {
        val room = (NAME_MAX - tail.length).coerceAtLeast(1)
        return safeTake(base, room).trimEnd() + tail
    }

    private fun isTaken(name: String, excludeId: String?, current: List<Project>): Boolean {
        val key = nameKey(name)
        return current.any { it.id != excludeId && nameKey(it.name) == key }
    }

    private fun nameKey(name: String): String = name.trim().lowercase(Locale.ROOT)

    private fun newCoverName(): String = "cover_${System.currentTimeMillis()}_${(1000..9999).random()}.jpg"

    private suspend fun copyCancellable(from: File, to: File) {
        to.parentFile?.mkdirs()
        from.inputStream().use { input -> to.outputStream().use { output -> copyCancellable(input, output) } }
    }

    private suspend fun copyCancellable(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(BUFFER)
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
        }
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray? {
        val buffer = ByteArray(BUFFER)
        val out = java.io.ByteArrayOutputStream()
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (out.size() + read > limit) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun isSafeName(name: String): Boolean =
        name.isNotEmpty() && !name.contains('/') && !name.contains('\\') && !name.startsWith(".") && name.length <= 160

    private fun referencedFiles(project: Project): Set<String> =
        project.tracks.flatMap { listOfNotNull(it.fileName, it.processedFileName) }.filter { isSafeName(it) }.toSet()

    private fun loadUnlocked(projectId: String): Project? {
        val file = File(File(root, projectId), PROJECT_FILE)
        if (!file.exists()) return null
        return runCatching { json.decodeFromString(Project.serializer(), file.readText()) }.getOrNull()
    }

    private fun writeUnlocked(project: Project) {
        val dir = projectDir(project.id)
        val target = File(dir, PROJECT_FILE)
        val temp = File(dir, "$PROJECT_FILE.tmp")
        temp.writeText(json.encodeToString(Project.serializer(), project))
        if (!temp.renameTo(target)) {
            target.delete()
            temp.renameTo(target)
        }
    }

    companion object {
        const val NAME_MAX = 40
        const val DEFAULT_NAME = "Proyecto sin título"
        const val PALETTE_SIZE = 4
        private const val COPY_SUFFIX = "copia"
        private const val RESTORED_SUFFIX = "restaurado"
        private const val PROJECT_FILE = "project.json"
        private const val TAKES_DIR = "takes"
        private const val COVER_DIR = "cover"
        private const val BUFFER = 1 shl 16
        private const val MAX_ENTRIES = 5000
        private const val MAX_MANIFEST = 8 * 1024 * 1024
        private const val MAX_COVER = 12 * 1024 * 1024

        fun cleanName(raw: String): String {
            val collapsed = raw.map { if (it.isISOControl() || it == ' ' || it == ' ') ' ' else it }
                .joinToString("")
                .replace(Regex("\\s+"), " ")
                .trim()
            return safeTake(collapsed, NAME_MAX).trim()
        }

        private fun safeTake(text: String, count: Int): String {
            if (text.length <= count) return text
            val cut = if (count > 0 && Character.isHighSurrogate(text[count - 1])) count - 1 else count
            return text.substring(0, cut.coerceAtLeast(0))
        }
    }
}

fun Project.paletteIndex(): Int =
    if (colorIndex in 0 until ProjectRepository.PALETTE_SIZE) colorIndex else (id.hashCode() and Int.MAX_VALUE) % ProjectRepository.PALETTE_SIZE
