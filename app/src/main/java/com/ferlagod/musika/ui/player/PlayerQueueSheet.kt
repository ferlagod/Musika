package com.ferlagod.musika.ui.player

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.res.pluralStringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ferlagod.musika.ui.common.ShimmerTrackList
import com.ferlagod.musika.ui.common.TrackMenu
import com.ferlagod.musika.ui.common.formatTotal
import com.ferlagod.musika.ui.queues.ActiveQueueViewModel
import com.ferlagod.musika.ui.queues.QueueTrackList
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R

/**
 * Cola activa dentro del reproductor, sin recogerlo: reordenable arrastrando el asa y con acceso a
 * todas las colas.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QueueSheet(
    onDismiss: () -> Unit,
    onOpenAllQueues: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (String) -> Unit,
    onEditTags: (Long) -> Unit,
    onEditLyrics: (Long) -> Unit,
    vm: ActiveQueueViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val liked by vm.likedIds.collectAsStateWithLifecycle()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.queue_sheet_title), style = MaterialTheme.typography.titleLarge)
                state?.let { s ->
                    Text(
                        s.queue.name + " · " + pluralStringResource(R.plurals.songs_count, s.tracks.size, s.tracks.size) +
                            " · " + formatTotal(s.totalDurationMs),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            TextButton(onClick = onOpenAllQueues) { Text(stringResource(R.string.action_all_queues)) }
        }
        val s = state
        if (s == null) {
            ShimmerTrackList(rows = 6)
        } else {
            QueueTrackList(
                s, vm,
                menu = TrackMenu(
                    onToggleLike = { vm.toggleLike(it) },
                    isLiked = { it.id in liked },
                    onPlayNext = { vm.playNext(listOf(it)) },
                    onAddToQueue = { vm.addToQueue(listOf(it)) },
                    onGoToAlbum = { onOpenAlbum(it.albumKey) },
                    onGoToArtist = { onOpenArtist(it.artistNames.first()) },
                    onEditTags = { onEditTags(it.id) },
                    onEditLyrics = { onEditLyrics(it.id) },
                ),
                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f),
                contentPadding = PaddingValues(bottom = 24.dp),
            )
        }
    }
}
