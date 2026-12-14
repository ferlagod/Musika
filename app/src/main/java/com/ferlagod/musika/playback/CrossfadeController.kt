package com.ferlagod.musika.playback

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.ferlagod.musika.domain.model.TransitionSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Fundido encadenado real (las dos pistas suenan a la vez) sin cambiar de reproductor de sesión.
 *
 * Unos segundos antes del final se prepara un segundo ExoPlayer «de cola» con la pista actual,
 * parado justo donde empieza el fundido. Al llegar ahí, la cola sigue sonando y bajando de volumen
 * mientras el reproductor principal salta a la siguiente pista y sube. Así la notificación, Android
 * Auto y las colas solo ven un reproductor. La cola comparte la sesión de audio, de modo que el
 * ecualizador también se le aplica.
 *
 * No hay fundido si la siguiente pista es la continuación en el mismo álbum (con
 * [TransitionSettings.gaplessAlbums]) ni en «repetir una»: ahí manda el gapless de ExoPlayer.
 */
@OptIn(UnstableApi::class)
class CrossfadeController(
    private val context: Context,
    private val player: ExoPlayer,
    private val audioAttributes: AudioAttributes,
    private val audioSessionId: Int,
    private val settings: Flow<TransitionSettings>,
    private val scope: CoroutineScope,
) {
    private var config = TransitionSettings()
    private var tail: ExoPlayer? = null
    private var tailItemIndex = C.INDEX_UNSET
    private var fadeJob: Job? = null
    private var fadingTail: ExoPlayer? = null
    private var monitorJob: Job? = null
    private var settingsJob: Job? = null
    /** Índice al que salta el propio fundido: esa transición no debe cancelarlo. */
    private var ownTransitionIndex = C.INDEX_UNSET

    /**
     * Volumen de la pista actual (ReplayGain, 0..1). Todo el volumen del reproductor pasa por aquí
     * para que el fundido y la normalización no se pisen.
     */
    var trackGain: Float = 1f
        set(value) {
            field = value.coerceIn(0f, 1f)
            if (fadeJob == null) player.volume = field
        }
    /** Volumen de la pista que se despide durante el fundido (la que sonaba antes). */
    private var tailGain = 1f

    /** `true` mientras hay un fundido entre pistas en marcha. */
    val isCrossfading: Boolean get() = fadeJob != null

    /** Micro-fundido al pausar/reanudar configurado por el usuario. */
    val smoothPlayPause: Boolean get() = config.smoothPlayPause

    /** Velocidad/tono y saltar silencios: la cola del fundido debe sonar igual que el principal. */
    var playbackParameters: PlaybackParameters = PlaybackParameters.DEFAULT
    var skipSilence: Boolean = false

    fun start() {
        player.addListener(listener)
        settingsJob = scope.launch {
            settings.collect {
                config = it
                if (it.crossfadeMs <= 0) cancelAll()
            }
        }
        monitorJob = scope.launch {
            while (isActive) delay(step())
        }
    }

    fun release() {
        player.removeListener(listener)
        settingsJob?.cancel()
        monitorJob?.cancel()
        cancelAll()
    }

    /** Revisa la posición y devuelve cuánto esperar hasta la próxima comprobación. */
    private fun step(): Long {
        val fadeSetting = config.crossfadeMs
        if (fadeSetting <= 0 || fadeJob != null || !player.isPlaying) return IDLE_MS
        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0) return IDLE_MS
        // En pistas muy cortas el fundido no pasa de la mitad de su duración
        val fade = minOf(fadeSetting.toLong(), duration / 2)
        val remaining = duration - player.currentPosition

        if (remaining > fade + PRELOAD_MS) {
            if (tail != null && tailItemIndex != player.currentMediaItemIndex) releaseTail()
            return if (remaining > fade + PRELOAD_MS + 2 * IDLE_MS) IDLE_MS else ACTIVE_MS
        }
        if (!shouldCrossfade()) {
            releaseTail()
            return IDLE_MS
        }
        if (tail == null) prepareTail(startAtMs = duration - fade)
        if (remaining <= fade) {
            val t = tail
            when {
                remaining < MIN_FADE_MS -> releaseTail() // demasiado tarde: transición normal
                t != null && t.playbackState == Player.STATE_READY -> startFade(t, remaining)
            }
        }
        return ACTIVE_MS
    }

    private fun shouldCrossfade(): Boolean {
        if (!player.hasNextMediaItem() || player.repeatMode == Player.REPEAT_MODE_ONE) return false
        if (!config.gaplessAlbums) return true
        val current = player.currentMediaItem?.mediaMetadata ?: return true
        val next = player.getMediaItemAt(player.nextMediaItemIndex).mediaMetadata
        return !isAlbumContinuation(current, next)
    }

    private fun prepareTail(startAtMs: Long) {
        val item: MediaItem = player.currentMediaItem ?: return
        tailItemIndex = player.currentMediaItemIndex
        tail = ExoPlayer.Builder(context)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)
            .build()
            .apply {
                setAudioSessionId(audioSessionId)
                setMediaItem(item, startAtMs)
                volume = trackGain
                playbackParameters = this@CrossfadeController.playbackParameters
                skipSilenceEnabled = skipSilence
                prepare()
            }
    }

    private fun startFade(t: ExoPlayer, durationMs: Long) {
        tail = null
        fadingTail = t
        tailGain = trackGain
        t.play()
        player.volume = 0f
        ownTransitionIndex = player.nextMediaItemIndex
        player.seekToNextMediaItem()
        val start = SystemClock.elapsedRealtime()
        fadeJob = scope.launch {
            while (isActive) {
                val f = ((SystemClock.elapsedRealtime() - start).toFloat() / durationMs).coerceIn(0f, 1f)
                // Curva de igual potencia: el volumen total no baja a mitad del fundido
                // trackGain cambia al conocerse el ReplayGain de la pista entrante: se lee en cada paso
                player.volume = sin(f * PI / 2).toFloat() * trackGain
                t.volume = cos(f * PI / 2).toFloat() * tailGain
                if (f >= 1f) break
                delay(FADE_STEP_MS)
            }
            finishFade()
        }
    }

    private fun finishFade() {
        fadingTail?.release()
        fadingTail = null
        fadeJob = null
        player.volume = trackGain
    }

    private fun releaseTail() {
        tail?.release()
        tail = null
        tailItemIndex = C.INDEX_UNSET
    }

    private fun cancelAll() {
        releaseTail()
        fadeJob?.cancel()
        finishFade()
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (player.currentMediaItemIndex == ownTransitionIndex) {
                ownTransitionIndex = C.INDEX_UNSET
                return
            }
            // El usuario cambió de pista: fuera la cola y el fundido en curso
            cancelAll()
        }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK && fadeJob == null) releaseTail()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) cancelAll()
        }
    }

    companion object {
        private const val IDLE_MS = 500L
        private const val ACTIVE_MS = 50L
        private const val PRELOAD_MS = 2_500L
        private const val MIN_FADE_MS = 400L
        private const val FADE_STEP_MS = 30L

        /** La siguiente pista es la que sigue en el mismo disco (o el inicio del siguiente disco). */
        fun isAlbumContinuation(current: MediaMetadata, next: MediaMetadata): Boolean {
            val album = current.albumTitle?.toString()?.takeIf { it.isNotBlank() } ?: return false
            if (album != next.albumTitle?.toString()) return false
            val artist = (current.albumArtist ?: current.artist)?.toString()
            val nextArtist = (next.albumArtist ?: next.artist)?.toString()
            if (current.albumArtist != null && artist != nextArtist) return false
            val track = current.trackNumber ?: return false
            val nextTrack = next.trackNumber ?: return false
            val disc = current.discNumber ?: 1
            val nextDisc = next.discNumber ?: 1
            return (nextDisc == disc && nextTrack == track + 1) || (nextDisc == disc + 1 && nextTrack == 1)
        }
    }
}
