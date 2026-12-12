package com.ferlagod.musika.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R
import com.ferlagod.musika.ui.common.AlbumCard
import com.ferlagod.musika.ui.common.Artwork
import com.ferlagod.musika.ui.common.EmptyState
import com.ferlagod.musika.ui.common.PlayButtonsRow
import com.ferlagod.musika.ui.common.TrackRow
import com.ferlagod.musika.ui.common.formatTotal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackTopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
        },
        actions = { actions() },
    )
}

@Composable
fun AlbumScreen(nav: LibraryNav, onBack: () -> Unit, vm: AlbumViewModel = hiltViewModel()) {
    val detail by vm.detail.collectAsStateWithLifecycle()
    val current by vm.currentTrackId.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        BackTopBar(detail?.album?.title.orEmpty(), onBack) {
            detail?.let { d ->
                IconButton(onClick = { nav.toEditTags(d.tracks.map { it.id }) }) {
                    Icon(Icons.Default.Edit, stringResource(R.string.action_edit_album))
                }
            }
        }
        val d = detail ?: return@Column
        val tracks = d.tracks
        val menu = trackMenu(vm, nav, tracks, showAlbum = false)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Artwork(d.album.coverTrackUri, Modifier.size(220.dp), MaterialTheme.shapes.large, iconSize = 64.dp)
                    }
                    Spacer(Modifier.height(16.dp))
                    DetailHeaderText(
                        title = d.album.title,
                        subtitle = d.album.artist,
                        meta = listOfNotNull(
                            d.album.year?.toString(),
                            pluralStringResource(R.plurals.songs_count, tracks.size, tracks.size),
                            formatTotal(d.album.durationMs),
                        ).joinToString(" · "),
                        onSubtitleClick = { nav.toArtist(d.album.artist) },
                    )
                    Spacer(Modifier.height(16.dp))
                    PlayButtonsRow(
                        onPlay = { vm.play(tracks) },
                        onShuffle = { vm.shuffle(tracks) },
                        onNewQueue = { vm.playInNewQueue(tracks) },
                    )
                }
            }
            itemsIndexed(tracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
                val disc = track.discNumber ?: 1
                if (d.discCount > 1 && (index == 0 || (tracks[index - 1].discNumber ?: 1) != disc)) {
                    SectionTitle(stringResource(R.string.disc_n, disc))
                }
                TrackRow(
                    track,
                    onClick = { vm.play(tracks, index) },
                    menu = menu,
                    isCurrent = track.id == current,
                    leadingNumber = track.trackNumber ?: (index + 1),
                    subtitle = track.artist,
                )
            }
        }
    }
}

@Composable
fun ArtistScreen(nav: LibraryNav, onBack: () -> Unit, vm: ArtistViewModel = hiltViewModel()) {
    val detail by vm.detail.collectAsStateWithLifecycle()
    val current by vm.currentTrackId.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        BackTopBar("", onBack)
        val d = detail ?: return@Column
        if (d.tracks.isEmpty()) return@Column EmptyState(stringResource(R.string.library_empty))
        val menu = trackMenu(vm, nav, d.tracks, showArtist = false)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    com.ferlagod.musika.ui.common.ArtistAvatar(d.name, 168.dp)
                    DetailHeaderText(
                        title = d.name,
                        subtitle = null,
                        meta = pluralStringResource(R.plurals.albums_count, d.albums.size, d.albums.size) + " · " +
                            pluralStringResource(R.plurals.songs_count, d.tracks.size, d.tracks.size),
                    )
                    PlayButtonsRow(
                        onPlay = { vm.play(d.tracks) },
                        onShuffle = { vm.shuffle(d.tracks) },
                        onNewQueue = { vm.playInNewQueue(d.tracks) },
                    )
                }
            }
            if (d.albums.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.tab_albums)) }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 10.dp)) {
                        items(d.albums, key = { it.id }) { album ->
                            AlbumCard(album, onClick = { nav.toAlbum(album.id) }, modifier = Modifier.width(150.dp))
                        }
                    }
                }
            }
            item { SectionTitle(stringResource(R.string.tab_songs)) }
            itemsIndexed(d.tracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
                TrackRow(
                    track, onClick = { vm.play(d.tracks, index) }, menu = menu,
                    isCurrent = track.id == current, subtitle = track.album,
                )
            }
        }
    }
}

@Composable
fun GenreScreen(nav: LibraryNav, onBack: () -> Unit, vm: GenreViewModel = hiltViewModel()) {
    val tracks by vm.tracks.collectAsStateWithLifecycle()
    val current by vm.currentTrackId.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        BackTopBar(vm.name, onBack)
        val menu = trackMenu(vm, nav, tracks)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        pluralStringResource(R.plurals.songs_count, tracks.size, tracks.size),
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    PlayButtonsRow(
                        onPlay = { vm.play(tracks) },
                        onShuffle = { vm.shuffle(tracks) },
                        onNewQueue = { vm.playInNewQueue(tracks) },
                    )
                }
            }
            itemsIndexed(tracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
                TrackRow(track, onClick = { vm.play(tracks, index) }, menu = menu, isCurrent = track.id == current)
            }
        }
    }
}

@Composable
fun FavoritesScreen(nav: LibraryNav, onBack: () -> Unit, vm: FavoritesViewModel = hiltViewModel()) {
    val loaded by vm.tracks.collectAsStateWithLifecycle()
    val current by vm.currentTrackId.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        BackTopBar(stringResource(R.string.favorites_title), onBack)
        val tracks = loaded ?: return@Column
        if (tracks.isEmpty()) {
            EmptyState(stringResource(R.string.favorites_empty), icon = Icons.Default.FavoriteBorder)
            return@Column
        }
        val menu = trackMenu(vm, nav, tracks)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        pluralStringResource(R.plurals.songs_count, tracks.size, tracks.size),
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    PlayButtonsRow(
                        onPlay = { vm.play(tracks) },
                        onShuffle = { vm.shuffle(tracks) },
                        onNewQueue = { vm.playInNewQueue(tracks) },
                    )
                }
            }
            itemsIndexed(tracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
                TrackRow(track, onClick = { vm.play(tracks, index) }, menu = menu, isCurrent = track.id == current)
            }
        }
    }
}

@Composable
fun PlaylistScreen(nav: LibraryNav, onBack: () -> Unit, vm: PlaylistViewModel = hiltViewModel()) {
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val current by vm.currentTrackId.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        BackTopBar(playlist?.name.orEmpty(), onBack) {
            IconButton(onClick = { confirmDelete = true }, enabled = playlist != null) {
                Icon(Icons.Default.Delete, stringResource(R.string.action_delete_playlist))
            }
        }
        val p = playlist ?: return@Column
        val tracks = p.tracks
        val menu = trackMenu(vm, nav, tracks).copy(onRemove = { vm.remove(it) }, removeLabel = R.string.action_remove_from_playlist)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        pluralStringResource(R.plurals.songs_count, tracks.size, tracks.size) +
                            if (p.missingCount > 0) " · " + pluralStringResource(R.plurals.playlist_missing, p.missingCount, p.missingCount) else "",
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    if (tracks.isNotEmpty()) {
                        PlayButtonsRow(
                            onPlay = { vm.play(tracks) },
                            onShuffle = { vm.shuffle(tracks) },
                            onNewQueue = { vm.playInNewQueue(tracks) },
                        )
                    }
                }
            }
            itemsIndexed(tracks, key = { i, t -> "$i-${t.id}" }) { index, track ->
                TrackRow(track, onClick = { vm.play(tracks, index) }, menu = menu, isCurrent = track.id == current)
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.action_delete_playlist)) },
            text = { Text(stringResource(R.string.confirm_delete_playlist, playlist?.name.orEmpty())) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.delete(onBack) }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
