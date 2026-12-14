package com.ferlagod.musika.ui.queues

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.PlaybackQueue
import com.ferlagod.musika.ui.common.Artwork
import com.ferlagod.musika.ui.common.ActionSheet
import com.ferlagod.musika.ui.common.ActionSheetHeader
import com.ferlagod.musika.ui.common.LocalPlaybackActive
import com.ferlagod.musika.ui.common.PlayingBars
import com.ferlagod.musika.ui.common.SheetAction
import com.ferlagod.musika.ui.common.ShimmerTrackList
import com.ferlagod.musika.ui.theme.tabular
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import com.ferlagod.musika.ui.common.EmptyState
import com.ferlagod.musika.ui.common.TrackMenu
import com.ferlagod.musika.ui.common.TrackRow
import com.ferlagod.musika.ui.common.formatDuration
import com.ferlagod.musika.ui.common.formatTotal
import com.ferlagod.musika.ui.library.BackTopBar
import com.ferlagod.musika.ui.library.LibraryNav
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueuesScreen(
    onOpenQueue: (Long) -> Unit,
    onSearch: () -> Unit = {},
    onSettings: () -> Unit = {},
    vm: QueuesViewModel = hiltViewModel(),
) {
    val cards by vm.cards.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf<PlaybackQueue?>(null) }
    var deleting by remember { mutableStateOf<PlaybackQueue?>(null) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.tab_queues), fontWeight = FontWeight.Bold) },
            actions = {
                IconButton(onClick = onSearch) { Icon(Icons.Default.Search, stringResource(R.string.search_title)) }
                IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, stringResource(R.string.settings_title)) }
            },
        )
        val list = cards ?: return@Column ShimmerTrackList(rows = 4)
        if (list.isEmpty()) return@Column EmptyState(stringResource(R.string.queues_empty), icon = Icons.AutoMirrored.Filled.QueueMusic)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.queues_count, list.size, PlaybackQueue.MAX_QUEUES),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(list, key = { it.resolved.queue.id }) { card ->
                QueueCard(
                    card,
                    onClick = { vm.activate(card.resolved.queue.id) },
                    onOpen = { onOpenQueue(card.resolved.queue.id) },
                    onRename = { renaming = card.resolved.queue },
                    onDelete = { deleting = card.resolved.queue },
                )
            }
        }
    }

    renaming?.let { q ->
        var name by remember(q.id) { mutableStateOf(q.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.action_rename)) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.queue_name)) }) },
            confirmButton = { TextButton(onClick = { vm.rename(q.id, name); renaming = null }) { Text(stringResource(R.string.action_save)) } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    deleting?.let { q ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.queue_delete_title, q.name)) },
            text = { Text(stringResource(R.string.queue_delete_text)) },
            confirmButton = { TextButton(onClick = { vm.delete(q.id); deleting = null }) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun QueueCard(
    card: QueueCardState,
    onClick: () -> Unit,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val q = card.resolved.queue
    val tracks = card.resolved.tracks
    var menu by remember { mutableStateOf(false) }
    // La activa se distingue con borde y etiqueta, sin teñir toda la tarjeta
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (card.isActive) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = if (card.isActive) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                Artwork(card.currentTrack?.contentUri, Modifier.size(64.dp), MaterialTheme.shapes.small)
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopStart).padding(2.dp).size(22.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("${q.slot + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        q.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                    if (card.isActive) {
                        Spacer(Modifier.width(8.dp))
                        Row(
                            Modifier
                                .background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.extraSmall)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlayingBars(LocalPlaybackActive.current, MaterialTheme.colorScheme.onPrimary, Modifier.size(10.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                stringResource(R.string.queue_badge_playing), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                card.currentTrack?.let {
                    Text("${it.title} — ${it.artist}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    pluralStringResource(R.plurals.songs_count, tracks.size, tracks.size) +
                        (if (tracks.isNotEmpty()) " · ${card.currentIndex + 1}/${tracks.size} · ${formatDuration(card.positionMs)}" else "") +
                        (if (card.resolved.missingCount > 0) " · " + stringResource(R.string.queue_missing, card.resolved.missingCount) else ""),
                    style = MaterialTheme.typography.bodySmall.tabular,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                // Progreso dentro de la canción actual
                val duration = card.currentTrack?.durationMs ?: 0L
                if (card.isActive && duration > 0) {
                    val progress = (card.positionMs.toFloat() / duration).coerceIn(0f, 1f)
                    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                    val fill = MaterialTheme.colorScheme.primary
                    Box(
                        Modifier.padding(top = 8.dp).fillMaxWidth().height(3.dp).drawBehind {
                            val r = CornerRadius(size.height / 2)
                            drawRoundRect(track, cornerRadius = r)
                            drawRoundRect(fill, size = size.copy(width = size.width * progress), cornerRadius = r)
                        },
                    )
                }
            }
            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.action_more)) }
        }
    }
    if (menu) {
        ActionSheet(
            onDismiss = { menu = false },
            header = {
                ActionSheetHeader(
                    card.currentTrack?.contentUri, q.name,
                    pluralStringResource(R.plurals.songs_count, tracks.size, tracks.size),
                )
            },
        ) {
            if (!card.isActive) {
                SheetAction(Icons.Default.PlayArrow, stringResource(R.string.action_resume_queue), onClick = { menu = false; onClick() })
            }
            SheetAction(Icons.AutoMirrored.Filled.QueueMusic, stringResource(R.string.action_view_songs), onClick = { menu = false; onOpen() })
            SheetAction(Icons.Default.Edit, stringResource(R.string.action_rename), onClick = { menu = false; onRename() })
            SheetAction(Icons.Default.Delete, stringResource(R.string.action_delete), onClick = { menu = false; onDelete() })
        }
    }
}

/** Una entrada de la lista con clave única aunque la misma canción esté repetida. */
private data class QueueEntry(val key: String, val track: LocalTrack)

@Composable
fun QueueDetailScreen(nav: LibraryNav, onBack: () -> Unit, vm: QueueDetailViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val s = state
    Column(Modifier.fillMaxSize()) {
        BackTopBar(s?.queue?.name.orEmpty(), onBack) {
            if (s != null && !s.isActive) {
                IconButton(onClick = vm::activate) { Icon(Icons.Default.PlayArrow, stringResource(R.string.action_activate_queue)) }
            }
        }
        if (s == null) return@Column
        if (s.tracks.isEmpty()) return@Column EmptyState(stringResource(R.string.queue_detail_empty))

        Text(
            pluralStringResource(R.plurals.songs_count, s.tracks.size, s.tracks.size) + " · " + formatTotal(s.totalDurationMs) +
                if (s.isActive) " · " + stringResource(R.string.queue_playing_now) else "",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        if (!s.isActive) {
            FilledTonalButton(onClick = vm::activate, modifier = Modifier.padding(horizontal = 16.dp)) {
                Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_resume_queue))
            }
        }

        val liked by vm.likedIds.collectAsStateWithLifecycle()
        QueueTrackList(
            s, vm,
            menu = TrackMenu(
                onToggleLike = { vm.toggleLike(it) },
                isLiked = { it.id in liked },
                onPlayNext = { vm.playNext(listOf(it)) },
                onAddToQueue = { vm.addToQueue(listOf(it)) },
                onGoToAlbum = { nav.toAlbum(it.albumKey) },
                onGoToArtist = { nav.toArtist(it.artistNames.first()) },
                onEditTags = { nav.toEditTags(listOf(it.id)) },
                onEditLyrics = { nav.toEditLyrics(it.id) },
            ),
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Pistas de una cola, reordenables arrastrando el asa y con la actual destacada. Se usa en el detalle
 * de una cola y en la hoja «Cola» del reproductor.
 */
@Composable
fun QueueTrackList(
    s: QueueDetailState,
    vm: QueueTracksViewModel,
    menu: TrackMenu,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(bottom = 16.dp),
) {
    // Copia local para que el arrastre sea fluido; se rehace cuando cambia la cola guardada
    var entries by remember(s.tracks) {
        mutableStateOf(s.tracks.mapIndexed { i, t -> QueueEntry("$i-${t.id}", t) })
    }
    var dragFrom by remember { mutableStateOf(-1) }
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        entries = entries.toMutableList().apply { add(to.index, removeAt(from.index)) }
    }
    LaunchedEffect(s.queue.id, s.isActive) {
        if (s.currentIndex in entries.indices) listState.scrollToItem((s.currentIndex - 2).coerceAtLeast(0))
    }
    LazyColumn(state = listState, modifier = modifier, contentPadding = contentPadding) {
        itemsIndexed(entries, key = { _, e -> e.key }) { index, entry ->
            ReorderableItem(reorder, key = entry.key) { dragging ->
                Surface(
                    color = androidx.compose.ui.graphics.Color.Transparent,
                    tonalElevation = if (dragging) 6.dp else 0.dp,
                    shadowElevation = if (dragging) 6.dp else 0.dp,
                ) {
                    TrackRow(
                        entry.track,
                        onClick = { vm.playAt(index) },
                        menu = menu.copy(onRemove = { vm.remove(index) }),
                        isCurrent = index == s.currentIndex,
                        trailing = {
                            IconButton(
                                onClick = {},
                                modifier = Modifier.draggableHandle(
                                    onDragStarted = {
                                        dragFrom = index
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDragStopped = {
                                        val to = entries.indexOf(entry)
                                        if (dragFrom >= 0 && to >= 0) vm.move(dragFrom, to)
                                        dragFrom = -1
                                    },
                                ),
                            ) { Icon(Icons.Default.DragHandle, stringResource(R.string.action_reorder)) }
                        },
                    )
                }
            }
        }
    }
}
