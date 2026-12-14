package com.ferlagod.musika.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ferlagod.musika.data.lyrics.LyricsOffsets
import com.ferlagod.musika.domain.model.DislikeAction
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.Lyrics
import com.ferlagod.musika.domain.model.PlaybackQueue
import com.ferlagod.musika.domain.model.RepeatMode
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.playback.PlaybackState
import com.ferlagod.musika.domain.repository.FavoritesRepository
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.LyricsRepository
import com.ferlagod.musika.domain.repository.QueueRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import com.ferlagod.musika.domain.playback.SleepTimer
import com.ferlagod.musika.domain.playback.SleepTimerState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class NeighborIds(
    val previousIndex: Int?, val previousId: Long?,
    val currentIndex: Int, val currentId: Long?,
    val nextIndex: Int?, val nextId: Long?,
)

/** Página del carrusel de carátulas: posición en la cola y carátula de esa pista. */
data class ArtworkPage(val queueIndex: Int, val uri: String?)

data class ArtworkPages(val previous: ArtworkPage?, val current: ArtworkPage?, val next: ArtworkPage?) {
    val pages: List<ArtworkPage> get() = listOfNotNull(previous, current, next)
    val currentPage: Int get() = if (previous != null) 1 else 0
}

sealed interface LyricsState {
    data object Loading : LyricsState
    data class Loaded(val lyrics: Lyrics) : LyricsState
    data class NotFound(val hasFolderAccess: Boolean) : LyricsState
}

/** ViewModel del reproductor, con ámbito de actividad: lo comparten el mini-reproductor y la pantalla completa. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playback: PlaybackController,
    library: LibraryRepository,
    queues: QueueRepository,
    private val lyricsRepository: LyricsRepository,
    private val lyricsOffsets: LyricsOffsets,
    private val settings: SettingsRepository,
    private val favorites: FavoritesRepository,
    private val messages: com.ferlagod.musika.ui.common.UiMessages,
    private val sleepTimer: SleepTimer,
) : ViewModel() {

    val state: StateFlow<PlaybackState> = playback.state

    val currentTrack: StateFlow<LocalTrack?> = combine(
        playback.state.map { it.currentTrackId }.distinctUntilChanged(),
        library.observeAllTracks(),
    ) { id, tracks -> id?.let { tracks.firstOrNull { t -> t.id == id } } }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Carátulas del carrusel: anterior, actual y siguiente según el orden real de reproducción
     * (aleatorio y repetir incluidos). Solo tres páginas aunque la cola tenga miles de pistas.
     */
    val artworkPages: StateFlow<ArtworkPages> = combine(
        playback.state.map { NeighborIds(it.previousIndex, it.previousTrackId, it.currentIndex, it.currentTrackId, it.nextIndex, it.nextTrackId) }
            .distinctUntilChanged(),
        library.observeAllTracks(),
    ) { n, tracks ->
        fun uriOf(id: Long?) = id?.let { tracks.firstOrNull { t -> t.id == it }?.contentUri }
        ArtworkPages(
            previous = n.previousIndex?.takeIf { it != n.currentIndex }?.let { ArtworkPage(it, uriOf(n.previousId)) },
            current = ArtworkPage(n.currentIndex, uriOf(n.currentId)),
            next = n.nextIndex?.takeIf { it != n.currentIndex }?.let { ArtworkPage(it, uriOf(n.nextId)) },
        )
    }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ArtworkPages(null, null, null))

    /** Píldora de formato: `FLAC · 24 bit · 96 kHz`, `MP3 · 320 kbps`... */
    val qualityLabel: StateFlow<String?> = combine(
        playback.state.map { it.audioFormat }.distinctUntilChanged(),
        currentTrack,
    ) { format, track ->
        track?.let { AudioQuality.label(it.mimeType, format, it.sizeBytes, it.durationMs) }
    }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun skipToIndex(index: Int) = playback.skipToIndex(index)

    val isCurrentLiked: StateFlow<Boolean> = combine(
        playback.state.map { it.currentTrackId }.distinctUntilChanged(),
        favorites.observeLikedIds(),
    ) { id, liked -> id != null && id in liked }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun toggleLike() {
        val id = currentTrack.value?.id ?: return
        viewModelScope.launch {
            val liked = favorites.toggle(id)
            messages.post(if (liked) com.ferlagod.musika.R.string.msg_liked else com.ferlagod.musika.R.string.msg_unliked)
        }
    }

    val dislikeAction: StateFlow<DislikeAction> = settings.settings
        .map { it.dislikeAction }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DislikeAction.DELETE)

    fun dislike() {
        if (currentTrack.value == null) return
        playback.dislikeCurrent()
        messages.post(
            if (dislikeAction.value == DislikeAction.DELETE) com.ferlagod.musika.R.string.msg_disliked
            else com.ferlagod.musika.R.string.msg_disliked_skipped,
        )
    }

    val activeQueue: StateFlow<PlaybackQueue?> = combine(queues.observeQueues(), queues.observeActiveQueueId()) { list, id ->
        list.firstOrNull { it.id == id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val lyrics: StateFlow<LyricsState> = combine(
        currentTrack,
        settings.settings.map { it.lyricsTreeUri }.distinctUntilChanged(),
        lyricsRepository.changes,
    ) { track, tree, _ -> track to tree }
        .flatMapLatest { (track, tree) ->
            flow {
                emit(LyricsState.Loading)
                val found = track?.let { lyricsRepository.lyricsFor(it) }
                emit(found?.let { LyricsState.Loaded(it) } ?: LyricsState.NotFound(hasFolderAccess = tree != null))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LyricsState.Loading)

    /** Desfase manual de la letra sincronizada para la pista actual (en ms). */
    val lyricsOffsetMs: StateFlow<Long> = currentTrack
        .flatMapLatest { track ->
            if (track == null) flow { emit(0L) }
            else lyricsOffsets.observe(track.relativePath + track.displayName)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    fun adjustLyricsOffset(deltaMs: Long) {
        val track = currentTrack.value ?: return
        viewModelScope.launch { lyricsOffsets.adjust(track.relativePath + track.displayName, deltaMs) }
    }

    fun resetLyricsOffset() {
        val track = currentTrack.value ?: return
        viewModelScope.launch { lyricsOffsets.reset(track.relativePath + track.displayName) }
    }

    fun positionUpdates(): Flow<Long> = playback.positionUpdates()

    fun togglePlayPause() = playback.togglePlayPause()
    fun next() = playback.skipToNext()
    fun previous() = playback.skipToPrevious()
    fun seekTo(ms: Long) = playback.seekTo(ms)
    fun toggleShuffle() = playback.setShuffleEnabled(!state.value.shuffleEnabled)
    fun cycleRepeat() = playback.setRepeatMode(
        when (state.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        },
    )

    fun setLyricsFolder(uri: String) = viewModelScope.launch { settings.setLyricsTreeUri(uri) }

    // ---------------------------------------------------------------- Velocidad, tono y A-B

    fun setSpeedAndPitch(speed: Float, pitch: Float) = playback.setSpeedAndPitch(speed, pitch)

    val abRepeat: StateFlow<com.ferlagod.musika.domain.playback.AbRepeat> = playback.abRepeat

    fun markAbPoint() {
        val before = abRepeat.value
        playback.markAbPoint()
        messages.post(
            when {
                before.startMs == null || before.isActive -> com.ferlagod.musika.R.string.msg_ab_point_a
                else -> com.ferlagod.musika.R.string.msg_ab_active
            },
        )
    }

    fun clearAbRepeat() {
        playback.clearAbRepeat()
        messages.post(com.ferlagod.musika.R.string.msg_ab_off)
    }

    // ---------------------------------------------------------------- Letras en línea

    private val _lyricsSearching = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** Descargando la letra de LRCLIB. */
    val lyricsSearching: StateFlow<Boolean> = _lyricsSearching

    fun downloadLyrics() {
        val track = currentTrack.value ?: return
        if (_lyricsSearching.value) return
        _lyricsSearching.value = true
        viewModelScope.launch {
            val result = lyricsRepository.downloadBest(track)
            _lyricsSearching.value = false
            result.onSuccess {
                messages.post(
                    when (it) {
                        com.ferlagod.musika.domain.repository.OnlineLyricsResult.SAVED_FILE -> com.ferlagod.musika.R.string.msg_lyrics_downloaded
                        com.ferlagod.musika.domain.repository.OnlineLyricsResult.SAVED_CACHE -> com.ferlagod.musika.R.string.msg_lyrics_downloaded_cache
                        com.ferlagod.musika.domain.repository.OnlineLyricsResult.NOT_FOUND -> com.ferlagod.musika.R.string.msg_lyrics_online_not_found
                    },
                )
            }.onFailure { messages.post(com.ferlagod.musika.R.string.msg_lyrics_online_error) }
        }
    }

    val sleepTimerState: StateFlow<SleepTimerState> = sleepTimer.state
    fun startSleepTimer(minutes: Int) {
        sleepTimer.start(minutes)
        messages.post(com.ferlagod.musika.R.string.msg_sleep_timer_set, minutes)
    }
    fun sleepAtEndOfTrack() {
        sleepTimer.startEndOfTrack()
        messages.post(com.ferlagod.musika.R.string.msg_sleep_timer_end_of_track)
    }
    fun cancelSleepTimer() {
        sleepTimer.cancel()
        messages.post(com.ferlagod.musika.R.string.msg_sleep_timer_off)
    }
}
