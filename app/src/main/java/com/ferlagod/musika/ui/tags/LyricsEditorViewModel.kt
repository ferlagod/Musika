package com.ferlagod.musika.ui.tags

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.LyricsSaveResult
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.LyricsRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import com.ferlagod.musika.ui.common.UiMessages
import com.ferlagod.musika.ui.navigation.LyricsEditorRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LyricsEditorState(
    val loading: Boolean = true,
    val track: LocalTrack? = null,
    val text: TextFieldValue = TextFieldValue(""),
    val original: String = "",
    val saving: Boolean = false,
) {
    val hasChanges: Boolean get() = text.text != original
}

/** Búsqueda en LRCLIB desde el editor. */
sealed interface OnlineLyricsState {
    data object Idle : OnlineLyricsState
    data object Loading : OnlineLyricsState
    data class Results(val items: List<com.ferlagod.musika.domain.lyrics.LyricsCandidate>) : OnlineLyricsState
    data object Error : OnlineLyricsState
}

sealed interface LyricsEditorEvent {
    data object PickFolder : LyricsEditorEvent
    data object Finished : LyricsEditorEvent
}

@HiltViewModel
class LyricsEditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    library: LibraryRepository,
    private val lyrics: LyricsRepository,
    private val settings: SettingsRepository,
    private val playback: PlaybackController,
    private val messages: UiMessages,
) : ViewModel() {

    private val trackId = savedState.toRoute<LyricsEditorRoute>().trackId
    private val _state = MutableStateFlow(LyricsEditorState())
    val state: StateFlow<LyricsEditorState> = _state.asStateFlow()

    private val _events = Channel<LyricsEditorEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** La canción editada es la que suena: solo entonces tiene sentido «Marcar». */
    val isCurrent: StateFlow<Boolean> = playback.state.map { it.currentTrackId == trackId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val isPlaying: StateFlow<Boolean> = playback.state.map { it.showPause }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun positionUpdates(): Flow<Long> = playback.positionUpdates()

    init {
        viewModelScope.launch {
            val track = library.getTracksByIds(listOf(trackId)).firstOrNull()
            val raw = track?.let { lyrics.rawLyrics(it) }.orEmpty().replace("\r\n", "\n").trimEnd()
            _state.value = LyricsEditorState(loading = false, track = track, text = TextFieldValue(raw), original = raw)
        }
    }

    private val _online = MutableStateFlow<OnlineLyricsState>(OnlineLyricsState.Idle)
    val online: StateFlow<OnlineLyricsState> = _online.asStateFlow()

    /** Texto inicial del buscador: «Título Artista». */
    val defaultQuery: String get() = _state.value.track?.let { "${it.title} ${it.artistNames.first()}" }.orEmpty()

    /** Sin [query], busca por la firma de la pista (título, artista y duración). */
    fun searchOnline(query: String? = null) {
        val track = _state.value.track ?: return
        _online.value = OnlineLyricsState.Loading
        viewModelScope.launch {
            val q = query?.trim()?.takeIf { it.isNotEmpty() && it != defaultQuery }
            _online.value = lyrics.searchOnline(track, q).fold(
                onSuccess = { OnlineLyricsState.Results(it) },
                onFailure = { OnlineLyricsState.Error },
            )
        }
    }

    fun closeOnline() {
        _online.value = OnlineLyricsState.Idle
    }

    /** Pasa la letra elegida al editor; se guarda con el botón de siempre. */
    fun useCandidate(candidate: com.ferlagod.musika.domain.lyrics.LyricsCandidate) {
        val content = candidate.content?.replace("\r\n", "\n")?.trimEnd() ?: return
        _state.value = _state.value.copy(text = TextFieldValue(content, TextRange(0)))
        _online.value = OnlineLyricsState.Idle
        messages.post(R.string.msg_lyrics_loaded)
    }

    fun onTextChange(value: TextFieldValue) {
        _state.value = _state.value.copy(text = value)
    }

    /** Pone la marca de la posición actual al principio de la línea del cursor y baja a la siguiente. */
    fun stamp() {
        val tf = _state.value.text
        val (text, cursor) = LrcStamper.stamp(tf.text, tf.selection.start, playback.currentPositionMs())
        _state.value = _state.value.copy(text = TextFieldValue(text, TextRange(cursor)))
    }

    fun playThis() {
        if (isCurrent.value) {
            playback.togglePlayPause()
        } else {
            playback.enqueue(listOf(trackId), next = true)
            playback.skipToNext()
            playback.play()
        }
    }

    fun rewind() = playback.seekTo((playback.currentPositionMs() - 2_000).coerceAtLeast(0))

    fun save() {
        val s = _state.value
        val track = s.track ?: return
        if (s.saving) return
        if (!s.hasChanges) {
            viewModelScope.launch { _events.send(LyricsEditorEvent.Finished) }
            return
        }
        _state.value = s.copy(saving = true)
        viewModelScope.launch {
            val result = lyrics.saveLyrics(track, s.text.text)
            _state.value = _state.value.copy(saving = false)
            when (result) {
                LyricsSaveResult.SAVED -> {
                    messages.post(R.string.msg_lyrics_saved)
                    _events.send(LyricsEditorEvent.Finished)
                }
                LyricsSaveResult.NEED_FOLDER_ACCESS -> _events.send(LyricsEditorEvent.PickFolder)
                LyricsSaveResult.OUTSIDE_FOLDER -> {
                    messages.post(R.string.msg_lyrics_outside)
                    _events.send(LyricsEditorEvent.PickFolder)
                }
                LyricsSaveResult.FAILED -> messages.post(R.string.msg_lyrics_failed)
            }
        }
    }

    fun onFolderPicked(uri: String) = viewModelScope.launch {
        settings.setLyricsTreeUri(uri)
        save()
    }
}

/** Lógica pura del botón «Marcar» del editor de letras. */
object LrcStamper {
    private val leadingTags = Regex("""^(\s*\[\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?])+\s*""")

    /**
     * Sustituye las marcas de tiempo iniciales de la línea donde está [cursor] por la de
     * [positionMs] y devuelve el texto nuevo y el cursor al principio de la línea siguiente.
     */
    fun stamp(text: String, cursor: Int, positionMs: Long): Pair<String, Int> {
        val c = cursor.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', c - 1) + 1
        val lineEnd = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
        val content = text.substring(lineStart, lineEnd).replace(leadingTags, "")
        val newLine = format(positionMs) + content
        var updated = text.substring(0, lineStart) + newLine + text.substring(lineEnd)
        var nextCursor = lineStart + newLine.length + 1
        if (nextCursor > updated.length) {
            updated += "\n"
            nextCursor = updated.length
        }
        return updated to nextCursor
    }

    fun format(ms: Long): String {
        val cs = ms.coerceAtLeast(0) / 10
        return "[%02d:%02d.%02d]".format(java.util.Locale.ROOT, cs / 6000, (cs / 100) % 60, cs % 100)
    }
}
