package com.ferlagod.musika.data.library

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.data.local.file.MediaWriteAccess
import com.ferlagod.musika.domain.repository.LibraryRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Borrado de archivos por «No me gusta», que puede pulsarse desde la pantalla de bloqueo o Android
 * Auto, donde no se puede mostrar el diálogo de confirmación del sistema.
 *
 * - Si el archivo es de esta app (sus descargas) se borra al momento.
 * - Si no, queda en [PendingDeletions] (oculto de la biblioteca) y se borra en cuanto la app está
 *   en primer plano, con el diálogo del sistema; con el acceso especial «Gestión de multimedia»
 *   concedido, Android lo acepta sin preguntar.
 */
@Singleton
class TrackDeleter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val pending: PendingDeletions,
    private val library: LibraryRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    val pendingIds: Flow<Set<Long>> = pending.ids

    /** Pistas incluidas en el último diálogo del sistema, a la espera de su resultado. */
    private var requested: Set<Long> = emptySet()

    private val collection: Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

    private fun uriOf(id: Long): Uri = ContentUris.withAppendedId(collection, id)

    /** Oculta la pista y borra su archivo si se puede sin preguntar. */
    suspend fun dislike(trackId: Long) {
        pending.add(trackId)
        val r = tryDirect(trackId)
        if (r == Direct.DELETED || r == Direct.GONE) {
            library.refresh()
            pending.remove(listOf(trackId))
        }
    }

    /**
     * Con la app en primer plano: borra lo que pueda directamente y devuelve el diálogo del sistema
     * para el resto, o null si no queda nada.
     */
    suspend fun foregroundRequest(): IntentSender? {
        val ids = pending.ids.first()
        if (ids.isEmpty()) return null
        var recoverable: IntentSender? = null
        val remaining = ids.filter { id ->
            // Ya no existe (borrada fuera de la app o por un diálogo anterior): nada que pedir
            if (!exists(id)) return@filter false
            when (val r = tryDirect(id)) {
                Direct.DELETED, Direct.GONE -> false
                Direct.DENIED -> true
                is Direct.Recoverable -> { if (recoverable == null) recoverable = r.sender; true }
            }
        }
        if (remaining.size < ids.size) {
            library.refresh()
            pending.remove(ids - remaining.toSet())
        }
        if (remaining.isEmpty()) return null
        // Un lote por diálogo: al procesar el resultado, la app vuelve a pedir lo que quede
        val batch = remaining.take(MediaWriteAccess.MAX_BATCH)
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                try {
                    // En Android 11+ se envía a la papelera (recuperable durante 30 días) en vez de borrar sin vuelta atrás
                    MediaStore.createTrashRequest(context.contentResolver, batch.map(::uriOf), true).intentSender
                        .also { requested = batch.toSet() }
                } catch (e: Exception) {
                    try {
                        MediaStore.createDeleteRequest(context.contentResolver, batch.map(::uriOf)).intentSender
                            .also { requested = batch.toSet() }
                    } catch (e2: IllegalArgumentException) {
                        Log.w(TAG, "No se pudo pedir el borrado", e2)
                        null
                    }
                }
            }
            recoverable != null -> {
                // Android 10: permiso archivo a archivo; tras aceptarlo se reintenta el borrado
                requested = emptySet()
                recoverable
            }
            else -> {
                // Android 8-9 sin permiso de escritura: no hay forma de borrarlas, vuelven a verse
                Log.w(TAG, "Sin permiso para borrar ${remaining.size} pistas")
                pending.remove(remaining)
                null
            }
        }
    }

    /**
     * Resultado del diálogo. Aceptado en Android 11+: el sistema ya ha borrado los archivos.
     * Rechazado: se renuncia a borrarlas y vuelven a la biblioteca. Devuelve si se borraron.
     */
    suspend fun onRequestResult(granted: Boolean): Boolean {
        val ids = requested
        requested = emptySet()
        if (granted) {
            if (ids.isNotEmpty()) {
                library.refresh()
                pending.remove(ids)
            }
            return true
        }
        // Rechazado: se renuncia a todas las pendientes, no solo al lote mostrado (si no, saldría
        // otro diálogo con el resto justo después de decir que no)
        pending.remove(pending.ids.first())
        return false
    }

    private sealed interface Direct {
        data object DELETED : Direct
        data object GONE : Direct
        data object DENIED : Direct
        data class Recoverable(val sender: IntentSender) : Direct
    }

    private suspend fun exists(id: Long): Boolean = withContext(io) {
        try {
            context.contentResolver.query(uriOf(id), arrayOf(MediaStore.Audio.Media._ID), null, null, null)
                ?.use { it.count > 0 } ?: false
        } catch (e: SecurityException) {
            true
        }
    }

    private suspend fun tryDirect(id: Long): Direct = withContext(io) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_TRASHED, 1) }
                if (context.contentResolver.update(uriOf(id), values, null, null) > 0) return@withContext Direct.DELETED
            }
            if (context.contentResolver.delete(uriOf(id), null, null) > 0) Direct.DELETED else Direct.GONE
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                Direct.Recoverable(e.userAction.actionIntent.intentSender)
            } else {
                Direct.DENIED
            }
        } catch (e: IllegalArgumentException) {
            Direct.GONE
        }
    }

    private companion object {
        const val TAG = "TrackDeleter"
    }
}
