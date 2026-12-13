package com.darmix.darmixstudio.ui

import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.darmix.darmixstudio.DarmixStudioApp
import com.darmix.darmixstudio.data.CoverImages
import com.darmix.darmixstudio.data.Project
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class NoticeKind { DUPLICATED, BACKUP, RESTORED, DELETED, UPDATED, CANCELLED, ERROR }

data class Notice(
    val title: String,
    val detail: String,
    val highlight: String? = null,
    val kind: NoticeKind,
    val id: Long = System.nanoTime()
)

data class ProjectsStatus(
    val busy: String? = null,
    val cancellable: Boolean = false,
    val notice: Notice? = null
)

class ProjectsViewModel(private val app: DarmixStudioApp) : ViewModel() {

    private val repository = app.repository
    val projects: StateFlow<List<Project>> = repository.projects

    private val _status = MutableStateFlow(ProjectsStatus())
    val status: StateFlow<ProjectsStatus> = _status.asStateFlow()

    private var job: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { repository.refresh() }
    }

    fun coverOf(project: Project): File? = repository.coverFile(project)

    fun isNameTaken(name: String, excludeId: String? = null): Boolean = repository.isNameTaken(name, excludeId)

    fun untitledName(): String = repository.nextUntitledName()

    fun open(projectId: String, onOpen: (String) -> Unit) {
        viewModelScope.launch { repository.touch(projectId) }
        onOpen(projectId)
    }

    fun prepareCover(uri: Uri, onResult: (File?) -> Unit) {
        viewModelScope.launch {
            val target = CoverImages.newPendingFile(app)
            val ok = withContext(Dispatchers.IO) { CoverImages.prepare(app, uri, target) }
            onResult(if (ok) target else null)
        }
    }

    fun discardCover(file: File?) {
        if (file == null) return
        viewModelScope.launch(Dispatchers.IO) { file.delete() }
    }

    fun create(name: String, icon: String, cover: File?, onCreated: (String) -> Unit) {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            val project = runCatching { repository.create(name, icon, cover) }.getOrNull()
            if (project != null) {
                onCreated(project.id)
            } else {
                notify(Notice("No se pudo crear el proyecto", "Inténtalo de nuevo", kind = NoticeKind.ERROR))
            }
        }
    }

    fun update(projectId: String, name: String, icon: String, cover: File?) {
        viewModelScope.launch {
            val updated = runCatching { repository.update(projectId, name, icon, cover) }.getOrNull()
            if (updated != null) {
                notify(Notice("Proyecto actualizado", "Se guardaron los cambios de ${updated.name}", updated.name, NoticeKind.UPDATED))
            } else {
                notify(Notice("No se pudieron guardar los cambios", "Inténtalo de nuevo", kind = NoticeKind.ERROR))
            }
        }
    }

    fun delete(projectId: String) {
        if (job?.isActive == true) return
        val name = projects.value.firstOrNull { it.id == projectId }?.name ?: return
        _status.value = ProjectsStatus(busy = "Eliminando proyecto…")
        job = viewModelScope.launch {
            runCatching { repository.delete(projectId) }
            finish(Notice("Proyecto eliminado", "Se eliminó $name", name, NoticeKind.DELETED))
        }
    }

    fun duplicate(projectId: String) {
        if (job?.isActive == true) return
        _status.value = ProjectsStatus(busy = "Duplicando proyecto…", cancellable = true)
        job = viewModelScope.launch {
            try {
                val copy = repository.duplicate(projectId)
                if (copy != null) {
                    finish(Notice("Proyecto duplicado", "Se creó ${copy.name}", copy.name, NoticeKind.DUPLICATED))
                } else {
                    finish(Notice("No se pudo duplicar el proyecto", "Inténtalo de nuevo", kind = NoticeKind.ERROR))
                }
            } catch (e: CancellationException) {
                finish(Notice("Duplicado cancelado", "No se creó ninguna copia", kind = NoticeKind.CANCELLED))
                throw e
            }
        }
    }

    fun backup(projectId: String, uri: Uri) {
        if (job?.isActive == true) return
        val name = projects.value.firstOrNull { it.id == projectId }?.name ?: ""
        _status.value = ProjectsStatus(busy = "Guardando respaldo…", cancellable = true)
        job = viewModelScope.launch {
            try {
                val ok = withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri, "wt")?.use { repository.exportBackup(projectId, it) } ?: false
                }
                if (ok) {
                    finish(Notice("Respaldo guardado", "El respaldo de $name está listo", name, NoticeKind.BACKUP))
                } else {
                    removeDocument(uri)
                    finish(Notice("No se pudo guardar el respaldo", "Inténtalo de nuevo", kind = NoticeKind.ERROR))
                }
            } catch (e: CancellationException) {
                removeDocument(uri)
                finish(Notice("Respaldo cancelado", "No se guardó ningún archivo", kind = NoticeKind.CANCELLED))
                throw e
            } catch (_: Exception) {
                removeDocument(uri)
                finish(Notice("No se pudo guardar el respaldo", "Inténtalo de nuevo", kind = NoticeKind.ERROR))
            }
        }
    }

    fun restore(uri: Uri) {
        if (job?.isActive == true) return
        _status.value = ProjectsStatus(busy = "Restaurando respaldo…", cancellable = true)
        job = viewModelScope.launch {
            try {
                val project = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { repository.importBackup(it) }
                }
                if (project != null) {
                    val count = project.tracks.size
                    finish(
                        Notice(
                            "Respaldo restaurado",
                            "${project.name} con $count ${if (count == 1) "pista" else "pistas"}",
                            project.name,
                            NoticeKind.RESTORED
                        )
                    )
                } else {
                    finish(Notice("Respaldo no válido", "El archivo no es un respaldo de DarmixStudio", kind = NoticeKind.ERROR))
                }
            } catch (e: CancellationException) {
                finish(Notice("Restauración cancelada", "No se agregó ningún proyecto", kind = NoticeKind.CANCELLED))
                throw e
            } catch (_: Exception) {
                finish(Notice("No se pudo restaurar", "Revisa el archivo e inténtalo de nuevo", kind = NoticeKind.ERROR))
            }
        }
    }

    fun cancel() {
        if (_status.value.cancellable) job?.cancel()
    }

    fun pickerUnavailable() {
        notify(Notice("No hay una app de archivos disponible", "Instala o activa un administrador de archivos", kind = NoticeKind.ERROR))
    }

    fun dismissNotice(id: Long) {
        val current = _status.value
        if (current.notice?.id == id) _status.value = current.copy(notice = null)
    }

    private suspend fun removeDocument(uri: Uri) {
        withContext(Dispatchers.IO + NonCancellable) {
            runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) }
        }
    }

    private fun finish(notice: Notice) {
        _status.value = ProjectsStatus(notice = notice)
        expire(notice)
    }

    private fun notify(notice: Notice) {
        _status.value = _status.value.copy(notice = notice)
        expire(notice)
    }

    private var noticeJob: Job? = null

    private fun expire(notice: Notice) {
        noticeJob?.cancel()
        noticeJob = viewModelScope.launch {
            delay(NOTICE_LIFETIME_MS)
            dismissNotice(notice.id)
        }
    }

    private companion object {
        const val NOTICE_LIFETIME_MS = 2500L
    }
}
