package com.darmix.darmixstudio.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

class AudioGuard(
    private val context: Context,
    private val onFocusLost: () -> Unit,
    private val onOutputRemoved: () -> Unit
) {

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var holding = false
    private var listening = false

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        .setAcceptsDelayedFocusGain(false)
        .setWillPauseWhenDucked(false)
        .setOnAudioFocusChangeListener({ change ->
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    release()
                    onFocusLost()
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> onFocusLost()
            }
        }, handler)
        .build()

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) onOutputRemoved()
        }
    }

    fun start() {
        if (listening) return
        listening = runCatching {
            ContextCompat.registerReceiver(
                context,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }.isSuccess
    }

    fun acquire() {
        if (holding) return
        holding = runCatching { audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED }
            .getOrDefault(false)
    }

    fun release() {
        if (!holding) return
        runCatching { audioManager.abandonAudioFocusRequest(focusRequest) }
        holding = false
    }

    fun shutdown() {
        release()
        if (listening) {
            runCatching { context.unregisterReceiver(noisyReceiver) }
            listening = false
        }
    }
}
