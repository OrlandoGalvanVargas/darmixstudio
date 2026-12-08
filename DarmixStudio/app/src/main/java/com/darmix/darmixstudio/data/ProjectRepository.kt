package com.darmix.darmixstudio.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ProjectRepository(context: Context) {

    private val root = File(context.filesDir, "projects").apply { mkdirs() }
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val mutex = Mutex()
    private val _projects = MutableStateFlow<List<Project>>(emptyList())
    val projects: StateFlow<List<Project>> = _projects.asStateFlow()

    fun projectDir(projectId: String): File = File(root, projectId).apply { mkdirs() }

    fun takesDir(projectId: String): File = File(projectDir(projectId), TAKES_DIR).apply { mkdirs() }

    fun takeFile(projectId: String, fileName: String): File = File(takesDir(projectId), fileName)

    suspend fun refresh() = withContext(Dispatchers.IO) {
        mutex.withLock {
            _projects.value = root.listFiles()
                ?.filter { it.isDirectory }
                ?.mapNotNull { loadUnlocked(it.name) }
                ?.sortedByDescending { it.updatedAt }
                ?: emptyList()
        }
    }

    suspend fun create(name: String): Project = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val project = Project(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { "Proyecto sin título" },
            createdAt = now,
            updatedAt = now
        )
        mutex.withLock { writeUnlocked(project) }
        refresh()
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

    suspend fun delete(projectId: String) = withContext(Dispatchers.IO) {
        mutex.withLock { File(root, projectId).deleteRecursively() }
        _projects.value = _projects.value.filter { it.id != projectId }
    }

    suspend fun rename(projectId: String, name: String) {
        val project = load(projectId) ?: return
        save(project.copy(name = name.trim().ifEmpty { project.name }))
    }

    suspend fun duplicate(projectId: String): Project? = withContext(Dispatchers.IO) {
        val copy = mutex.withLock {
            val source = loadUnlocked(projectId) ?: return@withLock null
            val now = System.currentTimeMillis()
            val target = source.copy(id = UUID.randomUUID().toString(), name = "${source.name} (copia)", createdAt = now, updatedAt = now)
            val from = File(File(root, projectId), TAKES_DIR)
            val to = File(File(root, target.id), TAKES_DIR).apply { mkdirs() }
            referencedFiles(source).forEach { name ->
                val file = File(from, name)
                if (file.exists()) file.copyTo(File(to, name), overwrite = true)
            }
            writeUnlocked(target)
            target
        }
        refresh()
        copy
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
                referencedFiles(project).forEach { name ->
                    val file = File(takes, name)
                    if (!file.exists()) return@forEach
                    zip.putNextEntry(ZipEntry("$TAKES_DIR/$name"))
                    file.inputStream().use { it.copyTo(zip, BUFFER) }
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
            val stagedTakes = File(staging, TAKES_DIR).apply { mkdirs() }
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    when {
                        entry.isDirectory -> Unit
                        name == PROJECT_FILE -> manifest = zip.readBytes().decodeToString()
                        name.startsWith("$TAKES_DIR/") -> {
                            val fileName = name.removePrefix("$TAKES_DIR/")
                            if (fileName.isNotEmpty() && !fileName.contains('/') && !fileName.contains('\\') && !fileName.startsWith(".")) {
                                File(stagedTakes, fileName).outputStream().use { zip.copyTo(it, BUFFER) }
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
            val text = manifest ?: return@withContext null
            val original = runCatching { json.decodeFromString(Project.serializer(), text) }.getOrNull() ?: return@withContext null
            val usable = original.tracks.filter { File(stagedTakes, it.fileName).exists() }.map { track ->
                val processed = track.processedFileName
                if (processed != null && !File(stagedTakes, processed).exists()) {
                    track.copy(processedFileName = null, processedSignature = null, processingInfo = null)
                } else {
                    track
                }
            }
            val now = System.currentTimeMillis()
            val clash = _projects.value.any { it.name == original.name }
            val restored = original.copy(
                id = UUID.randomUUID().toString(),
                name = if (clash) "${original.name} (restaurado)" else original.name,
                tracks = usable,
                updatedAt = now
            )
            mutex.withLock {
                val target = File(File(root, restored.id), TAKES_DIR).apply { mkdirs() }
                stagedTakes.listFiles()?.forEach { file ->
                    if (!file.renameTo(File(target, file.name))) file.copyTo(File(target, file.name), overwrite = true)
                }
                writeUnlocked(restored)
            }
            refresh()
            restored
        } catch (_: Exception) {
            null
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun referencedFiles(project: Project): Set<String> =
        project.tracks.flatMap { listOfNotNull(it.fileName, it.processedFileName) }.toSet()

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

    private companion object {
        const val PROJECT_FILE = "project.json"
        const val TAKES_DIR = "takes"
        const val BUFFER = 1 shl 16
    }
}
