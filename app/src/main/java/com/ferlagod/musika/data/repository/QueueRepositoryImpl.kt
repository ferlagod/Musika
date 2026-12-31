package com.ferlagod.musika.data.repository

import android.content.Context
import com.ferlagod.musika.R
import dagger.hilt.android.qualifiers.ApplicationContext
import com.ferlagod.musika.data.local.db.entity.QueueCheckpointEntity
import androidx.room.withTransaction
import com.ferlagod.musika.data.local.db.MusikaDatabase
import com.ferlagod.musika.data.local.db.dao.QueueDao
import com.ferlagod.musika.data.local.db.entity.QueueEntity
import com.ferlagod.musika.data.local.db.entity.QueueWithItems
import com.ferlagod.musika.domain.model.PlaybackQueue
import com.ferlagod.musika.domain.model.RepeatMode
import com.ferlagod.musika.domain.repository.QueueRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class QueueRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: MusikaDatabase,
    private val dao: QueueDao,
) : QueueRepository {

    override fun observeQueues(): Flow<List<PlaybackQueue>> =
        dao.observeQueuesWithItems().map { list -> list.map { it.toDomain() } }

    override fun observeActiveQueueId(): Flow<Long?> = dao.observeActiveQueueId().distinctUntilChanged()

    override suspend fun getQueue(id: Long): PlaybackQueue? = db.withTransaction {
        val checkpoint = dao.checkpoints().firstOrNull { it.queueId == id }
        dao.getQueueWithItems(id)?.toDomain()?.let { q ->
            if (checkpoint == null) q else q.copy(currentIndex = checkpoint.currentIndex, positionMs = checkpoint.positionMs)
        }
    }

    override suspend fun getActiveQueue(): PlaybackQueue? =
        dao.getActiveQueueId()?.let { getQueue(it) }

    override suspend fun createQueue(name: String?, trackIds: List<Long>, startIndex: Int): Long? =
        db.withTransaction {
            val used = dao.usedSlots().toSet()
            val slot = (0 until PlaybackQueue.MAX_QUEUES).firstOrNull { it !in used }
                ?: return@withTransaction null
            val id = dao.insertQueue(
                QueueEntity(
                    name = name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.queue_default_name, slot + 1),
                    slot = slot,
                    currentIndex = startIndex.clampTo(trackIds),
                    positionMs = 0,
                    repeatMode = RepeatMode.OFF,
                    shuffleEnabled = false,
                    isActive = dao.getActiveQueueId() == null,
                    updatedAtEpochMs = now(),
                ),
            )
            dao.replaceItems(id, trackIds)
            id
        }

    override suspend fun replaceTracks(queueId: Long, trackIds: List<Long>, currentIndex: Int, positionMs: Long) {
        db.withTransaction {
            if (!dao.exists(queueId)) return@withTransaction
            dao.replaceItems(queueId, trackIds)
            dao.updatePlaybackState(queueId, currentIndex.clampTo(trackIds), positionMs.coerceAtLeast(0), now())
        }
    }

    override suspend fun savePlaybackState(queueId: Long, currentIndex: Int, positionMs: Long) {
        dao.updatePlaybackState(queueId, currentIndex.coerceAtLeast(0), positionMs.coerceAtLeast(0), now())
    }

    override suspend fun saveProgress(queueId: Long, currentIndex: Int, positionMs: Long) {
        db.withTransaction {
            if (dao.exists(queueId)) {
                dao.saveCheckpoint(QueueCheckpointEntity(queueId, currentIndex.coerceAtLeast(0), positionMs.coerceAtLeast(0)))
            }
        }
    }

    override suspend fun setModes(queueId: Long, repeatMode: RepeatMode, shuffleEnabled: Boolean) {
        dao.updateModes(queueId, repeatMode, shuffleEnabled, now())
    }

    override suspend fun saveShuffleOrder(queueId: Long, order: List<Int>?) {
        dao.updateShuffleOrder(queueId, order?.joinToString(","))
    }

    override suspend fun setActiveQueue(queueId: Long) {
        db.withTransaction { if (dao.exists(queueId)) dao.setActive(queueId) }
    }

    override suspend fun renameQueue(queueId: Long, name: String) {
        dao.rename(queueId, name.trim())
    }

    override suspend fun deleteQueue(queueId: Long) {
        db.withTransaction {
            val wasActive = dao.getActiveQueueId() == queueId
            dao.deleteQueue(queueId)
            if (wasActive) dao.getFirstQueueId()?.let { dao.setActive(it) }
        }
    }

    private fun Int.clampTo(list: List<*>): Int = if (list.isEmpty()) 0 else coerceIn(0, list.lastIndex)
    private fun now() = System.currentTimeMillis()
}

internal fun QueueWithItems.toDomain(): PlaybackQueue = PlaybackQueue(
    id = queue.id,
    name = queue.name,
    slot = queue.slot,
    trackIds = items.sortedBy { it.sortOrder }.map { it.trackId },
    currentIndex = queue.currentIndex,
    positionMs = queue.positionMs,
    repeatMode = queue.repeatMode,
    shuffleEnabled = queue.shuffleEnabled,
    updatedAtEpochMs = queue.updatedAtEpochMs,
    shuffleOrder = queue.shuffleOrder?.split(',')?.mapNotNull { it.toIntOrNull() },
)
