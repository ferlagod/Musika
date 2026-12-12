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
    playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {
    private val route = savedStateHandle.toRoute<FolderRoute>()

    val state: StateFlow<FolderUiState?> = combine(library.observeFolderTree(), library.observeTracks()) { roots, tracks ->
        val node: MusicFolder? = when {
            route.volume != null -> roots.firstOrNull { it.volumeName == route.volume }?.let { find(it, route.path) }
            roots.size == 1 -> roots.single() // un solo volumen: se entra directamente
            else -> null
        }
        if (node == null) {
            return@combine FolderUiState(null, roots, emptyList(), emptyList())
        }
        val inVolume = tracks.filter { it.volumeName == node.volumeName }
        val here = inVolume.filter { it.folderPath == node.path }.sortedWith(fileOrder)
        val all = inVolume.filter { node.path.isEmpty() || it.folderPath == node.path || it.folderPath.startsWith(node.path + "/") }
            .sortedWith(compareBy<LocalTrack, String>(String.CASE_INSENSITIVE_ORDER) { it.folderPath }.then(fileOrder))
        FolderUiState(node, node.subfolders, here, all)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val currentTrackId = playback.state.map { it.currentTrackId }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun find(node: MusicFolder, path: String): MusicFolder? {
        if (node.path == path) return node
        return node.subfolders.firstOrNull { path == it.path || path.startsWith(it.path + "/") }?.let { find(it, path) }
    }

    private companion object {
        val fileOrder = LibraryGrouping.fileOrder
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
    val s = state
    Column(Modifier.fillMaxSize()) {
        if (onBack != null && s?.folder != null) {
            com.ferlagod.musika.ui.library.BackTopBar(s.folder.name, onBack)
        } else {
            TopAppBar(title = { Text(s?.folder?.name ?: stringResource(R.string.tab_folders)) })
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
            items(s.subfolders, key = { "${it.volumeName}:${it.path}" }, contentType = { "folder" }) { sub ->
                FolderRow(
                    folder = sub,
                    isVolume = s.folder == null,
                    onClick = { onOpenFolder(sub.volumeName, sub.path) },
                )
            }
            itemsIndexed(s.tracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
                TrackRow(
                    track, onClick = { vm.play(s.tracks, index) }, menu = menu,
                    isCurrent = track.id == current, subtitle = track.artist,
                )
            }
        }
    }
}

@Composable
private fun FolderRow(folder: MusicFolder, isVolume: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                pluralStringResource(R.plurals.songs_count, folder.totalTrackCount, folder.totalTrackCount) +
                    if (folder.subfolders.isNotEmpty()) " · " + pluralStringResource(R.plurals.folders_count, folder.subfolders.size, folder.subfolders.size) else "",
            )
        },
        leadingContent = {
            Icon(
                when {
                    !isVolume -> Icons.Default.Folder
                    folder.volumeName == "external_primary" -> Icons.Default.PhoneAndroid
                    else -> Icons.Default.SdStorage
                },
                null, tint = MaterialTheme.colorScheme.primary,
            )
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}
