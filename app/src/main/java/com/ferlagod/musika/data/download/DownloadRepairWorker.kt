package com.ferlagod.musika.data.download

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ferlagod.musika.data.local.db.dao.DownloadTaskDao
import com.ferlagod.musika.data.local.db.entity.DownloadTaskEntity
import com.ferlagod.musika.data.local.file.AudioFileAccess
import com.ferlagod.musika.domain.model.DownloadStatus
import com.ferlagod.musika.domain.repository.LibraryRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileNotFoundException

/**
 * Arregla en segundo plano, una sola vez tras actualizar, las descargas que se guardaron sin título,
 * artista ni carátula (en móviles Samsung el etiquetado fallaba siempre, ver [Mp4Normalizer]).
 * Solo toca archivos sin etiquetas legibles: si el usuario las cambió a mano, se respetan.
 */
@HiltWorker
class DownloadRepairWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val dao: DownloadTaskDao,
    private val storage: DownloadStorage,
    private val files: AudioFileAccess,
    private val library: LibraryRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        var fixed = 0
        for (task in dao.completedWithOutput()) {
            try {
                if (repair(task)) fixed++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo reparar la descarga ${task.id}", e)
            }
        }
        if (fixed > 0) runCatching { library.refresh() }
        Log.i(TAG, "Descargas reparadas: $fixed")
        prefs(applicationContext).edit { putInt(KEY_DONE, REPAIR_VERSION) }
        return Result.success()
    }

    /** True si el archivo estaba sin etiquetas y se ha reescrito con ellas. */
    private suspend fun repair(task: DownloadTaskEntity): Boolean {
        val uri = task.outputUri?.toUri() ?: return false
        val (name, path) = storage.publishedFile(uri) ?: return false
        val resolver = applicationContext.contentResolver
        val temp = File(storage.workDir, "repair-${task.id}.${name.substringAfterLast('.', "m4a")}")
        try {
            try {
                resolver.openInputStream(uri)?.use { input -> temp.outputStream().use { input.copyTo(it) } } ?: return false
            } catch (_: FileNotFoundException) {
                return false // el usuario lo borró
            }
            if (!storage.lacksTags(temp)) return false
            if (Mp4Normalizer.isMp4(temp)) Mp4Normalizer.normalizeFile(temp)
            val meta = DownloadWorker.metadataOf(task)
            val artwork = storage.fetchArtwork(meta.artworkUrl)
            if (!storage.tag(temp, meta, artwork) || !storage.hasTags(temp, meta, artwork != null)) return false
            // La app creó el archivo, así que puede reescribirlo sin pedir permiso
            resolver.openOutputStream(uri, "wt")?.use { out -> temp.inputStream().use { it.copyTo(out) } } ?: return false
            files.scan(listOf(path))
            if (task.errorMessage != null) {
                dao.updateStatus(task.id, DownloadStatus.COMPLETED, null, System.currentTimeMillis())
            }
            Log.i(TAG, "Etiquetas reparadas: $name")
            return true
        } finally {
            temp.delete()
        }
    }

    companion object {
        private const val TAG = "DownloadRepair"
        private const val UNIQUE_NAME = "download-repair"
        private const val PREFS = "maintenance"
        private const val KEY_DONE = "download_repair"

        /** Súbelo si un arreglo futuro necesita volver a revisar las descargas. */
        private const val REPAIR_VERSION = 1

        private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        /** Se llama al arrancar la app: programa la revisión si aún no se ha hecho. */
        fun scheduleIfNeeded(context: Context) {
            if (prefs(context).getInt(KEY_DONE, 0) >= REPAIR_VERSION) return
            val request = OneTimeWorkRequestBuilder<DownloadRepairWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED) // para recuperar las carátulas
                        .setRequiresBatteryNotLow(true)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
