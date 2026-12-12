package com.ferlagod.musika.playback

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.data.local.file.ReplayGainReader
import com.ferlagod.musika.domain.audio.ReplayGain
import com.ferlagod.musika.domain.model.ReplayGainMode
import com.ferlagod.musika.domain.repository.EqProfileRepository
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Ajustes de sonido aplicados al reproductor del servicio:
 * - velocidad y tono (se guardan al cambiar, vengan de la app, de Android Auto o de otro control);
 * - saltar silencios;
 * - ReplayGain: volumen de cada pista según sus etiquetas (a través de [CrossfadeController], que
 *   también maneja el volumen durante los fundidos);
 * - perfil de ecualización por salida de audio y reanudar al conectar unos auriculares.
 */
@OptIn(UnstableApi::class)
class SoundController @Inject constructor(
    private val settings: SettingsRepository,
    private val library: LibraryRepository,
    private val profiles: EqProfileRepository,
    private val effects: AudioEffectsController,
    private val devices: OutputDeviceMonitor,
    private val replayGainReader: ReplayGainReader,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private lateinit var player: ExoPlayer
    private lateinit var crossfade: CrossfadeController
    private lateinit var scope: CoroutineScope
    private var replayGainMode = ReplayGainMode.OFF
    private var gainJob: Job? = null
    /** Los parámetros guardados ya se aplicaron: a partir de ahí, cada cambio se persiste. */
    private var restored = false

    fun attach(player: ExoPlayer, crossfade: CrossfadeController, scope: CoroutineScope) {
        this.player = player
        this.crossfade = crossfade
        this.scope = scope
        player.addListener(listener)

        scope.launch {
            val s = settings.sound.first()
            player.playbackParameters = PlaybackParameters(s.speed, s.pitch)
            restored = true
        }
        scope.launch {
            settings.sound.map { it.skipSilence }.distinctUntilChanged().collect { enabled ->
                player.skipSilenceEnabled = enabled
                crossfade.skipSilence = enabled
            }
        }
        scope.launch {
            settings.sound.map { it.replayGain }.distinctUntilChanged().collect { mode ->
                replayGainMode = mode
                updateGain(player.currentMediaItem)
            }
        }
        // Perfil de la salida: al cambiar de dispositivo o al asignarle otro perfil
        scope.launch {
            combine(devices.current, settings.sound.map { it.deviceProfiles }) { device, assigned -> device.key to assigned[device.key] }
                .distinctUntilChanged()
                .collect { (_, profileName) -> profileName?.let { applyProfile(it) } }
        }
        scope.launch {
            devices.connected.collect {
                val s = settings.sound.first()
                if (s.autoResumeOnConnect && player.mediaItemCount > 0 && !player.playWhenReady) {
                    if (player.playbackState == Player.STATE_IDLE) player.prepare()
                    player.play()
                }
            }
        }
    }

    fun release() {
        if (::player.isInitialized) player.removeListener(listener)
        gainJob?.cancel()
    }

    /** Aplica un perfil (del usuario o del sistema) por su nombre. */
    private suspend fun applyProfile(name: String) {
        val caps = effects.capabilities ?: return
        val profile = (profiles.observeProfiles().first() + caps.presets).firstOrNull { it.name == name } ?: return
        settings.updateEqualizer {
            it.copy(enabled = true, bandLevels = caps.fit(profile.bandLevels), bassBoost = profile.bassBoost, profileName = profile.name)
        }
    }

    private fun updateGain(item: MediaItem?) {
        gainJob?.cancel()
        val mode = replayGainMode
        val trackId = item?.mediaId?.let(MediaIds::trackIdOf)
        if (mode == ReplayGainMode.OFF || trackId == null) {
            crossfade.trackGain = 1f
            return
        }
        gainJob = scope.launch {
            val factor = withContext(io) {
                try {
                    val track = library.getTracksByIds(listOf(trackId)).firstOrNull()
                    ReplayGain.volumeFactor(track?.let(replayGainReader::read), mode)
                } catch (e: Exception) {
                    Log.w(TAG, "ReplayGain no disponible", e)
                    1f
                }
            }
            crossfade.trackGain = factor
            prefetchNext()
        }
    }

    /** Lee de antemano las etiquetas de la siguiente pista para que el cambio de volumen sea inmediato. */
    private fun prefetchNext() {
        val next = player.nextMediaItemIndex.takeIf { it in 0 until player.mediaItemCount } ?: return
        val id = MediaIds.trackIdOf(player.getMediaItemAt(next).mediaId) ?: return
        scope.launch(io) {
            runCatching { library.getTracksByIds(listOf(id)).firstOrNull()?.let(replayGainReader::read) }
        }
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = updateGain(mediaItem)

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            crossfade.playbackParameters = playbackParameters
            if (!restored) return
            scope.launch {
                settings.updateSound { it.copy(speed = playbackParameters.speed, pitch = playbackParameters.pitch) }
            }
        }
    }

    private companion object {
        const val TAG = "SoundController"
    }
}
