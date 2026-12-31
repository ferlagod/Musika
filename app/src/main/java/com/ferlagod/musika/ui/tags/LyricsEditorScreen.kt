package com.ferlagod.musika.ui.tags

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R
import com.ferlagod.musika.ui.common.ShimmerLines
import com.ferlagod.musika.ui.common.formatDuration
import com.ferlagod.musika.ui.common.rememberFolderPicker
import com.ferlagod.musika.ui.library.BackTopBar

@Composable
fun LyricsEditorScreen(onBack: () -> Unit, vm: LyricsEditorViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val isCurrent by vm.isCurrent.collectAsStateWithLifecycle()
    val isPlaying by vm.isPlaying.collectAsStateWithLifecycle()
    val position by vm.positionUpdates().collectAsStateWithLifecycle(0L)
    val online by vm.online.collectAsStateWithLifecycle()
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var askFolder by remember { mutableStateOf(false) }
    val pickFolder = rememberFolderPicker(onPicked = vm::onFolderPicked)

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                LyricsEditorEvent.PickFolder -> askFolder = true
                LyricsEditorEvent.Finished -> onBack()
            }
        }
    }

    val tryBack = { if (state.hasChanges) confirmDiscard = true else onBack() }
    BackHandler(enabled = state.hasChanges, onBack = tryBack)

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))) {
        BackTopBar(title = state.track?.title ?: stringResource(R.string.lyrics_editor_title), onBack = tryBack) {
            IconButton(onClick = { vm.searchOnline() }, enabled = !state.loading && state.track != null) {
                Icon(Icons.Default.CloudDownload, stringResource(R.string.lyrics_online_title))
            }
            IconButton(onClick = vm::save, enabled = !state.loading && !state.saving) {
                Icon(Icons.Default.Check, stringResource(R.string.action_save))
            }
        }
        if (state.loading) {
            ShimmerLines(Modifier.fillMaxSize(), lines = 10)
            return@Column
        }
        Text(
            stringResource(R.string.lyrics_editor_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        OutlinedTextField(
            value = state.text,
            onValueChange = vm::onTextChange,
            placeholder = { Text(stringResource(R.string.lyrics_editor_placeholder)) },
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp),
        )
        // Barra de sincronización
        Surface(tonalElevation = 3.dp) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isCurrent) {
                    FilledTonalIconButton(onClick = vm::playThis) {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            stringResource(if (isPlaying) R.string.action_pause else R.string.action_play),
                        )
                    }
                    IconButton(onClick = vm::rewind) { Icon(Icons.Default.Replay, stringResource(R.string.action_back_2s)) }
                    Text(
                        formatDuration(position),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = vm::stamp) {
                        Icon(Icons.Default.Timer, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_stamp))
                    }
                } else {
                    Button(onClick = vm::playThis, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_play_this), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    if (online != OnlineLyricsState.Idle) {
        OnlineLyricsSheet(
            state = online,
            initialQuery = vm.defaultQuery,
            onSearch = vm::searchOnline,
            onPick = vm::useCandidate,
            onDismiss = vm::closeOnline,
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.tags_discard_title)) },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onBack() }) { Text(stringResource(R.string.action_discard)) } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (askFolder) {
        AlertDialog(
            onDismissRequest = { askFolder = false },
            text = { Text(stringResource(R.string.lyrics_need_folder_write)) },
            confirmButton = { TextButton(onClick = { askFolder = false; pickFolder() }) { Text(stringResource(R.string.action_pick_music_folder)) } },
            dismissButton = { TextButton(onClick = { askFolder = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
