package com.argaming.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.argaming.app.R

/**
 * Short game sounds. The glass break is a recording; the roll and the soft impact are
 * generated (see SOUNDS.md). The 0.5x replay plays the same break at a lower rate so it
 * matches the slow motion instead of fighting it.
 */
class SoundPlayer(context: Context) {

    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val breakA = pool.load(context, R.raw.glass_break, 1)
    private val breakB = pool.load(context, R.raw.glass_break_2, 1)
    private val roll = pool.load(context, R.raw.ball_roll, 1)
    private val impact = pool.load(context, R.raw.ball_impact, 1)
    private var rollStream = 0

    fun playBreak(slow: Boolean = false, variant: Int = 0) {
        val id = if (variant % 2 == 0) breakA else breakB
        pool.play(id, 0.85f, 0.85f, 1, 0, if (slow) 0.62f else 1f)
    }

    fun startRoll() {
        if (rollStream != 0) return
        rollStream = pool.play(roll, 0.5f, 0.5f, 1, -1, 1f)
    }

    fun stopRoll(withImpact: Boolean = true) {
        if (rollStream != 0) {
            pool.stop(rollStream)
            rollStream = 0
        }
        if (withImpact) pool.play(impact, 0.6f, 0.6f, 1, 0, 1f)
    }

    fun playImpact() = pool.play(impact, 0.7f, 0.7f, 1, 0, 1f)

    fun release() {
        pool.release()
    }
}
