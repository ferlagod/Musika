package com.ferlagod.musika.ui.downloads

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.DownloadStatus
import com.ferlagod.musika.domain.model.DownloadTask
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.repository.DownloadRepository
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.ui.common.EmptyState
import com.ferlagod.musika.ui.common.UiMessages
import com.ferlagod.musika.ui.discover.RemoteArtwork
import com.ferlagod.musika.ui.library.BackTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val downloads: DownloadRepository,
    private val library: LibraryRepository,
    private val playback: PlaybackController,
    private val messages: UiMessages,
) : ViewModel() {
    val tasks: StateFlow<List<DownloadTask>?> =
        downloads.observeDownloads().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun cancel(t: DownloadTask) = viewModelScope.launch { downloads.cancel(t.id) }
    fun retry(t: DownloadTask) = viewModelScope.launch { downloads.retry(t.id) }
    fun remove(t: DownloadTask) = viewModelScope.launch { downloads.remove(t.id) }
    fun clearFinished() = viewModelScope.launch { downloads.clearFinished() }

    /** Reproduce una descarga terminada (a continuación de la canción actual). */
    fun play(t: DownloadTask) = viewModelScope.launch {
        val id = t.outputUri?.substringAfterLast('/')?.toLongOrNull()
        val track = id?.let { library.getTracksByIds(listOf(it)).firstOrNull() }
        if (track == null) {
            messages.post(R.string.msg_download_not_in_library)
            return@launch
        }
        playback.enqueue(listOf(track.id), next = true)
        playback.skipToNext()
        playback.play()
    }
}

@Composable
fun DownloadsScreen(onBack: () -> Unit, vm: DownloadsViewModel = hiltViewModel()) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        BackTopBar(stringResource(R.string.downloads_title), onBack) {
            if (tasks.orEmpty().any { !it.isActive }) {
                IconButton(onClick = vm::clearFinished) { Icon(Icons.Default.ClearAll, stringResource(R.string.downloads_clear)) }
            }
        }
        val list = tasks ?: return@Column
        if (list.isEmpty()) {
            EmptyState(stringResource(R.string.downloads_empty), icon = Icons.Default.Download)
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Text(
                    stringResource(R.string.downloads_folder_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(list, key = { it.id }) { t ->
                DownloadRow(
                    task = t,
                    onClick = { if (t.status == DownloadStatus.COMPLETED) vm.play(t) },
                    onCancel = { vm.cancel(t) },
                    onRetry = { vm.retry(t) },
                    onRemove = { vm.remove(t) },
                )
            }
        }
    }
}

@Composable
private fun DownloadRow(task: DownloadTask, onClick: () -> Unit, onCancel: () -> Unit, onRetry: () -> Unit, onRemove: () -> Unit) {
    val meta = task.metadata
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = task.status == DownloadStatus.COMPLETED, onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RemoteArtwork(meta.artworkUrl, Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(meta.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                meta.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val failed = task.status == DownloadStatus.FAILED
            Text(
                statusText(task),
                style = MaterialTheme.typography.labelSmall,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (task.isActive) {
                val p = task.progress
                if (task.status == DownloadStatus.DOWNLOADING && p != null) {
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
                }
            }
        }
        when (task.status) {
            // Sin botón aquí: el de cancelar ocupaba ese sitio y un toque tardío quitaba la fila.
            // Las terminadas se quitan con «Quitar las terminadas» de la barra superior.
            DownloadStatus.COMPLETED -> Icon(
                Icons.Default.CheckCircle, stringResource(R.string.download_state_done),
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 12.dp),
            )
            DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                if (task.status == DownloadStatus.FAILED) {
                    Icon(Icons.Default.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                }
                IconButton(onClick = onRetry) { Icon(Icons.Default.Refresh, stringResource(R.string.action_retry)) }
                IconButton(onClick = onRemove) { Icon(Icons.Default.Close, stringResource(R.string.downloads_remove)) }
            }
            else -> IconButton(onClick = onCancel) { Icon(Icons.Default.Close, stringResource(R.string.action_cancel)) }
        }
    }
}

@Composable
private fun statusText(task: DownloadTask): String = when (task.status) {
    DownloadStatus.QUEUED -> stringResource(R.string.download_state_queued)
    DownloadStatus.SEARCHING_SOURCE -> stringResource(R.string.download_state_searching)
    DownloadStatus.RESOLVING_METADATA -> stringResource(R.string.download_state_resolving)
    DownloadStatus.DOWNLOADING -> {
        val done = task.bytesDownloaded / 1_048_576f
        val total = task.totalBytes?.let { it / 1_048_576f }
        if (total != null) stringResource(R.string.download_state_progress, done, total) else stringResource(R.string.download_state_downloading)
    }
    DownloadStatus.TAGGING -> stringResource(R.string.download_state_tagging)
    DownloadStatus.SCANNING -> stringResource(R.string.download_state_saving)
    // Con aviso: descargada, pero sin etiquetas (ver DownloadWorker)
    DownloadStatus.COMPLETED -> task.errorMessage ?: stringResource(R.string.download_state_done)
    DownloadStatus.FAILED -> task.errorMessage ?: stringResource(R.string.download_state_failed)
    DownloadStatus.CANCELLED -> stringResource(R.string.download_state_cancelled)
}
