package com.ferlagod.musika.ui.damaged

import android.app.RecoverableSecurityException
import android.content.IntentSender
import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ferlagod.musika.R
import com.ferlagod.musika.data.local.file.MediaWriteAccess
import com.ferlagod.musika.data.library.DamageReason
import com.ferlagod.musika.data.library.DamagedFileScanner
import com.ferlagod.musika.data.library.DamagedScanState
import com.ferlagod.musika.data.tags.BulkTagsDownloader
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.ui.common.UiMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface DamagedFilesEvent {
    /** Diálogo del sistema que confirma y envía a la papelera (Android 11+), o permiso de un archivo (Android 10). */
    data class RequestAccess(val intentSender: IntentSender) : DamagedFilesEvent
    data object RequestLegacyPermission : DamagedFilesEvent
}

/**
 * Archivos dañados: los que el completado de etiquetas no pudo leer y de los que Android tampoco
 * conoce la duración (sin audio reproducible, típico de descargas fallidas). Exigir las dos cosas
 * evita tocar audios en formatos raros que no se leen pero sí suenan.
 */
fun damagedTracks(library: LibraryRepository, bulkTags: BulkTagsDownloader, scanner: DamagedFileScanner): Flow<List<DamagedFile>> =
    combine(library.observeTracks(), bulkTags.unreadableIds, scanner.found) { tracks, ids, scanned ->
        if (ids.isEmpty() && scanned.isEmpty()) return@combine emptyList()
        tracks.mapNotNull { t ->
            // Lo que encontró la búsqueda manda (trae el motivo); si no, el criterio del completado
            scanned[t.id]?.let { DamagedFile(t, it) }
                ?: DamagedFile(t, DamageReason.NO_AUDIO).takeIf { t.id in ids && t.durationMs <= 0 }
        }.sortedBy { it.track.relativePath + it.track.displayName }
    }.flowOn(Dispatchers.Default)

/** Un archivo dañado y por qué. */
data class DamagedFile(val track: LocalTrack, val reason: DamageReason)

@HiltViewModel
class DamagedFilesViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val bulkTags: BulkTagsDownloader,
    private val scanner: DamagedFileScanner,
    private val access: MediaWriteAccess,
    private val messages: UiMessages,
) : ViewModel() {

    /** null mientras se carga la biblioteca. */
    val files: StateFlow<List<DamagedFile>?> = damagedTracks(library, bulkTags, scanner)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Búsqueda activa de archivos dañados (botón «Buscar»). */
    val scanState: StateFlow<DamagedScanState> = scanner.state

    fun scan() = scanner.start()
    fun cancelScan() = scanner.cancel()

    /** Se guardan las desmarcadas: así todas empiezan marcadas, como se espera al limpiar. */
    private val _deselected = MutableStateFlow<Set<Long>>(emptySet())
    val deselected: StateFlow<Set<Long>> = _deselected.asStateFlow()

    /** Android 10 o anterior: sin papelera, se borra definitivamente tras un diálogo propio. */
    private val _confirmLegacy = MutableStateFlow(false)
    val confirmLegacy: StateFlow<Boolean> = _confirmLegacy.asStateFlow()

    private val _events = Channel<DamagedFilesEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var pending: List<LocalTrack> = emptyList()
    private var deletedSoFar = 0
    private val deletedIds = HashSet<Long>()

    fun toggle(track: LocalTrack) {
        _deselected.update { if (track.id in it) it - track.id else it + track.id }
    }

    private fun selectedTracks() = files.value.orEmpty().map { it.track }.filter { it.id !in _deselected.value }

    fun delete() {
        val tracks = selectedTracks()
        if (tracks.isEmpty()) return
        pending = tracks
        deletedSoFar = 0
        if (!requestNextBatch()) _confirmLegacy.value = true
    }

    /** Lote enviado al diálogo del sistema (Android 11+). */
    private var batch: List<LocalTrack> = emptyList()

    /** Pide enviar a la papelera el siguiente lote; false si no hay papelera (Android 10 o anterior). */
    private fun requestNextBatch(): Boolean {
        val next = pending.take(MediaWriteAccess.MAX_BATCH)
        val request = access.trashRequest(next) ?: return false
        batch = next
        viewModelScope.launch { _events.send(DamagedFilesEvent.RequestAccess(request)) }
        return true
    }

    fun dismissLegacyConfirm() {
        _confirmLegacy.value = false
        pending = emptyList()
    }

    fun confirmLegacyDelete() {
        _confirmLegacy.value = false
        viewModelScope.launch {
            if (access.needsLegacyPermission()) _events.send(DamagedFilesEvent.RequestLegacyPermission) else deleteRemaining()
        }
    }

    /** Resultado del diálogo del sistema o del permiso. */
    fun onAccessResult(granted: Boolean) {
        if (!granted) {
            pending = emptyList()
            // Lotes anteriores ya aceptados: se refresca y se informa de lo enviado a la papelera
            if (deletedSoFar > 0) viewModelScope.launch { finish(deletedSoFar); deletedSoFar = 0 }
            return
        }
        viewModelScope.launch {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // El sistema ya ha enviado el lote a la papelera al aceptar: siguiente lote, si queda
                deletedIds += batch.map { it.id }
                deletedSoFar += batch.size
                pending = pending.drop(batch.size)
                if (pending.isNotEmpty() && requestNextBatch()) return@launch
                finish(deletedSoFar)
                deletedSoFar = 0
            } else {
                deleteRemaining()
            }
        }
    }

    private suspend fun deleteRemaining() {
        while (pending.isNotEmpty()) {
            val track = pending.first()
            try {
                val ok = withContext(Dispatchers.IO) { access.deleteDirect(track) }
                if (ok) {
                    deletedSoFar++
                    deletedIds += track.id
                } else {
                    Log.w(TAG, "No se pudo borrar ${track.displayName}")
                }
            } catch (e: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                    // Android 10: permiso para este archivo y se reintenta al volver
                    _events.send(DamagedFilesEvent.RequestAccess(e.userAction.actionIntent.intentSender))
                    return
                }
                Log.w(TAG, "Sin permiso para borrar ${track.displayName}", e)
            }
            pending = pending.drop(1)
        }
        finish(deletedSoFar)
        deletedSoFar = 0
    }

    private suspend fun finish(count: Int) {
        pending = emptyList()
        withContext(Dispatchers.IO) {
            bulkTags.forget(deletedIds.toSet())
            scanner.forget(deletedIds.toSet())
        }
        deletedIds.clear()
        _deselected.value = emptySet()
        library.refresh()
        messages.post(R.string.msg_damaged_deleted, count)
    }

    private companion object {
        const val TAG = "DamagedFiles"
    }
}
