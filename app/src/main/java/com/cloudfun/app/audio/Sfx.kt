package com.cloudfun.app.audio

import android.media.AudioManager
import android.media.ToneGenerator
import com.cloudfun.app.modes.duel.Sound

object Sfx {
    var enabled = true
    private val generator: ToneGenerator? by lazy {
        runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 45) }.getOrNull()
    }

    fun play(sound: Sound) {
        if (!enabled) return
        val (tone, duration) = when (sound) {
            Sound.HIT -> ToneGenerator.TONE_PROP_BEEP to 60
            Sound.SHOT -> ToneGenerator.TONE_PROP_ACK to 50
            Sound.BLOCK -> ToneGenerator.TONE_CDMA_PIP to 40
            Sound.HEAL -> ToneGenerator.TONE_PROP_BEEP2 to 120
            Sound.BOOM -> ToneGenerator.TONE_CDMA_LOW_L to 220
            Sound.JUMP -> ToneGenerator.TONE_DTMF_A to 30
            Sound.WIN -> ToneGenerator.TONE_CDMA_CONFIRM to 350
            Sound.LOSE -> ToneGenerator.TONE_PROP_NACK to 350
        }
        generator?.startTone(tone, duration)
    }

    fun drain(queue: MutableList<Sound>) {
        queue.distinct().forEach(::play)
        queue.clear()
    }
}
