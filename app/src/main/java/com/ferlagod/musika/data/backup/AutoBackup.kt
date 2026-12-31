package com.ferlagod.musika.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.net.toUri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.domain.backup.AutoBackupFiles
import com.ferlagod.musika.domain.repository.BackupRepository
import com.ferlagod.musika.domain.repository.LibraryRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

enum class AutoBackupFrequency(val days: Long) { OFF(0), DAILY(1), WEEKLY(7) }

enum class AutoBackupError { FOLDER, LIBRARY, OTHER }

data class AutoBackupState(
    val frequency: AutoBackupFrequency = AutoBackupFrequency.OFF,
    val folderUri: String? = null,
    val lastAtEpochMs: Long? = null,
    /** Por qué falló el último intento; `null` si salió bien. */
    val error: AutoBackupError? = null,
)

/**
 * Copia de seguridad periódica en una carpeta elegida por el usuario. Conserva las últimas
 * [AutoBackupFiles.KEEP] y solo borra archivos creados por ella misma.
 */
@Singleton
class AutoBackup @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
    private val store: DataStore<Preferences>,
    private val backup: BackupRepository,
    private val library: LibraryRepository,
) {
    val state: Flow<AutoBackupState> = store.data.map { p ->
        AutoBackupState(
            frequency = AutoBackupFrequency.entries.firstOrNull { it.name == p[FREQUENCY] } ?: AutoBackupFrequency.OFF,
            folderUri = p[FOLDER],
            lastAtEpochMs = p[LAST_AT],
            error = AutoBackupError.entries.firstOrNull { it.name == p[ERROR] },
        )
    }.distinctUntilChanged()

    /** Guarda la configuración y (re)programa el trabajo: la primera copia se hace en el momento. */
    suspend fun configure(frequency: AutoBackupFrequency, folderUri: String?) {
        store.edit { p ->
            p[FREQUENCY] = frequency.name
            if (folderUri == null) p.remove(FOLDER) else p[FOLDER] = folderUri
            p.remove(ERROR)
        }
        val work = WorkManager.getInstance(context)
        if (frequency == AutoBackupFrequency.OFF || folderUri == null) {
            work.cancelUniqueWork(WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(frequency.days, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        work.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
    }

    /** Hace una copia ahora. Devuelve `null` si salió bien. */
    suspend fun run(now: LocalDateTime = LocalDateTime.now()): AutoBackupError? = withContext(io) {
        val folder = state.first().folderUri?.toUri() ?: return@withContext AutoBackupError.FOLDER
        val error = try {
            write(folder, now)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Copia automática fallida", e)
            AutoBackupError.OTHER
        }
        store.edit { p ->
            if (error == null) {
                p[LAST_AT] = System.currentTimeMillis()
                p.remove(ERROR)
            } else {
                p[ERROR] = error.name
            }
        }
        error
    }

    private suspend fun write(tree: Uri, now: LocalDateTime): AutoBackupError? {
        // Sin permiso de audio o con la tarjeta fuera la copia saldría vacía y, con el tiempo,
        // acabaría sustituyendo a las buenas
        if (library.observeAllTracks().first().isEmpty()) return AutoBackupError.LIBRARY
        val resolver = context.contentResolver
        val file = try {
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            DocumentsContract.createDocument(resolver, parent, "application/json", AutoBackupFiles.name(now))
        } catch (e: Exception) { // carpeta borrada, permiso retirado, tarjeta fuera...
            Log.w(TAG, "No se puede escribir en la carpeta de copias", e)
            null
        } ?: return AutoBackupError.FOLDER
        var complete = false
        try {
            backup.export(file.toString()).getOrThrow()
            complete = true
        } finally {
            if (!complete) runCatching { DocumentsContract.deleteDocument(resolver, file) }
        }
        // La copia nueva ya está a salvo: que falle la limpieza no la convierte en un error
        runCatching { prune(tree) }.onFailure { Log.w(TAG, "No se pudieron borrar copias antiguas", it) }
        return null
    }

    private fun prune(tree: Uri) {
        val resolver = context.contentResolver
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val idByName = HashMap<String, String>()
        resolver.query(children, columns, null, null, null)?.use { c ->
            while (c.moveToNext()) c.getString(1)?.let { idByName[it] = c.getString(0) }
        }
        AutoBackupFiles.toDelete(idByName.keys).forEach { name ->
            DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, idByName.getValue(name)))
        }
    }

    private companion object {
        const val TAG = "AutoBackup"
        const val WORK_NAME = "auto-backup"
        val FREQUENCY = stringPreferencesKey("auto_backup_frequency")
        val FOLDER = stringPreferencesKey("auto_backup_folder")
        val LAST_AT = longPreferencesKey("auto_backup_last_at")
        val ERROR = stringPreferencesKey("auto_backup_error")
    }
}
