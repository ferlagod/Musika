package com.ferlagod.musika.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.usecase.LibrarySearch
import com.ferlagod.musika.domain.usecase.SearchResults
import com.ferlagod.musika.ui.common.AlbumCard
import com.ferlagod.musika.ui.common.ArtistAvatar
import com.ferlagod.musika.ui.common.EmptyState
import com.ferlagod.musika.ui.common.TrackActions
import com.ferlagod.musika.ui.common.TrackListViewModel
import com.ferlagod.musika.ui.common.TrackRow
import com.ferlagod.musika.ui.library.LibraryNav
import com.ferlagod.musika.ui.library.SectionTitle
import com.ferlagod.musika.ui.library.trackMenu
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import javax.inject.Inject
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import com.ferlagod.musika.domain.model.Album
import com.ferlagod.musika.domain.model.Artist
import com.ferlagod.musika.domain.model.Genre
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.MusicFolder
import com.ferlagod.musika.domain.model.Playlist
import com.ferlagod.musika.domain.repository.PlaylistRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import com.ferlagod.musika.ui.library.genreColor
import com.ferlagod.musika.ui.playlists.PlaylistThumb
import kotlinx.coroutines.launch

@OptIn(FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    library: LibraryRepository,
    playlists: PlaylistRepository,
    private val settings: SettingsRepository,
    playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {

    val recent: StateFlow<List<String>> = settings.recentSearches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Guarda la búsqueda actual en el historial (al confirmar o al abrir un resultado). */
    fun saveQuery() {
        val q = _query.value
        if (q.isNotBlank()) viewModelScope.launch { settings.addRecentSearch(q) }
    }

    fun clearHistory() = viewModelScope.launch { settings.clearRecentSearches() }

    private data class Sources(
        val tracks: List<LocalTrack>,
        val albums: List<Album>,
        val artists: List<Artist>,
        val playlists: List<Playlist>,
        val genres: List<Genre>,
        val folders: List<MusicFolder>,
    )

    private val sources = combine(
        library.observeTracks(), library.observeAlbums(), library.observeArtists(),
        playlists.observePlaylists(), library.observeGenres(),
    ) { t, al, ar, p, g -> Sources(t, al, ar, p, g, emptyList()) }
        .combine(library.observeFolderTree()) { src, folders -> src.copy(folders = folders) }


    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    fun setQuery(q: String) { _query.value = q }

    /** Se recalcula en segundo plano: escribir nunca se traba aunque la biblioteca sea enorme. */
    val results: StateFlow<SearchResults> = combine(_query.debounce(120).distinctUntilChanged(), sources) { q, src ->
        LibrarySearch.search(q, src.tracks, src.albums, src.artists, src.playlists, src.genres, src.folders)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchResults())

    val currentTrackId: StateFlow<Long?> = playback.state.map { it.currentTrackId }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Buscar en la biblioteca local: artistas, álbumes y canciones a la vez, sin tildes ni mayúsculas. */
@Composable
fun SearchScreen(
    nav: LibraryNav,
    onBack: () -> Unit,
    onOpenFolder: (volume: String, path: String) -> Unit = { _, _ -> },
    vm: SearchViewModel = hiltViewModel(),
) {
    val query by vm.query.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val current by vm.currentTrackId.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) { focus.requestFocus() }
    // Al desplazar la lista se esconde el teclado, como en cualquier buscador
    LaunchedEffect(listState.isScrollInProgress) { if (listState.isScrollInProgress) keyboard?.hide() }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
            TextField(
                value = query,
                onValueChange = vm::setQuery,
                placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { vm.setQuery("") }) { Icon(Icons.Default.Close, stringResource(R.string.action_clear)) }
                    }
                },
                singleLine = true,
                shape = CircleShape,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); vm.saveQuery() }),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
        }

        when {
            query.isBlank() && recent.isNotEmpty() -> RecentSearches(recent, onPick = vm::setQuery, onClear = vm::clearHistory)
            query.isBlank() -> EmptyState(stringResource(R.string.search_start), icon = Icons.Default.Search)
            results.isEmpty -> EmptyState(stringResource(R.string.search_no_results, query), icon = Icons.Default.Search)
            else -> {
                val tracks = results.tracks
                val menu = trackMenu(vm, nav, tracks)
                // Abrir un resultado guarda la búsqueda en el historial
                fun open(action: () -> Unit) { vm.saveQuery(); action() }
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                    if (results.artists.isNotEmpty()) {
                        item(key = "h-artists", contentType = "header") { SectionTitle(stringResource(R.string.tab_artists)) }
                        items(results.artists.take(5), key = { "a-${it.id}" }, contentType = { "artist" }) { artist ->
                            ListItem(
                                headlineContent = { Text(artist.name) },
                                supportingContent = { Text(pluralStringResource(R.plurals.songs_count, artist.trackCount, artist.trackCount)) },
                                leadingContent = { ArtistAvatar(artist.name, 48.dp) },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                modifier = Modifier.clickable { open { nav.toArtist(artist.name) } },
                            )
                        }
                    }
                    if (results.albums.isNotEmpty()) {
                        item(key = "h-albums", contentType = "header") { SectionTitle(stringResource(R.string.tab_albums)) }
                        item(key = "albums", contentType = "albumRow") {
                            LazyRow(contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                items(results.albums, key = { it.id }) { album ->
                                    AlbumCard(album, onClick = { open { nav.toAlbum(album.id) } }, modifier = Modifier.width(148.dp))
                                }
                            }
                        }
                    }
                    if (results.playlists.isNotEmpty()) {
                        item(key = "h-playlists", contentType = "header") { SectionTitle(stringResource(R.string.tab_playlists)) }
                        items(results.playlists.take(5), key = { "p-${it.id}" }, contentType = { "playlist" }) { p ->
                            ListItem(
                                headlineContent = { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text(pluralStringResource(R.plurals.songs_count, p.tracks.size, p.tracks.size)) },
                                leadingContent = { PlaylistThumb(p, Modifier.size(48.dp)) },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                modifier = Modifier.clickable { open { nav.toPlaylist(p.id) } },
                            )
                        }
                    }
                    if (results.genres.isNotEmpty()) {
                        item(key = "h-genres", contentType = "header") { SectionTitle(stringResource(R.string.tab_genres)) }
                        item(key = "genres", contentType = "genreRow") {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(results.genres, key = { it.name.lowercase() }) { g ->
                                    GenreChip(g.name, g.trackCount) { open { nav.toGenre(g.name) } }
                                }
                            }
                        }
                    }
                    if (results.folders.isNotEmpty()) {
                        item(key = "h-folders", contentType = "header") { SectionTitle(stringResource(R.string.tab_folders)) }
                        items(results.folders.take(5), key = { "f-${it.volumeName}:${it.path}" }, contentType = { "folder" }) { f ->
                            ListItem(
                                headlineContent = { Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = {
                                    Text(
                                        "/" + f.path + " · " + pluralStringResource(R.plurals.songs_count, f.totalTrackCount, f.totalTrackCount),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                leadingContent = { Icon(Icons.Default.Folder, null, tint = MaterialTheme.colorScheme.primary) },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                modifier = Modifier.clickable { open { onOpenFolder(f.volumeName, f.path) } },
                            )
                        }
                    }
                    if (tracks.isNotEmpty()) {
                        item(key = "h-tracks", contentType = "header") { SectionTitle(stringResource(R.string.tab_songs)) }
                        itemsIndexed(tracks, key = { _, t -> "t-${t.id}" }, contentType = { _, _ -> "track" }) { index, track ->
                            TrackRow(track, onClick = { open { vm.play(tracks, index) } }, menu = menu, isCurrent = track.id == current)
                        }
                    }
                }
            }
        }
    }
}

/** Historial: tocar una búsqueda la repite; «Borrar historial» lo vacía. */
@Composable
private fun RecentSearches(recent: List<String>, onPick: (String) -> Unit, onClear: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "header") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.search_recent), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onClear) { Text(stringResource(R.string.action_clear_history)) }
            }
        }
        items(recent, key = { it }) { q ->
            ListItem(
                headlineContent = { Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingContent = { Icon(Icons.Default.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                trailingContent = { Icon(Icons.Default.NorthWest, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp)) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { onPick(q) },
            )
        }
    }
}

/** Género como píldora con su franja de color, igual que en la biblioteca. */
@Composable
private fun GenreChip(name: String, count: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(genreColor(name)))
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(
                pluralStringResource(R.plurals.songs_count, count, count),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
