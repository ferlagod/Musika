package com.ferlagod.musika.data.backup

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class AutoBackupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val autoBackup: AutoBackup,
) : CoroutineWorker(context, params) {
    /** Un fallo se reintenta un par de veces y, si sigue, se espera a la próxima fecha. */
    override suspend fun doWork(): Result = when {
        autoBackup.run() == null -> Result.success()
        runAttemptCount < MAX_RETRIES -> Result.retry()
        else -> Result.failure()
    }

    private companion object {
        const val MAX_RETRIES = 2
    }
}
