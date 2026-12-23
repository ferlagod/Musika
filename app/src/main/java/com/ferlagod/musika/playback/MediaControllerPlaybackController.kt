package com.ferlagod.musika.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Looper
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.ferlagod.musika.core.di.ApplicationScope
import com.ferlagod.musika.domain.model.RepeatMode
import com.ferlagod.musika.domain.playback.PlayTracksResult
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.playback.PlaybackState
import com.ferlagod.musika.domain.playback.AudioFormatInfo
import com.ferlagod.musika.domain.playback.AbRepeat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** [PlaybackController] sobre un MediaController conectado a [PlaybackService]. */
@androidx.annotation.OptIn(UnstableApi::class)
@Singleton
class MediaControllerPlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val appScope: CoroutineScope,
) : PlaybackController {

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private val connectMutex = Mutex()

    init {
        appScope.launch(Dispatchers.Main) { awaitController() }
    }

    private suspend fun awaitController(): MediaController? = withContext(Dispatchers.Main.immediate) {
        controller ?: connectMutex.withLock {
            controller ?: try {
                val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
                MediaController.Builder(context, token)
                    .setListener(object : MediaController.Listener {
                        // El servicio se destruyó o liberó la sesión: el siguiente comando reconecta
                        override fun onDisconnected(c: MediaController) {
                            if (controller === c) {
                                c.removeListener(listener)
                                controller = null
                                _state.value = _state.value.copy(isConnected = false, isPlaying = false, showPause = false)
                            }
                        }
                    })
                    .buildAsync().await().also { c ->
                    controller = c
                    c.addListener(listener)
                    updateState(c)
                }
            } catch (e: Exception) {
                Log.e(TAG, "No se pudo conectar con el servicio de reproducción", e)
                null
            }
        }
    }

    /**
     * MediaController solo admite llamadas desde el hilo principal. Los widgets (y cualquier otro
     * llamador en segundo plano) llegan desde otro hilo: ahí se pasa al principal.
     */
    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null && Looper.myLooper() == Looper.getMainLooper()) {
            block(c)
        } else {
            appScope.launch(Dispatchers.Main) { awaitController()?.let(block) }
        }
    }

    /**
     * Cada 250 ms reproduciendo (barra fluida) y cada segundo en pausa; solo emite si la posición
     * cambia, así la UI no se recompone mientras está parada.
     */
    override fun positionUpdates(): Flow<Long> = flow {
        while (true) {
            val c = controller
            emit(c?.currentPosition ?: 0L)
            delay(if (c?.isPlaying == true) 250 else 1_000)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Main)

    override fun currentPositionMs(): Long = controller?.currentPosition ?: 0L

    override fun play() = withController { it.play() }
    override fun pause() = withController { it.pause() }
    /**
     * Igual que el botón de la notificación: si la cola terminó vuelve al principio, si se paró por un
     * error la vuelve a preparar, y mientras carga cuenta como «reproduciendo» (pausar pausa).
     */
    @androidx.annotation.OptIn(UnstableApi::class)
    override fun togglePlayPause() = withController { Util.handlePlayPauseButtonAction(it) }
    override fun skipToNext() = withController { it.seekToNext() }
    override fun skipToPrevious() = withController { it.seekToPrevious() }
    override fun skipToIndex(index: Int) = withController { it.seekToDefaultPosition(index) }
    override fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }

    override fun releaseForFileEdit(): Boolean {
        var wasPlaying = false
        // stop() conserva la lista y la posición, pero cierra el archivo
        withController { wasPlaying = it.playWhenReady; it.stop() }
        return wasPlaying
    }

    override fun reloadAfterFileEdit(play: Boolean) = withController {
        it.prepare()
        if (play) it.play()
    }
    override fun setRepeatMode(mode: RepeatMode) = withController { it.repeatMode = mode.toPlayer() }
    override fun setShuffleEnabled(enabled: Boolean) = withController { it.shuffleModeEnabled = enabled }

    override fun setSpeedAndPitch(speed: Float, pitch: Float) = withController {
        it.playbackParameters = PlaybackParameters(speed, pitch)
    }

    // ---------------------------------------------------------------- Repetición A-B

    private val _abRepeat = MutableStateFlow(AbRepeat.None)
    override val abRepeat: StateFlow<AbRepeat> = _abRepeat.asStateFlow()
    private var abJob: Job? = null
    /** Pista en la que se marcó A: si cambia, el tramo deja de tener sentido. */
    private var abTrackId: Long? = null

    override fun markAbPoint() = withController { c ->
        if (_abRepeat.value == AbRepeat.None) abTrackId = c.currentMediaItem?.mediaId?.let(MediaIds::trackIdOf)
        _abRepeat.value = _abRepeat.value.mark(c.currentPosition)
        if (_abRepeat.value.isActive) {
            startAbLoop()
            // Al cerrar el tramo se salta a A para oírlo desde el principio
            _abRepeat.value.startMs?.let { c.seekTo(it) }
        }
    }

    override fun clearAbRepeat() {
        abJob?.cancel()
        abJob = null
        abTrackId = null
        _abRepeat.value = AbRepeat.None
    }

    /**
     * Vigila la posición mientras suena: al llegar a B vuelve a A. Corre en el proceso de la app,
     * que sigue vivo con el servicio, así que funciona también con la pantalla apagada.
     */
    private fun startAbLoop() {
        abJob?.cancel()
        abJob = appScope.launch(Dispatchers.Main) {
            while (isActive) {
                val c = controller
                val range = _abRepeat.value
                if (!range.isActive) break
                if (c != null && c.isPlaying && range.shouldLoop(c.currentPosition)) c.seekTo(range.startMs!!)
                delay(if (c?.isPlaying == true) AB_POLL_MS else 250)
            }
        }
    }

    override suspend fun playTracks(trackIds: List<Long>, startIndex: Int, inNewQueue: Boolean): PlayTracksResult {
        if (trackIds.isEmpty()) return PlayTracksResult.EMPTY
        val c = awaitController() ?: return PlayTracksResult.NOT_CONNECTED
        return withContext(Dispatchers.Main.immediate) {
            if (inNewQueue) {
                val args = Bundle().apply {
                    putLongArray(PlaybackCommands.KEY_TRACK_IDS, trackIds.toLongArray())
                    putInt(PlaybackCommands.KEY_START_INDEX, startIndex)
                }
                val result = c.sendCustomCommand(PlaybackCommands.PLAY_IN_NEW_QUEUE, args).await()
                PlaybackService.parseResult(result.extras)
            } else {
                // El servicio completa los elementos en onSetMediaItems y persiste la cola activa
                c.setMediaItems(trackIds.map(::trackRequest), startIndex, 0L)
                c.prepare()
                c.play()
                PlayTracksResult.SUCCESS
            }
        }
    }

    override suspend fun playShuffled(trackIds: List<Long>): PlayTracksResult {
        if (trackIds.isEmpty()) return PlayTracksResult.EMPTY
        val c = awaitController() ?: return PlayTracksResult.NOT_CONNECTED
        withContext(Dispatchers.Main.immediate) { c.shuffleModeEnabled = false }
        return playTracks(trackIds.shuffled(), 0, inNewQueue = false)
    }

    override suspend fun activateQueue(queueId: Long, play: Boolean): Boolean {
        val c = awaitController() ?: return false
        return withContext(Dispatchers.Main.immediate) {
            val args = Bundle().apply {
                putLong(PlaybackCommands.KEY_QUEUE_ID, queueId)
                putBoolean(PlaybackCommands.KEY_PLAY, play)
            }
            c.sendCustomCommand(PlaybackCommands.ACTIVATE_QUEUE, args).await().resultCode == SessionResult.RESULT_SUCCESS
        }
    }

    override fun enqueue(trackIds: List<Long>, next: Boolean) = withController { c ->
        val items = trackIds.map(::trackRequest)
        if (next && c.mediaItemCount > 0) c.addMediaItems(c.currentMediaItemIndex + 1, items) else c.addMediaItems(items)
    }

    override fun moveQueueItem(from: Int, to: Int) = withController { if (from != to) it.moveMediaItem(from, to) }
    override fun removeQueueItem(index: Int) = withController { it.removeMediaItem(index) }

    override fun dislikeCurrent() = withController { it.sendCustomCommand(PlaybackCommands.DISLIKE, Bundle.EMPTY) }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = updateState(player)

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // «Repetir una» vuelve a la misma pista: el tramo A-B se conserva
            if (_abRepeat.value != AbRepeat.None && mediaItem?.mediaId?.let(MediaIds::trackIdOf) != abTrackId) clearAbRepeat()
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun updateState(p: Player) {
        val item = p.currentMediaItem
        val meta = p.mediaMetadata
        _state.value = PlaybackState(
            isConnected = true,
            currentTrackId = item?.mediaId?.let(MediaIds::trackIdOf),
            title = meta.title?.toString(),
            artist = meta.artist?.toString(),
            artworkUri = meta.artworkUri?.toString(),
            currentIndex = p.currentMediaItemIndex,
            queueSize = p.mediaItemCount,
            isPlaying = p.isPlaying,
            showPause = !Util.shouldShowPlayButton(p),
            isBuffering = p.playbackState == Player.STATE_BUFFERING,
            positionMs = p.currentPosition,
            durationMs = p.duration.takeIf { it != C.TIME_UNSET } ?: 0L,
            repeatMode = repeatModeFromPlayer(p.repeatMode),
            shuffleEnabled = p.shuffleModeEnabled,
            previousIndex = p.previousMediaItemIndex.takeIf { it != C.INDEX_UNSET },
            previousTrackId = p.previousMediaItemIndex.trackIdAt(p),
            nextIndex = p.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET },
            nextTrackId = p.nextMediaItemIndex.trackIdAt(p),
            audioFormat = audioFormatOf(p),
            speed = p.playbackParameters.speed,
            pitch = p.playbackParameters.pitch,
        )
    }

    private companion object {
        const val TAG = "PlaybackController"
        /** Precisión del salto de B a A (~1/25 s, inapreciable al oído). */
        const val AB_POLL_MS = 40L
    }

    private fun Int.trackIdAt(p: Player): Long? =
        takeIf { it != C.INDEX_UNSET && it < p.mediaItemCount }?.let { MediaIds.trackIdOf(p.getMediaItemAt(it).mediaId) }

    /** Formato de la pista de audio seleccionada; los campos desconocidos quedan a null. */
    private fun audioFormatOf(p: Player): AudioFormatInfo? {
        if (!p.isCommandAvailable(Player.COMMAND_GET_TRACKS)) return null
        val format = p.currentTracks.groups
            .firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
            ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let(g::getTrackFormat) }
            ?: return null
        val bitDepth = when (format.pcmEncoding) {
            C.ENCODING_PCM_8BIT -> 8
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 16
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 32
            else -> null
        }
        return AudioFormatInfo(
            mimeType = format.sampleMimeType,
            sampleRateHz = format.sampleRate.takeIf { it != Format.NO_VALUE && it > 0 },
            bitDepth = bitDepth,
            bitrate = (format.averageBitrate.takeIf { it > 0 } ?: format.bitrate.takeIf { it > 0 }),
        )
    }
}
