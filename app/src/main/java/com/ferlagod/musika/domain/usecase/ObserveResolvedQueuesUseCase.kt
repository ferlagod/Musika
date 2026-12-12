package com.ferlagod.musika.domain.usecase

import com.ferlagod.musika.domain.model.ResolvedQueue
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.QueueRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/** Colas con sus pistas ya resueltas contra la biblioteca local, para el gestor de colas. */
class ObserveResolvedQueuesUseCase @Inject constructor(
    private val queues: QueueRepository,
    private val library: LibraryRepository,
) {
    operator fun invoke(): Flow<List<ResolvedQueue>> =
        combine(queues.observeQueues(), library.observeAllTracks()) { qs, tracks ->
            val byId = tracks.associateBy { it.id }
            qs.map { q ->
                val resolved = q.trackIds.mapNotNull { byId[it] }
                ResolvedQueue(queue = q, tracks = resolved, missingCount = q.trackIds.size - resolved.size)
            }
        }
}
