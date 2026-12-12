package com.ferlagod.musika.domain.playback

import com.ferlagod.musika.core.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SleepTimerState {
    data object Off : SleepTimerState
    /** Pausa cuando el reloj llegue a [endsAtEpochMs]. */
    data class Countdown(val endsAtEpochMs: Long) : SleepTimerState
    /** Pausa al terminar la canción actual. */
    data object EndOfTrack : SleepTimerState
}

/**
 * Temporizador de apagado. Vive en el proceso (no en la actividad): sigue contando con la app en
 * segundo plano mientras el servicio de reproducción esté vivo. Solo usa [PlaybackController].
 */
@Singleton
class SleepTimer @Inject constructor(
    private val playback: PlaybackController,
    @ApplicationScope private val appScope: CoroutineScope,
) {
    private val _state = MutableStateFlow<SleepTimerState>(SleepTimerState.Off)
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private var job: Job? = null

    fun start(minutes: Int) {
        val durationMs = minutes * 60_000L
        val endsAt = System.currentTimeMillis() + durationMs
        launch(SleepTimerState.Countdown(endsAt)) {
            delay(durationMs)
            playback.pause()
        }
    }

    fun startEndOfTrack() {
        launch(SleepTimerState.EndOfTrack) {
            // Se pausa justo antes del final; si la pista cambia antes (salto manual, fundido), también.
            val startTrack = playback.state.value.currentTrackId
            coroutineScope {
            val trackChanged = launch {
                playback.state.map { it.currentTrackId }.distinctUntilChanged().drop(1).first { it != startTrack }
            }
            playback.positionUpdates().first { pos ->
                val duration = playback.state.value.durationMs
                trackChanged.isCompleted || (duration > 0 && duration - pos <= 700)
            }
            trackChanged.cancel()
            }
            playback.pause()
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.value = SleepTimerState.Off
    }

    private fun launch(state: SleepTimerState, block: suspend () -> Unit) {
        job?.cancel()
        _state.value = state
        job = appScope.launch(Dispatchers.Main) {
            block()
            _state.value = SleepTimerState.Off
        }
    }
}
