package com.ferlagod.musika.ui.queues

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.PlaybackQueue
import com.ferlagod.musika.domain.model.ResolvedQueue
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.repository.QueueRepository
import com.ferlagod.musika.domain.usecase.ObserveResolvedQueuesUseCase
import com.ferlagod.musika.domain.usecase.QueueGaps
import com.ferlagod.musika.ui.common.TrackActions
import com.ferlagod.musika.ui.common.TrackListViewModel
import com.ferlagod.musika.ui.common.UiMessages
import com.ferlagod.musika.ui.navigation.QueueDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private val sharing = SharingStarted.WhileSubscribed(5_000)

data class QueueCardState(
    val resolved: ResolvedQueue,
    val isActive: Boolean,
    /** Pista actual y posición: en la cola activa, las del reproductor en vivo. */
    val currentTrack: LocalTrack?,
    val currentIndex: Int,
    val positionMs: Long,
)

@HiltViewModel
class QueuesViewModel @Inject constructor(
    observeResolvedQueues: ObserveResolvedQueuesUseCase,
    private val queues: QueueRepository,
    private val playback: PlaybackController,
    private val messages: UiMessages,
) : ViewModel() {

    /** `null` mientras se carga. */
    val cards: StateFlow<List<QueueCardState>?> = combine(
        observeResolvedQueues(), queues.observeActiveQueueId(), playback.state,
    ) { list, activeId, player ->
        list.map { rq ->
            val active = rq.queue.id == activeId
            val index = if (active && player.queueSize > 0) player.currentIndex else currentResolvedIndex(rq)
            QueueCardState(
                resolved = rq,
                isActive = active,
                currentTrack = rq.tracks.getOrNull(index),
                currentIndex = index,
                positionMs = if (active) player.positionMs else rq.queue.positionMs,
            )
        }
    }.stateIn(viewModelScope, sharing, null)

    fun activate(queueId: Long) = viewModelScope.launch { playback.activateQueue(queueId, play = true) }

    fun rename(queueId: Long, name: String) = viewModelScope.launch {
        if (name.isNotBlank()) queues.renameQueue(queueId, name)
    }

    fun delete(queueId: Long) = viewModelScope.launch {
        queues.deleteQueue(queueId)
        messages.post(R.string.msg_queue_deleted)
    }
}

/** Índice de la pista actual dentro de la lista ya resuelta (sin las pistas desaparecidas). */
internal fun currentResolvedIndex(rq: ResolvedQueue): Int {
    val q = rq.queue
    val existing = rq.tracks.mapTo(HashSet()) { it.id }
    return q.trackIds.take(q.currentIndex).count { it in existing }.coerceAtMost((rq.tracks.size - 1).coerceAtLeast(0))
}

data class QueueDetailState(
    val queue: PlaybackQueue,
    val tracks: List<LocalTrack>,
    val isActive: Boolean,
    val currentIndex: Int,
    val totalDurationMs: Long,
)

/**
 * Lista editable de una cola (reproducir, mover, quitar). La comparten la pantalla de detalle de
 * una cola concreta y la hoja de «Cola» del reproductor, que sigue siempre a la cola activa.
 */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class QueueTracksViewModel(
    queueIdFlow: Flow<Long?>,
    observeResolvedQueues: ObserveResolvedQueuesUseCase,
    private val queues: QueueRepository,
    private val playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {

    val state: StateFlow<QueueDetailState?> = queueIdFlow.flatMapLatest { queueId ->
        if (queueId == null) return@flatMapLatest flowOf(null)
        combine(
            observeResolvedQueues().map { list -> list.firstOrNull { it.queue.id == queueId } },
            queues.observeActiveQueueId(),
            playback.state,
        ) { rq, activeId, player ->
            rq ?: return@combine null
            val active = activeId == queueId
            QueueDetailState(
                queue = rq.queue,
                tracks = rq.tracks,
                isActive = active,
                currentIndex = if (active && player.queueSize > 0) player.currentIndex else currentResolvedIndex(rq),
                totalDurationMs = rq.tracks.sumOf { it.durationMs },
            )
        }
    }.distinctUntilChanged().stateIn(viewModelScope, sharing, null)

    fun playAt(index: Int) = viewModelScope.launch {
        val s = state.value ?: return@launch
        if (s.isActive) {
            playback.skipToIndex(index)
            playback.play()
        } else {
            saveTracks(s, s.tracks.map { it.id }, index, 0)
            playback.activateQueue(s.queue.id, play = true)
        }
    }

    fun move(from: Int, to: Int) = viewModelScope.launch {
        val s = state.value ?: return@launch
        if (from == to) return@launch
        if (s.isActive) {
            playback.moveQueueItem(from, to)
        } else {
            val ids = s.tracks.map { it.id }.toMutableList().apply { add(to, removeAt(from)) }
            val newIndex = when {
                s.currentIndex == from -> to
                from < s.currentIndex && to >= s.currentIndex -> s.currentIndex - 1
                from > s.currentIndex && to <= s.currentIndex -> s.currentIndex + 1
                else -> s.currentIndex
            }
            saveTracks(s, ids, newIndex, s.queue.positionMs)
        }
    }

    fun remove(index: Int) = viewModelScope.launch {
        val s = state.value ?: return@launch
        if (s.isActive) {
            playback.removeQueueItem(index)
        } else {
            val ids = s.tracks.map { it.id }.toMutableList().apply { removeAt(index) }
            val newIndex = if (index < s.currentIndex) s.currentIndex - 1 else s.currentIndex
            val keepPosition = index != s.currentIndex
            saveTracks(s, ids, newIndex, if (keepPosition) s.queue.positionMs else 0)
        }
    }

    /** Guarda la lista editada sin perder las pistas que ahora no se encuentran (SD sin montar...). */
    private suspend fun saveTracks(s: QueueDetailState, ids: List<Long>, index: Int, positionMs: Long) {
        val gaps = QueueGaps.of(s.queue.trackIds, s.tracks.mapTo(HashSet()) { it.id }) ?: QueueGaps(ids, emptySet())
        val full = gaps.merge(ids)
        queues.replaceTracks(s.queue.id, full.ids, full.indexOf(index), positionMs)
    }

    fun activate() = viewModelScope.launch {
        state.value?.let { playback.activateQueue(it.queue.id, play = true) }
    }
}

@HiltViewModel
class QueueDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    observeResolvedQueues: ObserveResolvedQueuesUseCase,
    queues: QueueRepository,
    playback: PlaybackController,
    actions: TrackActions,
) : QueueTracksViewModel(
    flowOf(savedStateHandle.toRoute<QueueDetailRoute>().queueId), observeResolvedQueues, queues, playback, actions,
)

/** La cola que está sonando, para la hoja «Cola» del reproductor. */
@HiltViewModel
class ActiveQueueViewModel @Inject constructor(
    observeResolvedQueues: ObserveResolvedQueuesUseCase,
    queues: QueueRepository,
    playback: PlaybackController,
    actions: TrackActions,
) : QueueTracksViewModel(queues.observeActiveQueueId(), observeResolvedQueues, queues, playback, actions)
