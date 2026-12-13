package com.ferlagod.musika.data.tags

import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.ferlagod.musika.domain.lyrics.BulkLyricsProgress
import com.ferlagod.musika.domain.lyrics.BulkLyricsState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lanza, cancela y observa el completado de etiquetas y carátulas de toda la biblioteca. Usa el
 * mismo recuento que la descarga de letras: «encontradas» son las canciones completadas.
 */
@Singleton
class BulkTagsDownloader @Inject constructor(
    private val workManager: WorkManager,
) {
    val state: Flow<BulkLyricsState> = workManager
        .getWorkInfosForUniqueWorkFlow(BulkTagsWorker.UNIQUE_NAME)
        .map { infos -> infos.firstOrNull()?.toState() ?: BulkLyricsState.Idle }
        .distinctUntilChanged()

    fun start() {
        val request = OneTimeWorkRequestBuilder<BulkTagsWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        workManager.enqueueUniqueWork(BulkTagsWorker.UNIQUE_NAME, ExistingWorkPolicy.KEEP, request)
    }

    fun cancel() {
        workManager.cancelUniqueWork(BulkTagsWorker.UNIQUE_NAME)
    }

    private fun WorkInfo.toState(): BulkLyricsState = when (state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.BLOCKED ->
            BulkLyricsState.Running(progress.toProgress())
        WorkInfo.State.SUCCEEDED -> BulkLyricsState.Finished(outputData.toProgress())
        WorkInfo.State.FAILED -> BulkLyricsState.Finished(
            outputData.toProgress(),
            offline = outputData.getBoolean(BulkTagsWorker.KEY_OFFLINE, false),
        )
        WorkInfo.State.CANCELLED -> BulkLyricsState.Finished(progress.toProgress(), cancelled = true)
    }

    private fun Data.toProgress() = BulkLyricsProgress(
        total = getInt(BulkTagsWorker.KEY_TOTAL, 0),
        done = getInt(BulkTagsWorker.KEY_DONE, 0),
        found = getInt(BulkTagsWorker.KEY_FOUND, 0),
        already = getInt(BulkTagsWorker.KEY_ALREADY, 0),
        notFound = getInt(BulkTagsWorker.KEY_NOT_FOUND, 0),
        errors = getInt(BulkTagsWorker.KEY_ERRORS, 0),
    )
}
