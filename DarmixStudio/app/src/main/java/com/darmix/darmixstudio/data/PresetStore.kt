package com.darmix.darmixstudio.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class EffectPreset(
    val id: String,
    val name: String,
    val bass: Boolean,
    val effects: TrackEffects,
    val createdAt: Long,
    val updatedAt: Long = createdAt,
    val voice: Boolean = false,
    val vocal: Boolean = false
) {
    val styleId: String get() = STYLE_PREFIX + id

    val kind: Int get() = if (vocal) TrackEffects.KIND_VOCAL else if (voice) TrackEffects.KIND_VOICE else if (bass) TrackEffects.KIND_BASS else TrackEffects.KIND_GUITAR

    companion object {
        const val STYLE_PREFIX = "ajuste:"
    }
}

class PresetStore(context: Context) {

    private val file = File(context.filesDir, "effect_presets.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val serializer = ListSerializer(EffectPreset.serializer())
    private val mutex = Mutex()
    private val _presets = MutableStateFlow(read())
    val presets: StateFlow<List<EffectPreset>> = _presets.asStateFlow()

    fun find(styleId: String): EffectPreset? {
        if (!styleId.startsWith(EffectPreset.STYLE_PREFIX)) return null
        val id = styleId.removePrefix(EffectPreset.STYLE_PREFIX)
        return _presets.value.firstOrNull { it.id == id }
    }

    fun existing(name: String, kind: Int): EffectPreset? =
        _presets.value.firstOrNull { it.kind == kind && it.name.equals(name.trim(), ignoreCase = true) }

    suspend fun save(name: String, effects: TrackEffects): EffectPreset {
        val clean = name.trim().ifEmpty { "Mi ajuste" }
        val now = System.currentTimeMillis()
        val stored = effects.copy(enabled = true, style = EffectStyle.CUSTOM)
        val previous = existing(clean, effects.kind)
        val preset = previous?.copy(name = clean, effects = stored, updatedAt = now)
            ?: EffectPreset(
                UUID.randomUUID().toString(), clean, effects.kind == TrackEffects.KIND_BASS, stored, now,
                voice = effects.kind == TrackEffects.KIND_VOICE,
                vocal = effects.kind == TrackEffects.KIND_VOCAL
            )
        commit(_presets.value.filter { it.id != preset.id } + preset)
        return preset
    }

    suspend fun rename(id: String, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        commit(_presets.value.map { if (it.id == id) it.copy(name = clean, updatedAt = System.currentTimeMillis()) else it })
    }

    suspend fun delete(id: String) {
        commit(_presets.value.filter { it.id != id })
    }

    private suspend fun commit(list: List<EffectPreset>) {
        val sorted = list.sortedBy { it.name.lowercase() }
        _presets.value = sorted
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val temp = File(file.parentFile, file.name + ".tmp")
                temp.writeText(json.encodeToString(serializer, sorted))
                if (!temp.renameTo(file)) {
                    file.writeText(temp.readText())
                    temp.delete()
                }
            }
        }
    }

    private fun read(): List<EffectPreset> = runCatching {
        if (file.exists()) json.decodeFromString(serializer, file.readText()).sortedBy { it.name.lowercase() } else emptyList()
    }.getOrDefault(emptyList())
}
