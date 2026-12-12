package com.ferlagod.musika.ui.importer

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ferlagod.musika.R
import com.ferlagod.musika.data.importer.ImportPreview
import com.ferlagod.musika.data.importer.ImportTarget
import com.ferlagod.musika.data.importer.M3uImporter
import com.ferlagod.musika.ui.common.PillChip
import com.ferlagod.musika.ui.common.UiMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ImportState {
    data object Idle : ImportState
    data object Working : ImportState
    data class Review(val previews: List<ImportPreview>) : ImportState
}

@HiltViewModel
class MusicoletImportViewModel @Inject constructor(
    private val importer: M3uImporter,
    private val messages: UiMessages,
) : ViewModel() {
    private val _state = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = _state

    fun pick(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _state.value = ImportState.Working
        viewModelScope.launch { _state.value = ImportState.Review(importer.preview(uris)) }
    }

    fun setTarget(index: Int, target: ImportTarget) {
        val s = _state.value as? ImportState.Review ?: return
        _state.value = s.copy(previews = s.previews.mapIndexed { i, p -> if (i == index) p.copy(target = target) else p })
    }

    fun confirm() {
        val s = _state.value as? ImportState.Review ?: return
        _state.value = ImportState.Working
        viewModelScope.launch {
            val r = importer.apply(s.previews)
            _state.value = ImportState.Idle
            messages.post(R.string.import_done, r.liked, r.playlists, r.queues)
            if (r.queuesRejected > 0) messages.post(R.string.import_queue_limit, r.queuesRejected)
        }
    }

    fun cancel() { _state.value = ImportState.Idle }
}

/** Tarjeta «Importar de Musicolet» de la pestaña Listas; abre el selector de archivos y la revisión. */
@Composable
fun MusicoletImportCard(modifier: Modifier = Modifier, vm: MusicoletImportViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    // Android etiqueta las M3U de formas distintas según el gestor de archivos: se aceptan todas.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.pick(it) }
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.import_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.import_help), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(
                onClick = { picker.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/x-mpegurl", "application/vnd.apple.mpegurl", "*/*")) },
                enabled = state !is ImportState.Working,
            ) {
                if (state is ImportState.Working) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.FileOpen, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.import_pick))
            }
        }
    }
    (state as? ImportState.Review)?.let { ReviewDialog(it.previews, vm) }
}

@Composable
private fun ReviewDialog(previews: List<ImportPreview>, vm: MusicoletImportViewModel) {
    val anything = previews.any { !it.error && it.matched > 0 }
    AlertDialog(
        onDismissRequest = vm::cancel,
        title = { Text(stringResource(R.string.import_review_title)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(previews) { i, p ->
                    if (i > 0) HorizontalDivider(Modifier.padding(bottom = 12.dp))
                    PreviewItem(p) { vm.setTarget(i, it) }
                }
            }
        },
        confirmButton = { TextButton(onClick = vm::confirm, enabled = anything) { Text(stringResource(R.string.import_confirm)) } },
        dismissButton = { TextButton(onClick = vm::cancel) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun PreviewItem(p: ImportPreview, onTarget: (ImportTarget) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(p.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val summary = when {
            p.error -> stringResource(R.string.import_read_error)
            p.total == 0 -> stringResource(R.string.import_empty_file)
            else -> pluralStringResource(R.plurals.import_found, p.total, p.matched, p.total)
        }
        Text(
            summary, style = MaterialTheme.typography.bodySmall,
            color = if (p.error || p.matched == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (p.unmatchedSample.isNotEmpty() && p.matched < p.total) {
            Text(
                stringResource(R.string.import_missing_example, p.unmatchedSample.joinToString(", ")),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        if (!p.error && p.matched > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                PillChip(stringResource(R.string.import_to_likes), p.target == ImportTarget.LIKES, { onTarget(ImportTarget.LIKES) })
                PillChip(stringResource(R.string.import_to_playlist), p.target == ImportTarget.PLAYLIST, { onTarget(ImportTarget.PLAYLIST) })
                PillChip(stringResource(R.string.import_to_queue), p.target == ImportTarget.QUEUE, { onTarget(ImportTarget.QUEUE) })
            }
        }
    }
}
