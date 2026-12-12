package com.ferlagod.musika.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
    private val settings: SettingsRepository,
    private val favorites: FavoritesRepository,
    private val messages: com.ferlagod.musika.ui.common.UiMessages,
    private val sleepTimer: SleepTimer,
) : ViewModel() {

    val state: StateFlow<PlaybackState> = playback.state

    val currentTrack: StateFlow<LocalTrack?> = combine(
        playback.state.map { it.currentTrackId }.distinctUntilChanged(),
        library.observeTracks(),
    ) { id, tracks -> id?.let { tracks.firstOrNull { t -> t.id == id } } }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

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
