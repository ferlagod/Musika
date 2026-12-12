package com.ferlagod.musika.data.lyrics

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.ferlagod.musika.R
import com.ferlagod.musika.data.download.DownloadNotifications
import com.ferlagod.musika.domain.lyrics.BulkLyricsProgress
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.LyricsRepository
import com.ferlagod.musika.domain.repository.OnlineLyricsResult
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Recorre la biblioteca y descarga de LRCLIB la letra de cada canción que aún no tiene ninguna
 * (ni `.lrc`, ni incrustada, ni en la caché). Se guarda con la misma estrategia que la descarga
 * individual: `.lrc` junto al audio si hay acceso a la carpeta y, si no, en la caché de la app.
 * Va de una en una y con una pausa entre peticiones para no cargar el servicio.
 */
@HiltWorker
class BulkLyricsWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val library: LibraryRepository,
    private val lyrics: LyricsRepository,
) : CoroutineWorker(context, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(BulkLyricsProgress())

    override suspend fun doWork(): Result {
        DownloadNotifications.ensureChannel(applicationContext)
        val tracks = library.getAllTracks()
        var progress = BulkLyricsProgress(total = tracks.size)
        publish(progress)
        var consecutiveErrors = 0
        for (track in tracks) {
            val outcome = try {
                if (lyrics.rawLyrics(track) != null) {
                    BulkLyricsProgress.Outcome.ALREADY
                } else {
                    val result = lyrics.downloadBest(track).getOrElse { e ->
                        Log.w(TAG_LOG, "Sin respuesta para ${track.displayName}", e)
                        null
                    }
                    delay(REQUEST_PAUSE_MS)
                    when (result) {
                        OnlineLyricsResult.SAVED_FILE, OnlineLyricsResult.SAVED_CACHE -> BulkLyricsProgress.Outcome.FOUND
                        OnlineLyricsResult.NOT_FOUND -> BulkLyricsProgress.Outcome.NOT_FOUND
                        null -> BulkLyricsProgress.Outcome.ERROR
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG_LOG, "Error con ${track.displayName}", e)
                BulkLyricsProgress.Outcome.ERROR
            }
            progress = progress.record(outcome)
            consecutiveErrors = if (outcome == BulkLyricsProgress.Outcome.ERROR) consecutiveErrors + 1 else 0
            publish(progress)
            // Sin red o el servicio caído: se para y se puede relanzar luego
            if (consecutiveErrors >= MAX_CONSECUTIVE_ERRORS) {
                return Result.failure(progress.toData(stoppedOffline = true))
            }
        }
        return Result.success(progress.toData())
    }

    private suspend fun publish(progress: BulkLyricsProgress) {
        setProgress(progress.toData())
        // Notificación cada pocas canciones para no saturar al sistema
        if (progress.done % NOTIFY_EVERY == 0 || progress.done == progress.total) {
            runCatching { setForeground(foregroundInfo(progress)) }
        }
    }

    private fun foregroundInfo(progress: BulkLyricsProgress): ForegroundInfo {
        val context = applicationContext
        val text = if (progress.total == 0) {
            context.getString(R.string.lyrics_bulk_preparing)
        } else {
            context.getString(R.string.lyrics_bulk_progress, progress.done, progress.total, progress.found)
        }
        val notification = DownloadNotifications.progress(
            context,
            context.getString(R.string.lyrics_bulk_title),
            text,
            progress.percent.takeIf { progress.total > 0 },
            WorkManager.getInstance(context).createCancelPendingIntent(id),
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val UNIQUE_NAME = "bulk-lyrics"
        private const val TAG_LOG = "BulkLyrics"
        private const val NOTIFICATION_ID = 9_101
        private const val REQUEST_PAUSE_MS = 250L
        private const val NOTIFY_EVERY = 5
        private const val MAX_CONSECUTIVE_ERRORS = 8

        private fun BulkLyricsProgress.toData(stoppedOffline: Boolean = false) = workDataOf(
            KEY_TOTAL to total, KEY_DONE to done, KEY_FOUND to found,
            KEY_ALREADY to already, KEY_NOT_FOUND to notFound, KEY_ERRORS to errors,
            KEY_OFFLINE to stoppedOffline,
        )

        const val KEY_TOTAL = "total"
        const val KEY_DONE = "done"
        const val KEY_FOUND = "found"
        const val KEY_ALREADY = "already"
        const val KEY_NOT_FOUND = "not_found"
        const val KEY_ERRORS = "errors"
        const val KEY_OFFLINE = "offline"
    }
}
