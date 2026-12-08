package com.darmix.darmixstudio.audio

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

data class InputOption(val id: Int, val label: String, val type: Int)

object AudioRoutes {

    fun typeLabel(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Bocina del teléfono"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> "Bocina del teléfono"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Auricular del teléfono"
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Micrófono del teléfono"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth (modo llamada)"
        AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth LE Audio"
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bocina Bluetooth LE Audio"
        AudioDeviceInfo.TYPE_BLE_BROADCAST -> "Bluetooth LE Broadcast"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Audífonos con cable"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Audífonos con cable y micrófono"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "Audífonos USB"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "Dispositivo USB"
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> "Accesorio USB"
        AudioDeviceInfo.TYPE_HDMI -> "HDMI"
        AudioDeviceInfo.TYPE_TELEPHONY -> "Telefonía"
        else -> "Dispositivo ($type)"
    }

    fun isBluetooth(type: Int): Boolean = type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
            type == AudioDeviceInfo.TYPE_BLE_BROADCAST

    fun isSpeaker(type: Int): Boolean = type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER ||
            type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE ||
            type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE

    fun deviceName(device: AudioDeviceInfo): String {
        val product = device.productName?.toString()?.trim().orEmpty()
        val type = typeLabel(device.type)
        return if (product.isEmpty() || product.equals(Build.MODEL, ignoreCase = true) || isSpeaker(device.type) ||
            device.type == AudioDeviceInfo.TYPE_BUILTIN_MIC
        ) type else "$type · $product"
    }

    private val musicInputTypes = setOf(
        AudioDeviceInfo.TYPE_BUILTIN_MIC,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_LINE_DIGITAL,
        AudioDeviceInfo.TYPE_AUX_LINE,
        AudioDeviceInfo.TYPE_DOCK,
        AudioDeviceInfo.TYPE_DOCK_ANALOG
    )

    fun inputs(audioManager: AudioManager): List<AudioDeviceInfo> =
        audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .filter { it.isSource && it.type in musicInputTypes }
            .distinctBy { it.id }

    fun inputOptions(audioManager: AudioManager): List<InputOption> {
        val list = inputs(audioManager)
        val builtin = list.filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
        val result = mutableListOf(InputOption(0, "Automático", AudioDeviceInfo.TYPE_BUILTIN_MIC))
        builtin.forEachIndexed { index, device ->
            val suffix = if (builtin.size > 1) " ${index + 1}" else ""
            result += InputOption(device.id, "Micrófono del teléfono$suffix" + addressSuffix(device), device.type)
        }
        list.filter { it.type != AudioDeviceInfo.TYPE_BUILTIN_MIC }.forEach { device ->
            result += InputOption(device.id, deviceName(device), device.type)
        }
        return result
    }

    private fun addressSuffix(device: AudioDeviceInfo): String {
        val address = device.address.orEmpty()
        return when {
            address.contains("back", ignoreCase = true) -> " (trasero)"
            address.contains("top", ignoreCase = true) -> " (superior)"
            address.contains("bottom", ignoreCase = true) -> " (inferior)"
            else -> ""
        }
    }

    fun defaultInput(audioManager: AudioManager): AudioDeviceInfo? {
        val list = inputs(audioManager)
        val builtin = list.filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
        return builtin.firstOrNull { it.address.orEmpty().contains("bottom", ignoreCase = true) }
            ?: builtin.firstOrNull()
            ?: list.firstOrNull()
    }

    fun findDevice(audioManager: AudioManager, id: Int, inputs: Boolean): AudioDeviceInfo? {
        if (id <= 0) return null
        val flag = if (inputs) AudioManager.GET_DEVICES_INPUTS else AudioManager.GET_DEVICES_OUTPUTS
        return audioManager.getDevices(flag).firstOrNull { it.id == id }
    }

    fun activeMediaOutput(audioManager: AudioManager): AudioDeviceInfo? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val routed = runCatching { audioManager.getAudioDevicesForAttributes(attributes) }.getOrNull()
            routed?.firstOrNull()?.let { return it }
        }
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val priority = listOf(
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        )
        for (type in priority) outputs.firstOrNull { it.type == type }?.let { return it }
        return outputs.firstOrNull()
    }

    fun unprocessedSupported(audioManager: AudioManager): Boolean =
        audioManager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED)
            ?.equals("true", ignoreCase = true) == true

    fun presetLabel(preset: Int): String = when (preset) {
        NativeEngine.PRESET_UNPROCESSED -> "Sin procesar"
        NativeEngine.PRESET_VOICE_PERFORMANCE -> "Interpretación en vivo"
        NativeEngine.PRESET_CAMCORDER -> "Cámara"
        NativeEngine.PRESET_VOICE_RECOGNITION -> "Reconocimiento de voz"
        NativeEngine.PRESET_GENERIC -> "Genérico"
        else -> "Desconocido"
    }
}
