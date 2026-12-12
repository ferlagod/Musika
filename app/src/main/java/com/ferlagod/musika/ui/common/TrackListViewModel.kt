package com.ferlagod.musika.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.playback.PlayTracksResult
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.repository.FavoritesRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Acciones comunes sobre listas de pistas (reproducir, siguiente, a la cola, cola nueva, Me gusta). */
class TrackActions @Inject constructor(
    private val playback: PlaybackController,
    private val messages: UiMessages,
    private val favorites: FavoritesRepository,
) {
    val likedIds = favorites.observeLikedIds()

    suspend fun toggleLike(track: LocalTrack) {
        val liked = favorites.toggle(track.id)
        messages.post(if (liked) R.string.msg_liked else R.string.msg_unliked)
    }

    suspend fun play(tracks: List<LocalTrack>, index: Int) =
        report(playback.playTracks(tracks.map { it.id }, index, inNewQueue = false), newQueue = false)

    suspend fun playShuffled(tracks: List<LocalTrack>) =
        report(playback.playTracks(tracks.map { it.id }.shuffled(), 0, inNewQueue = false), newQueue = false)

    suspend fun playInNewQueue(tracks: List<LocalTrack>, index: Int) =
        report(playback.playTracks(tracks.map { it.id }, index, inNewQueue = true), newQueue = true)

    fun playNext(tracks: List<LocalTrack>) {
        playback.enqueue(tracks.map { it.id }, next = true)
        messages.post(R.string.msg_play_next, tracks.size)
    }

    fun addToQueue(tracks: List<LocalTrack>) {
        playback.enqueue(tracks.map { it.id }, next = false)
        messages.post(R.string.msg_added_to_queue, tracks.size)
    }

    private fun report(result: PlayTracksResult, newQueue: Boolean) {
        when (result) {
            PlayTracksResult.SUCCESS -> if (newQueue) messages.post(R.string.msg_new_queue)
            PlayTracksResult.QUEUE_LIMIT_REACHED -> messages.post(R.string.msg_queue_limit)
            PlayTracksResult.NOT_CONNECTED -> messages.post(R.string.msg_player_unavailable)
            PlayTracksResult.EMPTY -> Unit
        }
    }
}

/** Base de los ViewModels que muestran pistas: expone las acciones del menú de cada pista. */
abstract class TrackListViewModel(private val actions: TrackActions) : ViewModel() {
    fun play(tracks: List<LocalTrack>, index: Int = 0) = viewModelScope.launch { actions.play(tracks, index) }
    fun shuffle(tracks: List<LocalTrack>) = viewModelScope.launch { actions.playShuffled(tracks) }
    fun playInNewQueue(tracks: List<LocalTrack>, index: Int = 0) =
        viewModelScope.launch { actions.playInNewQueue(tracks, index) }
    fun playNext(tracks: List<LocalTrack>) = actions.playNext(tracks)
    fun addToQueue(tracks: List<LocalTrack>) = actions.addToQueue(tracks)

    val likedIds: StateFlow<Set<Long>> =
        actions.likedIds.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    fun toggleLike(track: LocalTrack) = viewModelScope.launch { actions.toggleLike(track) }
}
