package com.ghostnet.game.ui

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper

/** Звуки интерфейса: клавиши, успех, тревога. Любая ошибка звука игнорируется. */
object Sfx {
    var enabled = true
    private val handler = Handler(Looper.getMainLooper())

    private fun tone(type: Int, ms: Int, volume: Int) {
        if (!enabled) return
        try {
            val g = ToneGenerator(AudioManager.STREAM_MUSIC, volume)
            g.startTone(type, ms)
            handler.postDelayed({ try { g.release() } catch (e: Exception) { } }, ms + 150L)
        } catch (e: Exception) { /* нет звука — не страшно */ }
    }

    fun key() = tone(ToneGenerator.TONE_PROP_BEEP, 40, 25)
    fun ok() = tone(ToneGenerator.TONE_PROP_ACK, 120, 40)
    fun alarm() = tone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 350, 70)
}
