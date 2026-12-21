package com.ferlagod.musika.data.repository

import com.ferlagod.musika.data.local.db.dao.PlayEventDao
import com.ferlagod.musika.data.local.db.dao.SkipEventDao
import com.ferlagod.musika.data.local.db.entity.SkipEventEntity
import com.ferlagod.musika.domain.stats.SkipEvent
import com.ferlagod.musika.data.local.db.entity.PlayEventEntity
import com.ferlagod.musika.domain.repository.PlayHistoryRepository
import com.ferlagod.musika.domain.stats.PlayEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlayHistoryRepositoryImpl @Inject constructor(
    private val dao: PlayEventDao,
    private val skips: SkipEventDao,
) : PlayHistoryRepository {

    override suspend fun recordSkip(trackId: Long, listenedMs: Long) {
        val now = System.currentTimeMillis()
        skips.insert(SkipEventEntity(trackId = trackId, skippedAtEpochMs = now, listenedMs = listenedMs))
        skips.deleteOlderThan(now - SKIP_RETENTION_MS)
    }

    override suspend fun skipsSince(sinceEpochMs: Long): List<SkipEvent> =
        skips.since(sinceEpochMs).map { SkipEvent(it.trackId, it.skippedAt) }

    override suspend fun trackStats(): Map<Long, com.ferlagod.musika.domain.stats.TrackPlayStats> =
        dao.trackStats().associate { it.trackId to com.ferlagod.musika.domain.stats.TrackPlayStats(it.plays, it.lastPlayed) }

    override suspend fun eventsSince(sinceEpochMs: Long): List<PlayEvent> =
        dao.eventsSince(sinceEpochMs).map { PlayEvent(it.trackId, it.playedAt, it.listenedMs) }

    override suspend fun recordPlay(trackId: Long, listenedMs: Long) {
        dao.insert(PlayEventEntity(trackId = trackId, playedAtEpochMs = System.currentTimeMillis(), listenedMs = listenedMs))
    }

    override suspend fun playCountsSince(sinceEpochMs: Long): Map<Long, Int> =
        dao.playCountsSince(sinceEpochMs).associate { it.trackId to it.plays }

    override fun observeRecentTrackIds(limit: Int): Flow<List<Long>> = dao.observeRecentTrackIds(limit)

    override fun observeEventsSince(sinceEpochMs: Long): Flow<List<PlayEvent>> =
        dao.observeSince(sinceEpochMs).map { rows -> rows.map { PlayEvent(it.trackId, it.playedAt, it.listenedMs) } }

    override suspend fun allEvents(): List<PlayEvent> =
        dao.all().map { PlayEvent(it.trackId, it.playedAt, it.listenedMs) }

    override suspend fun insertMissing(events: List<PlayEvent>): Int {
        if (events.isEmpty()) return 0
        val existing = dao.all().mapTo(HashSet()) { it.trackId to it.playedAt }
        val fresh = events.filter { existing.add(it.trackId to it.playedAtEpochMs) }
        // Por bloques: una restauración puede traer decenas de miles de escuchas
        fresh.chunked(500).forEach { chunk ->
            dao.insertAll(chunk.map { PlayEventEntity(trackId = it.trackId, playedAtEpochMs = it.playedAtEpochMs, listenedMs = it.listenedMs) })
        }
        return fresh.size
    }

    private companion object {
        const val SKIP_RETENTION_MS = 180L * 24 * 60 * 60 * 1000
    }
}
