package com.ferlagod.musika.ui.duplicates

import android.app.RecoverableSecurityException
import android.content.IntentSender
import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ferlagod.musika.R
import com.ferlagod.musika.data.library.DuplicateFinder
import com.ferlagod.musika.data.library.DuplicateGroup
import com.ferlagod.musika.data.local.file.MediaWriteAccess
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.ui.common.UiMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface DuplicatesEvent {
    /** Diálogo del sistema que confirma y borra (Android 11+), o permiso de un archivo (Android 10). */
    data class RequestDelete(val intentSender: IntentSender) : DuplicatesEvent
    data object RequestLegacyPermission : DuplicatesEvent
}

@HiltViewModel
class DuplicatesViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val access: MediaWriteAccess,
    private val messages: UiMessages,
    playback: PlaybackController,
) : ViewModel() {

    /** Grupos de copias; null mientras se analiza la biblioteca. */
    val groups: StateFlow<List<DuplicateGroup>?> = library.observeTracks()
        .map { DuplicateFinder.find(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** La canción que suena no se puede borrar. */
    val currentTrackId: StateFlow<Long?> = playback.state.map { it.currentTrackId }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _selected = MutableStateFlow<Set<Long>>(emptySet())
    val selected: StateFlow<Set<Long>> = _selected.asStateFlow()

    /** Borrado en curso (Android 10 o anterior: tras el diálogo propio de confirmación). */
    private val _confirmLegacy = MutableStateFlow(false)
    val confirmLegacy: StateFlow<Boolean> = _confirmLegacy.asStateFlow()

    private val _events = Channel<DuplicatesEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var pending: List<LocalTrack> = emptyList()

    /** Si [track] puede marcarse: no es la que suena y no deja su grupo sin ninguna copia. */
    fun canSelect(group: DuplicateGroup, track: LocalTrack, selected: Set<Long>, current: Long?): Boolean {
        if (track.id in selected) return true
        if (track.id == current) return false
        return group.tracks.count { it.id !in selected && it.id != track.id } >= 1
    }

    fun toggle(group: DuplicateGroup, track: LocalTrack) {
        _selected.update { sel ->
            when {
                track.id in sel -> sel - track.id
                canSelect(group, track, sel, currentTrackId.value) -> sel + track.id
                else -> sel
            }
        }
    }

    /** Marca todas las copias menos la sugerida de cada grupo (y nunca la que suena). */
    fun selectSuggested() {
        val current = currentTrackId.value
        _selected.value = groups.value.orEmpty().flatMap { g ->
            g.tracks.filter { it.id != g.bestId && it.id != current }.map { it.id }
        }.toSet()
    }

    fun clearSelection() {
        _selected.value = emptySet()
    }

    fun delete() {
        val ids = _selected.value
        val tracks = groups.value.orEmpty().flatMap { it.tracks }.filter { it.id in ids }
        if (tracks.isEmpty()) return
        pending = tracks
        deletedSoFar = 0
        if (!requestNextBatch()) _confirmLegacy.value = true
    }

    /** Tamaño del lote enviado al diálogo del sistema (Android 11+). */
    private var batchSize = 0

    /** Pide el borrado del siguiente lote; false si no hay diálogo del sistema (Android 10 o anterior). */
    private fun requestNextBatch(): Boolean {
        val batch = pending.take(MediaWriteAccess.MAX_BATCH)
        val request = access.deleteRequest(batch) ?: return false
        batchSize = batch.size
        viewModelScope.launch { _events.send(DuplicatesEvent.RequestDelete(request)) }
        return true
    }

    fun dismissLegacyConfirm() {
        _confirmLegacy.value = false
        pending = emptyList()
    }

    /** Android 10 o anterior, tras confirmar en el diálogo propio. */
    fun confirmLegacyDelete() {
        _confirmLegacy.value = false
        viewModelScope.launch {
            if (access.needsLegacyPermission()) _events.send(DuplicatesEvent.RequestLegacyPermission) else deleteRemaining()
        }
    }

    /** Resultado del diálogo del sistema o del permiso. */
    fun onAccessResult(granted: Boolean) {
        if (!granted) {
            pending = emptyList()
            // Lotes anteriores ya aceptados: se refresca y se informa de lo borrado
            if (deletedSoFar > 0) viewModelScope.launch { finish(deletedSoFar); deletedSoFar = 0 }
            return
        }
        viewModelScope.launch {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // El sistema ya ha borrado el lote al aceptar: se sigue con el siguiente, si queda
                deletedSoFar += batchSize
                pending = pending.drop(batchSize)
                if (pending.isNotEmpty() && requestNextBatch()) return@launch
                finish(deletedSoFar)
                deletedSoFar = 0
            } else {
                deleteRemaining()
            }
        }
    }

    private var deletedSoFar = 0

    private suspend fun deleteRemaining() {
        while (pending.isNotEmpty()) {
            val track = pending.first()
            try {
                val ok = withContext(Dispatchers.IO) { access.deleteDirect(track) }
                if (ok) deletedSoFar++ else Log.w(TAG, "No se pudo borrar ${track.displayName}")
            } catch (e: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                    // Android 10: permiso para este archivo y se reintenta al volver
                    _events.send(DuplicatesEvent.RequestDelete(e.userAction.actionIntent.intentSender))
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
        _selected.value = emptySet()
        library.refresh()
        messages.post(R.string.msg_duplicates_deleted, count)
    }

    private companion object {
        const val TAG = "Duplicates"
    }
}
