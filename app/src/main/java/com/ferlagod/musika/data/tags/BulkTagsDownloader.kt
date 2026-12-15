package com.ferlagod.musika.data.tags

import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.ferlagod.musika.domain.tags.BulkTagsProgress
import com.ferlagod.musika.domain.tags.BulkTagsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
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
        .flowOn(Dispatchers.IO) // el resumen de una pasada detenida se lee de disco

    val notFoundCount: StateFlow<Int> = memory.notFoundCount

    /** Canciones que el completado no pudo leer: candidatas a archivo dañado. */
    val unreadableIds: StateFlow<Set<Long>> = memory.unreadableIds

    /** Tras borrar archivos dañados, para que dejen de contar. */
    fun forget(ids: Set<Long>) = memory.forget(ids)

    fun start() = enqueue(onlyNotFound = false)

    /** Revisa de nuevo solo las canciones recordadas como «sin encontrar», sin recorrer el resto. */
    fun retryNotFound() = enqueue(onlyNotFound = true)

    /** Reescribe como texto los géneros guardados como código ID3 («(137)» → «Heavy Metal»). */
    fun fixGenreCodes() = enqueue(fixGenres = true, needsNetwork = false)

    private fun enqueue(onlyNotFound: Boolean = false, fixGenres: Boolean = false, needsNetwork: Boolean = true) {
        val network = if (needsNetwork) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED
        val request = OneTimeWorkRequestBuilder<BulkTagsWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(
                workDataOf(
                    BulkTagsWorker.KEY_ONLY_NOT_FOUND to onlyNotFound,
                    BulkTagsWorker.KEY_FIX_GENRES to fixGenres,
                ),
            )
            .build()
        workManager.enqueueUniqueWork(BulkTagsWorker.UNIQUE_NAME, ExistingWorkPolicy.KEEP, request)
    }

    fun cancel() {
        workManager.cancelUniqueWork(BulkTagsWorker.UNIQUE_NAME)
    }

    private fun WorkInfo.toState(): BulkTagsState = when (state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED ->
            BulkTagsState.Running(progress.toProgress(), waiting = runAttemptCount == 0)
        WorkInfo.State.RUNNING -> BulkTagsState.Running(progress.toProgress())
        WorkInfo.State.SUCCEEDED -> BulkTagsState.Finished(outputData.toProgress())
        WorkInfo.State.FAILED -> BulkTagsState.Finished(
            outputData.toProgress(),
            offline = outputData.getBoolean(BulkTagsWorker.KEY_OFFLINE, false),
        )
        // WorkManager descarta el progreso al cancelar: el resumen lo guarda el propio worker
        WorkInfo.State.CANCELLED -> BulkTagsState.Finished(
            memory.loadLastRun() ?: progress.toProgress(),
            cancelled = true,
        )
    }

    private fun Data.toProgress() = BulkTagsProgress(
        total = getInt(BulkTagsWorker.KEY_TOTAL, 0),
        done = getInt(BulkTagsWorker.KEY_DONE, 0),
        found = getInt(BulkTagsWorker.KEY_FOUND, 0),
        already = getInt(BulkTagsWorker.KEY_ALREADY, 0),
        notFound = getInt(BulkTagsWorker.KEY_NOT_FOUND, 0),
        rateLimited = getInt(BulkTagsWorker.KEY_RATE_LIMITED, 0),
        errors = getInt(BulkTagsWorker.KEY_ERRORS, 0),
        noAccess = getInt(BulkTagsWorker.KEY_NO_ACCESS, 0),
        unreadable = getInt(BulkTagsWorker.KEY_UNREADABLE, 0),
        fixingGenres = getBoolean(BulkTagsWorker.KEY_FIX_GENRES, false),
        coversFilled = getInt(BulkTagsWorker.KEY_COVERS, 0),
        genresFilled = getInt(BulkTagsWorker.KEY_GENRES, 0),
        albumsFilled = getInt(BulkTagsWorker.KEY_ALBUMS, 0),
        yearsFilled = getInt(BulkTagsWorker.KEY_YEARS, 0),
    )
}
