package com.ferlagod.musika.data.lyrics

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

/** Lanza, cancela y observa la descarga de letras de toda la biblioteca. */
@Singleton
class BulkLyricsDownloader @Inject constructor(
    private val workManager: WorkManager,
) {
    val state: Flow<BulkLyricsState> = workManager
        .getWorkInfosForUniqueWorkFlow(BulkLyricsWorker.UNIQUE_NAME)
        .map { infos -> infos.firstOrNull()?.toState() ?: BulkLyricsState.Idle }
        .distinctUntilChanged()

    fun start() {
        val request = OneTimeWorkRequestBuilder<BulkLyricsWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        // KEEP: si ya está en marcha no se duplica
        workManager.enqueueUniqueWork(BulkLyricsWorker.UNIQUE_NAME, ExistingWorkPolicy.KEEP, request)
    }

    fun cancel() {
        workManager.cancelUniqueWork(BulkLyricsWorker.UNIQUE_NAME)
    }

    private fun WorkInfo.toState(): BulkLyricsState = when (state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.BLOCKED ->
            BulkLyricsState.Running(progress.toProgress())
        WorkInfo.State.SUCCEEDED -> BulkLyricsState.Finished(outputData.toProgress())
        WorkInfo.State.FAILED -> BulkLyricsState.Finished(
            outputData.toProgress(),
            offline = outputData.getBoolean(BulkLyricsWorker.KEY_OFFLINE, false),
        )
        WorkInfo.State.CANCELLED -> BulkLyricsState.Finished(progress.toProgress(), cancelled = true)
    }

    private fun Data.toProgress() = BulkLyricsProgress(
        total = getInt(BulkLyricsWorker.KEY_TOTAL, 0),
        done = getInt(BulkLyricsWorker.KEY_DONE, 0),
        found = getInt(BulkLyricsWorker.KEY_FOUND, 0),
        already = getInt(BulkLyricsWorker.KEY_ALREADY, 0),
        notFound = getInt(BulkLyricsWorker.KEY_NOT_FOUND, 0),
        errors = getInt(BulkLyricsWorker.KEY_ERRORS, 0),
    )
}
