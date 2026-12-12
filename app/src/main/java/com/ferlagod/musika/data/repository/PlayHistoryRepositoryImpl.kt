package com.ferlagod.musika.data.repository

import com.ferlagod.musika.data.local.db.dao.PlayEventDao
import com.ferlagod.musika.data.local.db.entity.PlayEventEntity
import com.ferlagod.musika.domain.repository.PlayHistoryRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlayHistoryRepositoryImpl @Inject constructor(
    private val dao: PlayEventDao,
) : PlayHistoryRepository {

    override suspend fun recordPlay(trackId: Long, listenedMs: Long) {
        dao.insert(PlayEventEntity(trackId = trackId, playedAtEpochMs = System.currentTimeMillis(), listenedMs = listenedMs))
    }

    override suspend fun playCountsSince(sinceEpochMs: Long): Map<Long, Int> =
        dao.playCountsSince(sinceEpochMs).associate { it.trackId to it.plays }

    override fun observeRecentTrackIds(limit: Int): Flow<List<Long>> = dao.observeRecentTrackIds(limit)
}
