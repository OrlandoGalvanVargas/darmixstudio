package com.darmix.darmixstudio.ui

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.darmix.darmixstudio.R
import com.darmix.darmixstudio.data.ApkVerification
import com.darmix.darmixstudio.data.AppRelease
import com.darmix.darmixstudio.data.AppUpdates
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface UpdateState {
    data object Hidden : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Downloading(val release: AppRelease, val progress: Float?) : UpdateState
    data class NeedsPermission(val release: AppRelease) : UpdateState
    data class Ready(val release: AppRelease) : UpdateState
    data class Failed(val release: AppRelease, val reason: String) : UpdateState
}

class UpdateViewModel(app: Application) : ViewModel() {

    private val updates = AppUpdates(app)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Hidden)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    val installedVersion: String get() = updates.installedVersion

    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var postponed: String? = null
    private var file: File? = null
    private val _install = MutableStateFlow<File?>(null)
    val install: StateFlow<File?> = _install.asStateFlow()

    fun check() {
        if (!updates.enabled || checkJob?.isActive == true || _state.value !is UpdateState.Hidden) return
        checkJob = viewModelScope.launch {
            val (release, _) = updates.latest()
            if (release == null) {
                updates.clearDownloads()
                return@launch
            }
            if (release.tag != postponed && _state.value is UpdateState.Hidden) {
                _state.value = UpdateState.Available(release)
            }
        }
    }

    fun later() {
        val release = current() ?: return
        downloadJob?.cancel()
        postponed = release.tag
        _state.value = UpdateState.Hidden
    }

    fun update() {
        val release = current() ?: return
        if (downloadJob?.isActive == true) return
        _state.value = UpdateState.Downloading(release, null)
        downloadJob = viewModelScope.launch {
            try {
                val apk = updates.download(release) { progress ->
                    if (_state.value is UpdateState.Downloading) _state.value = UpdateState.Downloading(release, progress)
                }
                when (updates.verify(apk)) {
                    ApkVerification.Valid -> {
                        file = apk
                        proceed(release)
                    }
                    ApkVerification.OtherSigner -> reject(apk, release, "El archivo descargado no está firmado por DarmixStudio. Por seguridad no se instalará.")
                    ApkVerification.OtherApp -> reject(apk, release, "El archivo descargado no corresponde a DarmixStudio.")
                    ApkVerification.NotNewer -> reject(apk, release, "El archivo descargado no es más reciente que la versión instalada.")
                    ApkVerification.Damaged -> reject(apk, release, "El archivo descargado está dañado. Inténtalo de nuevo.")
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                _state.value = UpdateState.Failed(release, "No se pudo descargar la actualización. Revisa tu conexión e inténtalo de nuevo.")
            }
        }
    }

    fun cancel() {
        val release = current() ?: return
        downloadJob?.cancel()
        updates.clearDownloads()
        _state.value = UpdateState.Available(release)
    }

    fun onResume() {
        val current = _state.value
        if (current is UpdateState.NeedsPermission && updates.canInstall()) proceed(current.release)
    }

    fun permissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    fun installIntent(apk: File): Intent = updates.installIntent(apk)

    fun installLaunched(success: Boolean) {
        _install.value = null
        val release = current() ?: return
        if (!success) _state.value = UpdateState.Failed(release, "No se encontró el instalador de Android. Inténtalo de nuevo.")
    }

    fun install() {
        val release = current() ?: return
        proceed(release)
    }

    private fun proceed(release: AppRelease) {
        val apk = file?.takeIf { it.isFile } ?: updates.downloaded(release)
        if (apk == null) {
            _state.value = UpdateState.Available(release)
            return
        }
        file = apk
        if (!updates.canInstall()) {
            _state.value = UpdateState.NeedsPermission(release)
            return
        }
        _state.value = UpdateState.Ready(release)
        _install.value = apk
    }

    private fun reject(apk: File, release: AppRelease, reason: String) {
        apk.delete()
        file = null
        _state.value = UpdateState.Failed(release, reason)
    }

    private fun current(): AppRelease? = when (val s = _state.value) {
        UpdateState.Hidden -> null
        is UpdateState.Available -> s.release
        is UpdateState.Downloading -> s.release
        is UpdateState.NeedsPermission -> s.release
        is UpdateState.Ready -> s.release
        is UpdateState.Failed -> s.release
    }
}

@Composable
internal fun UpdateDialog(viewModel: UpdateViewModel, state: UpdateState) {
    val release = when (state) {
        UpdateState.Hidden -> return
        is UpdateState.Available -> state.release
        is UpdateState.Downloading -> state.release
        is UpdateState.NeedsPermission -> state.release
        is UpdateState.Ready -> state.release
        is UpdateState.Failed -> state.release
    }
    val context = LocalContext.current
    val downloading = state is UpdateState.Downloading
    DsDialogFrame(
        onDismiss = { if (!downloading) viewModel.later() },
        border = Color(0x5930A976),
        background = Brush.verticalGradient(listOf(Color(0xFF17261F), Ds.Dialogo))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(R.drawable.ds_cloud_down), contentDescription = null, tint = Ds.VerdeMarca, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Text("Actualización disponible", style = ds(17.sp, FontWeight.Bold, Ds.VerdeMarca))
        }
        Spacer(Modifier.height(18.dp))
        Text(
            buildAnnotatedString {
                append("DarmixStudio ")
                withStyle(SpanStyle(color = Ds.VerdeMarca)) { append(release.version) }
            },
            style = ds(22.sp, FontWeight.Bold, Color.White)
        )
        Spacer(Modifier.height(4.dp))
        val size = if (release.size > 0L) " · ${Formatter.formatShortFileSize(context, release.size)}" else ""
        Text("Versión instalada: ${viewModel.installedVersion}$size", style = ds(13.5.sp, FontWeight.Medium, Ds.Tenue))
        when (state) {
            is UpdateState.Available -> ReleaseNotes(release.notes)
            is UpdateState.Downloading -> DownloadProgress(state.progress, release.size, context)
            is UpdateState.NeedsPermission -> UpdateMessage(
                "Android necesita tu autorización para que DarmixStudio instale la actualización. " +
                    "Activa **Permitir de esta fuente** y regresa a la app; la instalación continuará sola."
            )
            is UpdateState.Ready -> UpdateMessage("La actualización ya se descargó y se verificó. Confirma la instalación en la ventana de Android.")
            is UpdateState.Failed -> UpdateMessage(state.reason, Ds.Rojo)
            UpdateState.Hidden -> Unit
        }
        Spacer(Modifier.height(22.dp))
        val primary: Pair<String, () -> Unit>? = when (state) {
            is UpdateState.Available -> "Actualizar" to viewModel::update
            is UpdateState.NeedsPermission -> "Abrir ajustes" to {
                try {
                    context.startActivity(viewModel.permissionIntent(context))
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                }
            }
            is UpdateState.Ready -> "Instalar" to viewModel::install
            is UpdateState.Failed -> "Reintentar" to viewModel::update
            else -> null
        }
        if (primary != null) {
            DialogButton(
                text = primary.first,
                background = Ds.Verde,
                border = null,
                textColor = Color.White,
                enabled = true,
                onClick = primary.second,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
        }
        DialogButton(
            text = if (downloading) "Cancelar" else "Más tarde",
            background = Color(0x12FFFFFF),
            border = Color(0x2EFFFFFF),
            textColor = Ds.Texto,
            enabled = true,
            onClick = if (downloading) viewModel::cancel else viewModel::later,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ReleaseNotes(notes: String) {
    val lines = cleanNotes(notes)
    if (lines.isEmpty()) return
    Spacer(Modifier.height(16.dp))
    Text("Novedades", style = ds(14.sp, FontWeight.SemiBold, Ds.Texto))
    Spacer(Modifier.height(8.dp))
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 220.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x0DFFFFFF))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        lines.forEach { line ->
            Text(
                line.text,
                style = ds(13.5.sp, if (line.heading) FontWeight.SemiBold else FontWeight.Normal, if (line.heading) Ds.Texto else Color(0xFFB4B8BD))
            )
        }
    }
}

@Composable
private fun DownloadProgress(progress: Float?, size: Long, context: Context) {
    Spacer(Modifier.height(20.dp))
    if (progress == null) {
        LinearProgressIndicator(
            color = Ds.Verde,
            trackColor = Color(0x1FFFFFFF),
            strokeCap = StrokeCap.Round,
            modifier = Modifier.fillMaxWidth().height(6.dp)
        )
    } else {
        val shown by animateFloatAsState(progress, tween(200), label = "descarga")
        LinearProgressIndicator(
            progress = { shown },
            color = Ds.Verde,
            trackColor = Color(0x1FFFFFFF),
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
            modifier = Modifier.fillMaxWidth().height(6.dp)
        )
    }
    Spacer(Modifier.height(10.dp))
    Box(Modifier.fillMaxWidth()) {
        Text("Descargando…", style = ds(13.5.sp, FontWeight.Medium, Ds.Tenue), modifier = Modifier.align(Alignment.CenterStart))
        if (progress != null) {
            val detail = if (size > 0L) {
                "${Formatter.formatShortFileSize(context, (size * progress).toLong())} de ${Formatter.formatShortFileSize(context, size)}"
            } else {
                "${(progress * 100).toInt()} %"
            }
            Text(detail, style = ds(13.5.sp, FontWeight.SemiBold, Ds.Texto), modifier = Modifier.align(Alignment.CenterEnd))
        }
    }
}

@Composable
private fun UpdateMessage(text: String, color: Color = Color(0xFFB4B8BD)) {
    Spacer(Modifier.height(16.dp))
    Text(
        buildAnnotatedString {
            text.split("**").forEachIndexed { index, part ->
                if (index % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White)) { append(part) } else append(part)
            }
        },
        style = ds(14.sp, FontWeight.Normal, color)
    )
}

private data class NoteLine(val text: String, val heading: Boolean)

private fun cleanNotes(notes: String): List<NoteLine> = notes
    .replace("\r", "")
    .lines()
    .map { it.trim() }
    .filter { it.isNotEmpty() && !it.all { c -> c == '-' || c == '=' || c == '*' } }
    .map { raw ->
        val heading = raw.startsWith("#")
        var text = raw.trimStart('#').trim()
        if (text.startsWith("- ") || text.startsWith("* ") || text.startsWith("+ ")) text = "•  " + text.substring(2).trim()
        text = text.replace("**", "").replace("__", "").replace("`", "")
        text = Regex("\\[([^\\]]+)]\\([^)]*\\)").replace(text) { it.groupValues[1] }
        NoteLine(text, heading)
    }
    .take(40)
