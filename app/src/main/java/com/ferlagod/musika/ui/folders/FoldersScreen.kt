package com.ferlagod.musika.ui.folders

import androidx.compose.foundation.clickable
import com.ferlagod.musika.data.local.mediastore.LibraryGrouping
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.MusicFolder
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.ui.common.EmptyState
import com.ferlagod.musika.ui.common.PlayButtonsRow
import com.ferlagod.musika.ui.common.TrackActions
import com.ferlagod.musika.ui.common.TrackListViewModel
import com.ferlagod.musika.ui.common.TrackRow
import com.ferlagod.musika.ui.library.LibraryNav
import com.ferlagod.musika.ui.library.trackMenu
import com.ferlagod.musika.ui.navigation.FolderRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.ferlagod.musika.domain.model.FolderSort
import com.ferlagod.musika.domain.repository.SettingsRepository
import com.ferlagod.musika.domain.usecase.LibrarySorting
import com.ferlagod.musika.ui.common.SelectionBar
import com.ferlagod.musika.ui.common.SelectionCheck
import com.ferlagod.musika.ui.common.SortOptions
import com.ferlagod.musika.ui.common.SortSelector
import com.ferlagod.musika.ui.common.rememberSelection
import com.ferlagod.musika.ui.common.trackBatchActions
import com.ferlagod.musika.ui.playlists.LocalPlaylistPicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

data class FolderUiState(
    /** `null` en la raíz con varios volúmenes. */
    val folder: MusicFolder?,
    val subfolders: List<MusicFolder>,
    val tracks: List<LocalTrack>,
    /** Pistas de esta carpeta y todas sus subcarpetas, para «Reproducir todo». */
    val allTracks: List<LocalTrack>,
)

@HiltViewModel
class FoldersViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    library: LibraryRepository,
    private val settings: SettingsRepository,
    playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {
    private val route = savedStateHandle.toRoute<FolderRoute>()

    val sort: StateFlow<FolderSort> = settings.settings.map { it.sort.folders }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FolderSort.NAME)

    fun setSort(s: FolderSort) = viewModelScope.launch { settings.updateSort { it.copy(folders = s) } }

    val state: StateFlow<FolderUiState?> = combine(library.observeFolderTree(), library.observeTracks(), sort) { roots, tracks, sort ->
        val node: MusicFolder? = when {
            route.volume != null -> roots.firstOrNull { it.volumeName == route.volume }?.let { find(it, route.path) }
            roots.size == 1 -> roots.single() // un solo volumen: se entra directamente
            else -> null
        }
        if (node == null) {
            return@combine FolderUiState(null, roots, emptyList(), emptyList())
        }
        val subfolders = LibrarySorting.folders(node.subfolders, sort)
        val inVolume = tracks.filter { it.volumeName == node.volumeName }
        val here = inVolume.filter { it.folderPath == node.path }.sortedWith(fileOrder)
        val all = inVolume.filter { node.path.isEmpty() || it.folderPath == node.path || it.folderPath.startsWith(node.path + "/") }
            .sortedWith(compareBy<LocalTrack, String>(String.CASE_INSENSITIVE_ORDER) { it.folderPath }.then(fileOrder))
        FolderUiState(node, subfolders, here, all)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val currentTrackId = playback.state.map { it.currentTrackId }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Pistas de las subcarpetas elegidas (con las suyas) y de las canciones sueltas elegidas. */
    fun tracksFor(s: FolderUiState, keys: Set<String>): List<LocalTrack> {
        val folders = s.subfolders.filter { folderKey(it) in keys }
        val fromFolders = s.allTracks.filter { t ->
            folders.any { f -> t.volumeName == f.volumeName && (t.folderPath == f.path || t.folderPath.startsWith(f.path + "/")) }
        }
        val loose = s.tracks.filter { trackKey(it) in keys }
        return (fromFolders + loose).distinctBy { it.id }
    }

    private fun find(node: MusicFolder, path: String): MusicFolder? {
        if (node.path == path) return node
        return node.subfolders.firstOrNull { path == it.path || path.startsWith(it.path + "/") }?.let { find(it, path) }
    }

    companion object {
        private val fileOrder = LibraryGrouping.fileOrder
        fun folderKey(f: MusicFolder) = "f:${f.volumeName}:${f.path}"
        fun trackKey(t: LocalTrack) = "t:${t.id}"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldersScreen(
    nav: LibraryNav,
    onOpenFolder: (volume: String, path: String) -> Unit,
    onBack: (() -> Unit)?,
    vm: FoldersViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val current by vm.currentTrackId.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val picker = LocalPlaylistPicker.current
    val selection = rememberSelection<String>()
    val s = state
    LaunchedEffect(s) {
        s?.let { st -> selection.retain((st.subfolders.map(FoldersViewModel::folderKey) + st.tracks.map(FoldersViewModel::trackKey)).toHashSet()) }
    }
    Column(Modifier.fillMaxSize()) {
        when {
            selection.active && s != null -> SelectionBar(
                count = selection.count,
                onClose = selection::clear,
                onSelectAll = { selection.selectAll(s.subfolders.map(FoldersViewModel::folderKey) + s.tracks.map(FoldersViewModel::trackKey)) },
                actions = trackBatchActions(vm, { vm.tracksFor(s, selection.selected) }, nav.toEditTags, selection::clear),
            )
            onBack != null && s?.folder != null -> com.ferlagod.musika.ui.library.BackTopBar(s.folder.name, onBack) {
                if (picker != null && s.allTracks.isNotEmpty()) {
                    IconButton(onClick = { picker.open(s.allTracks.map { it.id }) }) {
                        Icon(Icons.Default.LibraryAdd, stringResource(R.string.action_add_to_playlist))
                    }
                }
            }
            else -> TopAppBar(
                title = { Text(s?.folder?.name ?: stringResource(R.string.tab_folders), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) },
                actions = {
                    IconButton(onClick = nav.toSearch) { Icon(Icons.Default.Search, stringResource(R.string.search_title)) }
                    IconButton(onClick = nav.toSettings) { Icon(Icons.Default.Settings, stringResource(R.string.settings_title)) }
                },
            )
        }
        if (s == null) return@Column
        if (s.subfolders.isEmpty() && s.tracks.isEmpty()) return@Column EmptyState(stringResource(R.string.library_empty), icon = Icons.Default.Folder)

        val menu = trackMenu(vm, nav, s.tracks)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            s.folder?.let { folder ->
                if (folder.path.isNotEmpty()) item {
                    Text(
                        "/" + folder.path, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                if (s.allTracks.isNotEmpty()) item {
                    PlayButtonsRow(
                        onPlay = { vm.play(s.allTracks) },
                        onShuffle = { vm.shuffle(s.allTracks) },
                        onNewQueue = { vm.playInNewQueue(s.allTracks) },
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
            if (s.subfolders.size > 1) item(key = "sort") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.End,
                ) { SortSelector(SortOptions.folders, sort, vm::setSort) }
            }
            items(s.subfolders, key = { "${it.volumeName}:${it.path}" }, contentType = { "folder" }) { sub ->
                val key = FoldersViewModel.folderKey(sub)
                FolderRow(
                    folder = sub,
                    isVolume = s.folder == null,
                    selected = selection.isSelected(key),
                    selectionMode = selection.active,
                    onClick = { if (selection.active) selection.toggle(key) else onOpenFolder(sub.volumeName, sub.path) },
                    // Los volúmenes enteros no se seleccionan: sería toda la biblioteca
                    onLongClick = if (s.folder == null) null else ({ selection.toggle(key) }),
                )
            }
            itemsIndexed(s.tracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
                val key = FoldersViewModel.trackKey(track)
                TrackRow(
                    track,
                    onClick = { if (selection.active) selection.toggle(key) else vm.play(s.tracks, index) },
                    menu = menu,
                    isCurrent = track.id == current, subtitle = track.artist,
                    selected = selection.isSelected(key),
                    selectionMode = selection.active,
                    onLongClick = { selection.toggle(key) },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderRow(
    folder: MusicFolder,
    isVolume: Boolean,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val haptic = LocalHapticFeedback.current
    ListItem(
        headlineContent = { Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                pluralStringResource(R.plurals.songs_count, folder.totalTrackCount, folder.totalTrackCount) +
                    if (folder.subfolders.isNotEmpty()) " · " + pluralStringResource(R.plurals.folders_count, folder.subfolders.size, folder.subfolders.size) else "",
            )
        },
        leadingContent = {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    when {
                        !isVolume -> Icons.Default.Folder
                        folder.volumeName == "external_primary" -> Icons.Default.PhoneAndroid
                        else -> Icons.Default.SdStorage
                    },
                    null, tint = MaterialTheme.colorScheme.primary,
                )
                if (selectionMode && !isVolume) SelectionCheck(selected, Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp).size(18.dp))
            }
        },
        colors = ListItemDefaults.colors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
        ),
        modifier = Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick?.let { long -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); long() } },
        ),
    )
}
