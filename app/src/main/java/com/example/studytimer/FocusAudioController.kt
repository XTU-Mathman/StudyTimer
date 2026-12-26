package com.example.studytimer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper

/** Service-owned audio: follows the same phase/pause state even in background. */
class FocusAudioController(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private val manager = requireNotNull(context.getSystemService(AudioManager::class.java))
    private val noise = WhiteNoiseEngine()
    private var player: MediaPlayer? = null
    private var wanted = false
    private var focus = false
    private var focusRequest: AudioFocusRequest? = null

    fun update(session: FocusSession?) {
        val shouldPlay = session != null && session.phase == TimerPhase.WORK && !session.paused
        if (shouldPlay == wanted) return
        wanted = shouldPlay
        if (!wanted) { release(); return }
        if (!WhiteNoiseStorage.isEnabled(context) && !MusicStorage.isEnabled(context)) return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener({ change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_GAIN -> if (wanted && !focus) { focus = true; startSources() }
                    AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                        focus = false; stopSources()
                    }
                }
            }, handler).build()
        focusRequest = request
        focus = manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (focus) startSources()
    }

    private fun startSources() {
        if (WhiteNoiseStorage.isEnabled(context)) {
            WhiteNoiseStorage.getSelectedType(context)?.let {
                noise.volume = AudioSettingsStorage.getNoiseVolume(context) / 100f
                noise.play(it)
            }
        }
        if (MusicStorage.isEnabled(context)) {
            val track = MusicStorage.getSelectedTrack(context) ?: return
            val volume = AudioSettingsStorage.getMusicVolume(context) / 100f
            val fadeSeconds = AudioSettingsStorage.getFadeInSeconds(context).coerceIn(0, 30)
            val p = MediaPlayer()
            player = p
            try {
                p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                p.setDataSource(track.path)
                p.isLooping = true
                p.setOnPreparedListener { ready ->
                    if (player !== ready || !wanted || !focus) return@setOnPreparedListener
                    val initial = if (fadeSeconds == 0) volume else 0f
                    ready.setVolume(initial, initial)
                    ready.start()
                    if (fadeSeconds > 0) for (step in 1..20) {
                        handler.postDelayed({
                            if (player === ready && wanted && focus) {
                                val level = volume * step / 20f
                                ready.setVolume(level, level)
                            }
                        }, fadeSeconds * 1000L * step / 20)
                    }
                }
                p.setOnErrorListener { failed, _, _ ->
                    if (player === failed) { player = null; failed.release() }
                    true
                }
                p.prepareAsync()
            } catch (_: Exception) {
                p.release(); if (player === p) player = null
            }
        }
    }

    private fun stopSources() {
        handler.removeCallbacksAndMessages(null)
        noise.stop()
        val p = player
        player = null
        try { p?.release() } catch (_: Exception) {}
    }

    fun release() {
        wanted = false
        stopSources()
        focusRequest?.let { manager.abandonAudioFocusRequest(it) }
        focusRequest = null
        focus = false
    }
}

