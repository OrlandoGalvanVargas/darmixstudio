package com.darmix.darmixstudio.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.darmix.darmixstudio.DarmixStudioApp
import com.darmix.darmixstudio.data.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ProjectsStatus(val busy: String? = null, val message: String? = null)

class ProjectsViewModel(private val app: DarmixStudioApp) : ViewModel() {

    private val repository = app.repository
    val projects: StateFlow<List<Project>> = repository.projects

    private val _status = MutableStateFlow(ProjectsStatus())
    val status: StateFlow<ProjectsStatus> = _status.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { repository.refresh() }
    }

    fun create(name: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val project = repository.create(name)
            onCreated(project.id)
        }
    }

    fun delete(projectId: String) {
        viewModelScope.launch { repository.delete(projectId) }
    }

    fun rename(projectId: String, name: String) {
        viewModelScope.launch { repository.rename(projectId, name) }
    }

    fun duplicate(projectId: String) {
        if (_status.value.busy != null) return
        _status.value = ProjectsStatus(busy = "Duplicando proyecto…")
        viewModelScope.launch {
            val copy = repository.duplicate(projectId)
            _status.value = ProjectsStatus(message = if (copy != null) "Se creó «${copy.name}»" else "No se pudo duplicar el proyecto")
        }
    }

    fun backup(projectId: String, uri: Uri) {
        if (_status.value.busy != null) return
        _status.value = ProjectsStatus(busy = "Guardando respaldo…")
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openOutputStream(uri, "wt")?.use { repository.exportBackup(projectId, it) } ?: false
                }.getOrDefault(false)
            }
            _status.value = ProjectsStatus(message = if (ok) "Respaldo guardado" else "No se pudo guardar el respaldo")
        }
    }

    fun restore(uri: Uri) {
        if (_status.value.busy != null) return
        _status.value = ProjectsStatus(busy = "Restaurando respaldo…")
        viewModelScope.launch {
            val project = withContext(Dispatchers.IO) {
                runCatching { app.contentResolver.openInputStream(uri)?.use { repository.importBackup(it) } }.getOrNull()
            }
            _status.value = ProjectsStatus(
                message = if (project != null) "Se restauró «${project.name}» con ${project.tracks.size} pistas" else "El archivo no es un respaldo válido de DarmixStudio"
            )
        }
    }

    fun dismissMessage() {
        _status.value = _status.value.copy(message = null)
    }
}
