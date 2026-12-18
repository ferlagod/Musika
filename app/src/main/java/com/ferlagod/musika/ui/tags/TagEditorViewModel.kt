package com.ferlagod.musika.ui.tags

import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ferlagod.musika.R
import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.data.local.file.MediaWriteAccess
import com.ferlagod.musika.domain.model.ArtworkEdit
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.TagEdit
import com.ferlagod.musika.domain.model.TagField
import com.ferlagod.musika.domain.model.TrackTags
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.TagRepository
import com.ferlagod.musika.ui.artwork.invalidateArtwork
import com.ferlagod.musika.ui.common.UiMessages
import com.ferlagod.musika.ui.navigation.TagEditorRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlin.math.max

/** Valor de un campo. [original] null = las canciones seleccionadas tienen valores distintos. */
data class FieldState(val original: String?, val value: String) {
    val mixed: Boolean get() = original == null
    /** En un campo mixto solo cuenta como cambio escribir algo; dejarlo vacío lo respeta. */
    val changed: Boolean get() = if (mixed) value.isNotEmpty() else value.trim() != original
}

data class TagEditorState(
    val loading: Boolean = true,
    val tracks: List<LocalTrack> = emptyList(),
    val fields: Map<TagField, FieldState> = emptyMap(),
    val artwork: ArtworkEdit = ArtworkEdit.Keep,
    val artworkPreview: ImageBitmap? = null,
    val artworkMixed: Boolean = false,
    val hasArtwork: Boolean = false,
    val readError: Boolean = false,
    /** Progreso del guardado; null si no se está guardando. */
    val saving: Pair<Int, Int>? = null,
) {
    val multi: Boolean get() = tracks.size > 1
    val visibleFields: List<TagField> get() = TagField.entries.filter { !multi || !it.perTrack }
    val hasChanges: Boolean get() = fields.values.any { it.changed } || artwork != ArtworkEdit.Keep
}

/** Búsqueda de etiquetas en MusicBrainz. */
sealed interface MetadataLookupState {
    data object Idle : MetadataLookupState
    data object Loading : MetadataLookupState
    data class Results(val items: List<com.ferlagod.musika.domain.model.MetadataSuggestion>) : MetadataLookupState
    data object Error : MetadataLookupState
}

sealed interface TagEditorEvent {
    /** Mostrar el diálogo del sistema para conceder permiso de escritura. */
    data class RequestWrite(val intentSender: IntentSender) : TagEditorEvent
    data object RequestLegacyPermission : TagEditorEvent
    data object Finished : TagEditorEvent
}

@HiltViewModel
class TagEditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val library: LibraryRepository,
    private val tags: TagRepository,
    private val playback: PlaybackController,
    private val writeAccess: MediaWriteAccess,
    private val messages: UiMessages,
    private val metadata: com.ferlagod.musika.domain.repository.MetadataRepository,
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {

    private val ids = savedState.toRoute<TagEditorRoute>().trackIds
    private val _state = MutableStateFlow(TagEditorState())
    val state: StateFlow<TagEditorState> = _state.asStateFlow()

    private val _events = Channel<TagEditorEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** Géneros que ya hay en la biblioteca, para sugerirlos. */
    val knownGenres: StateFlow<List<String>> = library.observeGenres()
        .map { list -> list.map { it.name } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Edición pendiente de aplicar y siguiente pista a escribir (Android 10 pide permiso por archivo). */
    private var pendingEdit: TagEdit? = null
    private var nextIndex = 0
    private var written = 0
    private var resumePlayback: Boolean? = null

    init {
        viewModelScope.launch { load() }
    }

    /** Si se sale a mitad de guardado (o con el permiso de Android 10 pendiente), vuelve a sonar. */
    override fun onCleared() {
        resumePlayback?.let { playback.reloadAfterFileEdit(it) }
        resumePlayback = null
    }

    private suspend fun load() {
        val tracks = library.getTracksByIds(ids)
        var readError = false
        val read: List<TrackTags> = tracks.map { track ->
            runCatching { tags.read(track) }.getOrElse { e ->
                Log.w(TAG, "No se pudieron leer las etiquetas de ${track.displayName}", e)
                readError = true
                TrackTags(track.id, track.libraryValues(), hasArtwork = false)
            }
        }
        val fields = TagField.entries.associateWith { field ->
            val distinct = read.map { it.values[field].orEmpty() }.distinct()
            val common = distinct.singleOrNull()
            FieldState(original = common, value = common.orEmpty())
        }
        _state.value = TagEditorState(
            loading = false,
            tracks = tracks,
            fields = fields,
            hasArtwork = read.any { it.hasArtwork },
            artworkMixed = tracks.size > 1 && read.map { it.hasArtwork }.distinct().size > 1,
            readError = readError,
        )
    }

    fun onFieldChange(field: TagField, value: String) {
        val clean = when (field) {
            TagField.TRACK, TagField.DISC -> value.filter(Char::isDigit).take(4)
            TagField.YEAR -> value.filter { it.isDigit() || it == '-' }.take(10)
            else -> value
        }
        _state.update { s -> s.copy(fields = s.fields + (field to s.fields.getValue(field).copy(value = clean))) }
    }

    fun onArtworkPicked(uri: Uri) = viewModelScope.launch {
        val result = withContext(io) { runCatching { loadArtwork(uri) }.getOrNull() } ?: return@launch
        _state.update { it.copy(artwork = result.first, artworkPreview = result.second) }
    }

    private val _lookup = MutableStateFlow<MetadataLookupState>(MetadataLookupState.Idle)
    val lookup: StateFlow<MetadataLookupState> = _lookup.asStateFlow()
    private val _downloadingCover = MutableStateFlow(false)
    val downloadingCover: StateFlow<Boolean> = _downloadingCover.asStateFlow()

    /** Busca con lo que haya escrito ahora en título, artista y álbum. */
    fun lookupMetadata() {
        val s = _state.value
        val title = s.fields[TagField.TITLE]?.value?.trim().orEmpty().ifEmpty { s.tracks.firstOrNull()?.title.orEmpty() }
        if (title.isBlank()) return
        val artist = s.fields[TagField.ARTIST]?.value?.trim()
        val album = s.fields[TagField.ALBUM]?.value?.trim()
        _lookup.value = MetadataLookupState.Loading
        viewModelScope.launch {
            _lookup.value = metadata.search(title, artist, album).fold(
                onSuccess = { MetadataLookupState.Results(it) },
                onFailure = { MetadataLookupState.Error },
            )
        }
    }

    fun closeLookup() {
        _lookup.value = MetadataLookupState.Idle
    }

    /**
     * Rellena el formulario con la propuesta elegida (tras confirmarla el usuario) y, si se pide,
     * descarga su carátula. No se escribe nada en el archivo hasta pulsar Guardar.
     */
    fun applySuggestion(suggestion: com.ferlagod.musika.domain.model.MetadataSuggestion, includeCover: Boolean) {
        _lookup.value = MetadataLookupState.Idle
        _state.update { s ->
            val updates = suggestion.fields.filterKeys { it in s.visibleFields }
            s.copy(fields = s.fields + updates.mapValues { (field, value) -> s.fields.getValue(field).copy(value = value) })
        }
        if (!includeCover) {
            messages.post(R.string.msg_metadata_applied)
            return
        }
        _downloadingCover.value = true
        viewModelScope.launch {
            val bytes = metadata.cover(suggestion).getOrNull()
            val art = bytes?.let { b -> withContext(io) { runCatching { processArtwork { b.inputStream() } }.getOrNull() } }
            _downloadingCover.value = false
            if (art != null) {
                _state.update { it.copy(artwork = art.first, artworkPreview = art.second) }
                messages.post(R.string.msg_metadata_applied)
            } else {
                messages.post(R.string.msg_cover_not_found)
            }
        }
    }

    fun removeArtwork() = _state.update { it.copy(artwork = ArtworkEdit.Remove, artworkPreview = null) }

    fun save() {
        val s = _state.value
        if (s.saving != null || s.loading) return
        val edit = TagEdit(
            fields = s.fields.filter { (field, f) -> f.changed && (field in s.visibleFields) }
                .mapValues { it.value.value.trim() },
            artwork = s.artwork,
        )
        if (edit.isEmpty) {
            messages.post(R.string.msg_no_changes)
            viewModelScope.launch { _events.send(TagEditorEvent.Finished) }
            return
        }
        pendingEdit = edit
        nextIndex = 0
        written = 0
        requestAccessOrWrite()
    }

    /** Respuesta del diálogo de permiso (MediaStore o el permiso clásico). */
    fun onWriteAccessResult(granted: Boolean) {
        if (granted) {
            // Si quedan archivos sin permiso (selecciones de más de un lote), se pide el siguiente
            requestAccessOrWrite()
        } else {
            pendingEdit = null
            messages.post(R.string.msg_tags_no_permission)
        }
    }

    private fun requestAccessOrWrite() {
        val tracks = _state.value.tracks
        viewModelScope.launch {
            when {
                writeAccess.needsLegacyPermission() -> _events.send(TagEditorEvent.RequestLegacyPermission)
                else -> writeAccess.writeRequest(tracks)
                    ?.let { _events.send(TagEditorEvent.RequestWrite(it)) }
                    ?: writeRemaining()
            }
        }
    }

    private suspend fun writeRemaining() {
        val edit = pendingEdit ?: return
        val tracks = _state.value.tracks
        // Si se edita la canción que suena, se suelta el archivo mientras se reescribe
        val currentId = playback.state.value.currentTrackId
        if (resumePlayback == null && tracks.any { it.id == currentId }) {
            resumePlayback = playback.releaseForFileEdit()
        }
        while (nextIndex < tracks.size) {
            val track = tracks[nextIndex]
            _state.update { it.copy(saving = nextIndex to tracks.size) }
            try {
                tags.write(track, edit)
                written++
            } catch (e: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                    // Android 10: se pide permiso para este archivo y se continúa desde aquí
                    _state.update { it.copy(saving = null) }
                    _events.send(TagEditorEvent.RequestWrite(e.userAction.actionIntent.intentSender))
                    return
                }
                Log.w(TAG, "Sin permiso para escribir ${track.displayName}", e)
            } catch (e: Exception) {
                Log.w(TAG, "No se pudieron escribir las etiquetas de ${track.displayName}", e)
            }
            nextIndex++
        }
        finish(tracks)
    }

    private suspend fun finish(tracks: List<LocalTrack>) {
        resumePlayback?.let { playback.reloadAfterFileEdit(it) }
        resumePlayback = null
        pendingEdit = null
        if (_state.value.artwork != ArtworkEdit.Keep) invalidateArtwork(context, tracks.map { it.contentUri })
        library.refresh()
        _state.update { it.copy(saving = null) }
        if (written == tracks.size) {
            messages.post(R.string.msg_tags_saved)
        } else {
            messages.post(R.string.msg_tags_saved_partial, written, tracks.size)
        }
        if (written > 0) _events.send(TagEditorEvent.Finished)
    }

    /** Lee, reduce a 1000 px como máximo y recomprime en JPEG la imagen elegida. */
    private fun loadArtwork(uri: Uri): Pair<ArtworkEdit, ImageBitmap> =
        processArtwork { context.contentResolver.openInputStream(uri) }

    /** [open] se llama dos veces: una para medir la imagen y otra para decodificarla reducida. */
    private fun processArtwork(open: () -> java.io.InputStream?): Pair<ArtworkEdit, ImageBitmap> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_ARTWORK_PX) sample *= 2
        val decoded = open()?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Imagen ilegible")
        val scale = MAX_ARTWORK_PX.toFloat() / max(decoded.width, decoded.height)
        val bitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt(), (decoded.height * scale).toInt(), true)
        } else {
            decoded
        }
        val bytes = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            out.toByteArray()
        }
        return ArtworkEdit.Replace(bytes, "image/jpeg", bitmap.width, bitmap.height) to bitmap.asImageBitmap()
    }

    private fun LocalTrack.libraryValues(): Map<TagField, String> = buildMap {
        put(TagField.TITLE, title)
        put(TagField.ARTIST, artist)
        put(TagField.ALBUM, album)
        albumArtist?.let { put(TagField.ALBUM_ARTIST, it) }
        genre?.let { put(TagField.GENRE, it) }
        year?.let { put(TagField.YEAR, it.toString()) }
        trackNumber?.let { put(TagField.TRACK, it.toString()) }
        discNumber?.let { put(TagField.DISC, it.toString()) }
    }.filterValues { it.isNotBlank() }

    private companion object {
        const val TAG = "TagEditor"
        const val MAX_ARTWORK_PX = 1000
    }
}
