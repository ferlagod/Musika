package com.ferlagod.musika.playback

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Envuelve el [ExoPlayer] de la sesión para aplicar un micro-fundido (~160 ms) al pausar y
 * reanudar, evitando cortes secos tanto desde la app como desde auriculares, notificación o
 * Android Auto. Respeta [targetGain] (ReplayGain) y se desactiva al instante si el ajuste está
 * apagado o hay un crossfade en marcha.
 */
@OptIn(UnstableApi::class)
class SmoothFadePlayer(
    private val exo: ExoPlayer,
    private val scope: CoroutineScope,
    private val isEnabled: () -> Boolean,
    private val targetGain: () -> Float,
    private val isCrossfading: () -> Boolean,
) : ForwardingPlayer(exo) {

    private var rampJob: Job? = null

    override fun play() {
        rampJob?.cancel()
        rampJob = null
        if (!isEnabled() || isCrossfading() || exo.playWhenReady) {
            super.play()
            return
        }
        val gain = targetGain()
        exo.volume = 0f
        super.play()
        rampJob = scope.launch {
            ramp(from = 0f, to = gain, durationMs = FADE_IN_MS)
            rampJob = null
        }
    }

    override fun pause() {
        rampJob?.cancel()
        rampJob = null
        if (!isEnabled() || isCrossfading() || !exo.isPlaying) {
            super.pause()
            return
        }
        val startVol = exo.volume
        rampJob = scope.launch {
            ramp(from = startVol, to = 0f, durationMs = FADE_OUT_MS)
            super.pause()
            exo.volume = targetGain()
            rampJob = null
        }
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady) play() else pause()
    }

    fun cancelFade() {
        rampJob?.cancel()
        rampJob = null
    }

    private suspend fun ramp(from: Float, to: Float, durationMs: Long) {
        val steps = (durationMs / STEP_MS).toInt().coerceAtLeast(1)
        for (i in 1..steps) {
            val f = i.toFloat() / steps
            exo.volume = (from + (to - from) * f).coerceIn(0f, 1f)
            delay(STEP_MS)
        }
        exo.volume = to.coerceIn(0f, 1f)
    }

    private companion object {
        const val FADE_IN_MS = 180L
        const val FADE_OUT_MS = 140L
        const val STEP_MS = 16L
    }
}
