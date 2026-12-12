package com.ferlagod.musika.data.repository

import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.ferlagod.musika.data.download.DownloadWorker
import com.ferlagod.musika.data.local.db.dao.DownloadTaskDao
import com.ferlagod.musika.data.local.db.entity.DownloadTaskEntity
import com.ferlagod.musika.domain.model.DiscoverySource
import com.ferlagod.musika.domain.model.DownloadStatus
import com.ferlagod.musika.domain.model.DownloadTask
import com.ferlagod.musika.domain.model.RemoteTrack
import com.ferlagod.musika.domain.model.TrackMetadata
import com.ferlagod.musika.domain.repository.DownloadRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadRepositoryImpl @Inject constructor(
    private val dao: DownloadTaskDao,
    private val workManager: WorkManager,
) : DownloadRepository {

    override fun observeDownloads(): Flow<List<DownloadTask>> = dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun enqueue(tracks: List<RemoteTrack>, origin: DiscoverySource, originUrl: String?): List<String> {
        if (tracks.isEmpty()) return emptyList()
        val now = System.currentTimeMillis()
        val batch = if (tracks.size > 1) UUID.randomUUID().toString() else null
        val rows = tracks.mapIndexed { i, t ->
            DownloadTaskEntity(
                id = UUID.randomUUID().toString(),
                batchId = batch,
                title = t.title.trim(),
                artist = t.artist.trim(),
                album = t.album, albumArtist = null, year = null, trackNumber = null, discNumber = null, genre = null,
                durationMs = t.durationMs, isrc = null, artworkUrl = t.artworkUrl,
                origin = origin, originUrl = originUrl,
                status = DownloadStatus.QUEUED, bytesDownloaded = 0, totalBytes = null,
                resolvedSourceUrl = t.sourceUrl, outputUri = null, errorMessage = null, workRequestId = null,
                // El orden de la lista se conserva en la pantalla (más reciente arriba).
                createdAtEpochMs = now - i, updatedAtEpochMs = now,
            )
        }
        dao.insertAll(rows)
        rows.forEach { schedule(it.id) }
        return rows.map { it.id }
    }

    private suspend fun schedule(taskId: String) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_TASK_ID to taskId))
            .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(DownloadWorker.TAG)
            .build()
        workManager.enqueueUniqueWork(DownloadWorker.uniqueName(taskId), ExistingWorkPolicy.REPLACE, request)
        dao.setWorkRequestId(taskId, request.id.toString())
    }

    override suspend fun cancel(taskId: String) {
        dao.updateStatus(taskId, DownloadStatus.CANCELLED, null, System.currentTimeMillis())
        workManager.cancelUniqueWork(DownloadWorker.uniqueName(taskId))
    }

    override suspend fun retry(taskId: String) {
        dao.resetForRetry(taskId, System.currentTimeMillis())
        schedule(taskId)
    }

    override suspend fun remove(taskId: String) {
        workManager.cancelUniqueWork(DownloadWorker.uniqueName(taskId))
        dao.delete(taskId)
    }

    override suspend fun clearFinished() {
        dao.clearFinished()
        workManager.pruneWork()
    }

    private fun DownloadTaskEntity.toDomain() = DownloadTask(
        id = id,
        batchId = batchId,
        metadata = TrackMetadata(
            title = title, artist = artist, album = album, albumArtist = albumArtist, year = year,
            trackNumber = trackNumber, discNumber = discNumber, genre = genre, durationMs = durationMs,
            isrc = isrc, artworkUrl = artworkUrl,
        ),
        origin = origin,
        originUrl = originUrl,
        status = status,
        bytesDownloaded = bytesDownloaded,
        totalBytes = totalBytes,
        resolvedSourceUrl = resolvedSourceUrl,
        outputUri = outputUri,
        errorMessage = errorMessage,
        workRequestId = workRequestId,
        createdAtEpochMs = createdAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs,
    )
}
