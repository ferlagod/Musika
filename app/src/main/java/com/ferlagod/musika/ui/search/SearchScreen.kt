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

@OptIn(FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    library: LibraryRepository,
    playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    fun setQuery(q: String) { _query.value = q }

    /** Se recalcula en segundo plano: escribir nunca se traba aunque la biblioteca sea enorme. */
    val results: StateFlow<SearchResults> = combine(
        _query.debounce(120).distinctUntilChanged(),
        library.observeTracks(),
        library.observeAlbums(),
        library.observeArtists(),
    ) { q, tracks, albums, artists -> LibrarySearch.search(q, tracks, albums, artists) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchResults())

    val currentTrackId: StateFlow<Long?> = playback.state.map { it.currentTrackId }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Buscar en la biblioteca local: artistas, álbumes y canciones a la vez, sin tildes ni mayúsculas. */
@Composable
fun SearchScreen(nav: LibraryNav, onBack: () -> Unit, vm: SearchViewModel = hiltViewModel()) {
    val query by vm.query.collectAsStateWithLifecycle()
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
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { vm.setQuery("") }) { Icon(Icons.Default.Close, stringResource(R.string.action_clear)) }
                    }
                },
                singleLine = true,
                shape = CircleShape,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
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
            query.isBlank() -> EmptyState(stringResource(R.string.search_start), icon = Icons.Default.Search)
            results.isEmpty -> EmptyState(stringResource(R.string.search_no_results, query), icon = Icons.Default.Search)
            else -> {
                val tracks = results.tracks
                val menu = trackMenu(vm, nav, tracks)
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                    if (results.artists.isNotEmpty()) {
                        item(key = "h-artists", contentType = "header") { SectionTitle(stringResource(R.string.tab_artists)) }
                        items(results.artists.take(5), key = { "a-${it.id}" }, contentType = { "artist" }) { artist ->
                            ListItem(
                                headlineContent = { Text(artist.name) },
                                supportingContent = { Text(pluralStringResource(R.plurals.songs_count, artist.trackCount, artist.trackCount)) },
                                leadingContent = { ArtistAvatar(artist.name, 48.dp) },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                modifier = Modifier.clickable { nav.toArtist(artist.name) },
                            )
                        }
                    }
                    if (results.albums.isNotEmpty()) {
                        item(key = "h-albums", contentType = "header") { SectionTitle(stringResource(R.string.tab_albums)) }
                        item(key = "albums", contentType = "albumRow") {
                            LazyRow(contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                items(results.albums, key = { it.id }) { album ->
                                    AlbumCard(album, onClick = { nav.toAlbum(album.id) }, modifier = Modifier.width(148.dp))
                                }
                            }
                        }
                    }
                    if (tracks.isNotEmpty()) {
                        item(key = "h-tracks", contentType = "header") { SectionTitle(stringResource(R.string.tab_songs)) }
                        itemsIndexed(tracks, key = { _, t -> "t-${t.id}" }, contentType = { _, _ -> "track" }) { index, track ->
                            TrackRow(track, onClick = { vm.play(tracks, index) }, menu = menu, isCurrent = track.id == current)
                        }
                    }
                }
            }
        }
    }
}
