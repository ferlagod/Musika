package com.ferlagod.musika.data.tags

import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.ferlagod.musika.domain.tags.BulkTagsProgress
import com.ferlagod.musika.domain.tags.BulkTagsState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lanza, cancela y observa el completado de etiquetas y carátulas de toda la biblioteca, con
 * desglose por tipo de dato y opción para reintentar únicamente las canciones no encontradas.
 */
@Singleton
class BulkTagsDownloader @Inject constructor(
    private val workManager: WorkManager,
    private val memory: TagScanMemory,
) {
    val state: Flow<BulkTagsState> = workManager
        .getWorkInfosForUniqueWorkFlow(BulkTagsWorker.UNIQUE_NAME)
        .map { infos -> infos.firstOrNull()?.toState() ?: BulkTagsState.Idle }
        .distinctUntilChanged()

    val notFoundCount: StateFlow<Int> = memory.notFoundCount

    fun start() {
        val request = OneTimeWorkRequestBuilder<BulkTagsWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        workManager.enqueueUniqueWork(BulkTagsWorker.UNIQUE_NAME, ExistingWorkPolicy.KEEP, request)
    }

    /** Borra solo las entradas «sin encontrar» de la memoria y lanza una nueva pasada. */
    fun retryNotFound() {
        memory.clearNotFound()
        start()
    }

    fun cancel() {
        workManager.cancelUniqueWork(BulkTagsWorker.UNIQUE_NAME)
    }

    private fun WorkInfo.toState(): BulkTagsState = when (state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.BLOCKED ->
            BulkTagsState.Running(progress.toProgress())
        WorkInfo.State.SUCCEEDED -> BulkTagsState.Finished(outputData.toProgress())
        WorkInfo.State.FAILED -> BulkTagsState.Finished(
            outputData.toProgress(),
            offline = outputData.getBoolean(BulkTagsWorker.KEY_OFFLINE, false),
        )
        WorkInfo.State.CANCELLED -> BulkTagsState.Finished(progress.toProgress(), cancelled = true)
    }

    private fun Data.toProgress() = BulkTagsProgress(
        total = getInt(BulkTagsWorker.KEY_TOTAL, 0),
        done = getInt(BulkTagsWorker.KEY_DONE, 0),
        found = getInt(BulkTagsWorker.KEY_FOUND, 0),
        already = getInt(BulkTagsWorker.KEY_ALREADY, 0),
        notFound = getInt(BulkTagsWorker.KEY_NOT_FOUND, 0),
        rateLimited = getInt(BulkTagsWorker.KEY_RATE_LIMITED, 0),
        errors = getInt(BulkTagsWorker.KEY_ERRORS, 0),
        coversFilled = getInt(BulkTagsWorker.KEY_COVERS, 0),
        genresFilled = getInt(BulkTagsWorker.KEY_GENRES, 0),
        albumsFilled = getInt(BulkTagsWorker.KEY_ALBUMS, 0),
        yearsFilled = getInt(BulkTagsWorker.KEY_YEARS, 0),
    )
}
