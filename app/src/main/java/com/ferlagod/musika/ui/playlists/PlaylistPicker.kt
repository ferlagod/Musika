package com.ferlagod.musika.ui.playlists

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.Playlist
import com.ferlagod.musika.domain.repository.PlaylistRepository
import com.ferlagod.musika.ui.common.ActionSheet
import com.ferlagod.musika.ui.common.MosaicArtwork
import com.ferlagod.musika.ui.common.UiMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Añade canciones a listas desde cualquier pantalla (menú de pista, reproductor, selección...). */
@HiltViewModel
class PlaylistPickerViewModel @Inject constructor(
    private val repository: PlaylistRepository,
    private val messages: UiMessages,
) : ViewModel() {
    val playlists: StateFlow<List<Playlist>> =
        repository.observePlaylists().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addTo(playlist: Playlist, trackIds: List<Long>) = viewModelScope.launch {
        val added = repository.addTracks(playlist.id, trackIds)
        if (added > 0) messages.post(R.string.msg_added_to_playlist, added, playlist.name)
        else messages.post(R.string.msg_already_in_playlist, playlist.name)
    }

    fun createWith(name: String, trackIds: List<Long>) = viewModelScope.launch {
        val id = repository.create(name, trackIds)
        // El nombre final puede llevar «(2)» si ya existía
        val finalName = repository.observePlaylists().first().firstOrNull { it.id == id }?.name ?: name
        messages.post(R.string.msg_added_to_playlist, trackIds.distinct().size, finalName)
    }
}

/** Abre la hoja «Añadir a una lista» para unas canciones. */
@Stable
class PlaylistPickerController {
    var pending: List<Long>? by mutableStateOf(null)
        private set

    fun open(trackIds: List<Long>) {
        if (trackIds.isNotEmpty()) pending = trackIds
    }

    fun dismiss() { pending = null }
}

/** `null` fuera de [PlaylistPickerHost] (vistas previas, pantallas sueltas): la acción no se muestra. */
val LocalPlaylistPicker = staticCompositionLocalOf<PlaylistPickerController?> { null }

/** Ofrece [LocalPlaylistPicker] a todo [content] y muestra la hoja cuando alguien la pide. */
@Composable
fun PlaylistPickerHost(content: @Composable () -> Unit) {
    val controller = remember { PlaylistPickerController() }
    CompositionLocalProvider(LocalPlaylistPicker provides controller) {
        content()
        controller.pending?.let { ids ->
            val vm: PlaylistPickerViewModel = hiltViewModel()
            AddToPlaylistSheet(
                vm = vm,
                trackIds = ids,
                onDismiss = controller::dismiss,
            )
        }
    }
}

@Composable
private fun AddToPlaylistSheet(vm: PlaylistPickerViewModel, trackIds: List<Long>, onDismiss: () -> Unit) {
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    ActionSheet(
        onDismiss = onDismiss,
        header = {
            Column {
                Text(stringResource(R.string.add_to_playlist_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    pluralStringResource(R.plurals.songs_count, trackIds.size, trackIds.size),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    ) {
        PlaylistPickRow(
            title = stringResource(R.string.add_to_playlist_new),
            subtitle = null,
            cover = {
                Box(
                    Modifier.size(52.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
            },
            onClick = { creating = true },
        )
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(playlists, key = { it.id }) { p ->
                PlaylistPickRow(
                    title = p.name,
                    subtitle = pluralStringResource(R.plurals.songs_count, p.tracks.size, p.tracks.size),
                    cover = { PlaylistThumb(p, Modifier.size(52.dp)) },
                    onClick = { vm.addTo(p, trackIds); onDismiss() },
                )
            }
        }
    }
    if (creating) {
        PlaylistNameDialog(
            title = stringResource(R.string.add_to_playlist_new),
            initial = "",
            confirmLabel = stringResource(R.string.action_create),
            onConfirm = { name -> vm.createWith(name, trackIds); creating = false; onDismiss() },
            onDismiss = { creating = false },
        )
    }
}

@Composable
private fun PlaylistPickRow(title: String, subtitle: String?, cover: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cover()
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Miniatura de una lista: mosaico de sus carátulas o, vacía, un icono. */
@Composable
fun PlaylistThumb(p: Playlist, modifier: Modifier = Modifier) {
    val uris = remember(p.tracks) { p.tracks.distinctBy { it.albumKey }.take(4).map { it.contentUri } }
    if (uris.isEmpty()) {
        Box(
            modifier.clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.LibraryAdd, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    } else {
        MosaicArtwork(uris, modifier, MaterialTheme.shapes.small)
    }
}

/** Diálogo para nombrar una lista (crear o renombrar). */
@Composable
fun PlaylistNameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    val fallback = stringResource(R.string.playlist_default_name)
    val confirm = { onConfirm(value.text.trim().ifEmpty { fallback }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it.copy(text = it.text.replace('\n', ' ')) },
                label = { Text(stringResource(R.string.playlist_name_label)) },
                placeholder = { Text(fallback) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { confirm() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = confirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}
