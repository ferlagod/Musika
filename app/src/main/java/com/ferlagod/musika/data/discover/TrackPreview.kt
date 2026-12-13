package com.ferlagod.musika.data.discover

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.ferlagod.musika.R
import com.ferlagod.musika.data.remote.youtube.NewPipeDownloader
import com.ferlagod.musika.data.remote.youtube.YouTubeMusicSource
import com.ferlagod.musika.domain.model.RemoteTrack
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.ui.common.UiMessages
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Canción que se está escuchando antes de descargarla. */
data class PreviewState(
    /** Clave de la canción ([MusicMatching.trackKey]); null si no suena ninguna. */
    val key: String? = null,
    /** Buscando el audio o llenando el búfer. */
    val loading: Boolean = false,
    /** 0..1. */
    val progress: Float = 0f,
)

/**
 * Escucha de canciones de YouTube Music sin descargarlas, desde «Descubrir». Usa un reproductor
 * propio, aparte del principal: mientras suena, la música de la biblioteca se pone en pausa y se
 * reanuda al parar la escucha o cuando la canción termina. Si el usuario vuelve a darle al play
 * del reproductor principal, la escucha se para sola.
 */
@Singleton
@OptIn(UnstableApi::class)
class TrackPreview @Inject constructor(
    @ApplicationContext private val context: Context,
    private val youtube: YouTubeMusicSource,
    private val playback: PlaybackController,
    private val messages: UiMessages,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PreviewState())
    val state: StateFlow<PreviewState> = _state.asStateFlow()

    private var player: ExoPlayer? = null
    private var job: Job? = null
    private var ticker: Job? = null
    /** La música principal sonaba al empezar: se reanuda al terminar. */
    private var resumeMain = false
    /** URL del audio por canción: resolverla tarda un par de segundos. Caduca con las horas. */
    private val resolved = HashMap<String, Pair<String, Long>>()

    init {
        // El usuario ha vuelto a la música de su biblioteca: la escucha sobra
        scope.launch {
            playback.state.map { it.isPlaying }.distinctUntilChanged().collect { playing ->
                if (playing && _state.value.key != null) stop(resume = false)
            }
        }
    }

    fun toggle(track: RemoteTrack) {
        val key = MusicMatching.trackKey(track.title, track.artist)
        if (_state.value.key == key) stop() else start(track, key)
    }

    /** Para la escucha. [resume]: reanudar la música principal si sonaba antes. */
    fun stop(resume: Boolean = true) {
        job?.cancel()
        ticker?.cancel()
        player?.release()
        player = null
        val hadPreview = _state.value.key != null
        _state.value = PreviewState()
        if (hadPreview && resume && resumeMain) playback.play()
        resumeMain = false
    }

    private fun start(track: RemoteTrack, key: String) {
        val wasPlayingMain = playback.state.value.isPlaying || resumeMain
        stop(resume = false)
        resumeMain = wasPlayingMain
        if (playback.state.value.isPlaying) playback.pause()
        _state.value = PreviewState(key = key, loading = true)
        job = scope.launch {
            try {
                val url = streamUrl(track, key)
                if (!isActive) return@launch
                play(url, key)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Sin audio para ${track.artist} - ${track.title}", e)
                fail()
            }
        }
    }

    private suspend fun streamUrl(track: RemoteTrack, key: String): String {
        resolved[key]?.let { (url, at) -> if (System.currentTimeMillis() - at < URL_TTL_MS) return url }
        val page = track.sourceUrl ?: run {
            val candidates = youtube.searchSongs("${track.artist} ${track.title}", limit = 10)
            MusicMatching.bestSource(candidates, track.title, track.artist, track.durationMs)?.sourceUrl
        } ?: throw IllegalStateException("Sin fuente")
        val url = youtube.resolveAudio(page).streamUrl
        resolved[key] = url to System.currentTimeMillis()
        return url
    }

    private fun play(url: String, key: String) {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(NewPipeDownloader.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
        val exo = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_READY -> _state.value = _state.value.copy(loading = false)
                    Player.STATE_BUFFERING -> _state.value = _state.value.copy(loading = true)
                    Player.STATE_ENDED -> stop()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w(TAG, "Error al reproducir la escucha", error)
                // La URL guardada pudo caducar: la próxima vez se vuelve a pedir
                resolved.remove(key)
                fail()
            }
        })
        exo.setMediaItem(MediaItem.fromUri(url))
        exo.prepare()
        exo.play()
        player = exo
        ticker = scope.launch {
            while (isActive) {
                val p = player ?: break
                val duration = p.duration.takeIf { it != C.TIME_UNSET && it > 0 }
                if (duration != null) _state.value = _state.value.copy(progress = (p.currentPosition.toFloat() / duration).coerceIn(0f, 1f))
                delay(250)
            }
        }
    }

    private fun fail() {
        stop()
        messages.post(R.string.preview_error)
    }

    private companion object {
        const val TAG = "TrackPreview"
        const val URL_TTL_MS = 2 * 60 * 60 * 1000L
    }
}
