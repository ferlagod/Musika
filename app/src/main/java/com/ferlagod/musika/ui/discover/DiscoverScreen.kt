package com.ferlagod.musika.ui.discover

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R
import com.ferlagod.musika.ui.common.ShimmerTrackList
import com.ferlagod.musika.ui.common.EmptyState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    onOpenArtist: (name: String, seed: String?) -> Unit,
    onOpenPlaylist: (url: String, title: String, subtitle: String?, artworkUrl: String?, isMix: Boolean) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit = {},
    vm: DiscoverViewModel = hiltViewModel(),
) {
    val groups by vm.groups.collectAsStateWithLifecycle()
    val mixes by vm.mixes.collectAsStateWithLifecycle()
    val genrePlaylists by vm.genrePlaylists.collectAsStateWithLifecycle()
    val topGenres by vm.topGenres.collectAsStateWithLifecycle()
    val selectedGenre by vm.selectedGenre.collectAsStateWithLifecycle()
    val genreState by vm.genreState.collectAsStateWithLifecycle()
    val newTracks by vm.newTracks.collectAsStateWithLifecycle()
    val fromLikes by vm.fromLikes.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val active by vm.activeDownloads.collectAsStateWithLifecycle()
    val usingLastFm by vm.usingLastFm.collectAsStateWithLifecycle()
    val hasLibrary by vm.hasLibrary.collectAsStateWithLifecycle()
    val hidden by vm.hidden.collectAsStateWithLifecycle()
    val newReleases by vm.newReleases.collectAsStateWithLifecycle()
    var showHidden by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val requestDownload = rememberDownloadRequester(vm)
    // Cada vez que se vuelve a Descubrir: si han cambiado las Favoritas, se recalcula (si no, no hace nada).
    LaunchedEffect(Unit) { vm.refresh(force = false) }

    ProvideTrackPreview(vm) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.tab_discover), fontWeight = FontWeight.Bold) },
            actions = {
                IconButton(onClick = onOpenDownloads) {
                    BadgedBox(badge = { if (active > 0) Badge { Text(active.toString()) } }) {
                        Icon(Icons.Default.Download, stringResource(R.string.downloads_title))
                    }
                }
                IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, stringResource(R.string.settings_title)) }
            },
        )
        TextField(
            value = query,
            onValueChange = vm::onQueryChange,
            placeholder = { Text(stringResource(R.string.discover_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { vm.clearSearch(); focus.clearFocus() }) { Icon(Icons.Default.Close, stringResource(R.string.action_clear)) }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.search(); focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )

        when (val s = search) {
            SearchState.Idle -> {
                if (topGenres.isNotEmpty()) {
                    GenreChipBar(
                        genres = topGenres,
                        selected = selectedGenre,
                        onSelect = vm::selectGenre,
                    )
                }
                if (selectedGenre != null) {
                    GenreExploreContent(
                        state = genreState,
                        statuses = statuses,
                        pendingCount = { vm.downloadable(it).size },
                        onDownload = { requestDownload(it, null) },
                        onPlayLocal = vm::playLocal,
                        onOpenPlaylist = { m -> onOpenPlaylist(m.url, m.title, m.owner, m.artworkUrl, false) },
                        onOpenArtist = { onOpenArtist(it, null) },
                        onRetry = vm::retryGenre,
                    )
                } else {
                    PullToRefreshBox(
                        isRefreshing = refreshing && (groups.isNotEmpty() || mixes.isNotEmpty() || newTracks.isNotEmpty() || genrePlaylists.isNotEmpty()),
                        onRefresh = { vm.refresh(force = true) },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Recommendations(
                            groups = groups,
                            mixes = mixes,
                            genrePlaylists = genrePlaylists,
                            newTracks = newTracks,
                            fromLikes = fromLikes,
                            statuses = statuses,
                            pendingNew = vm.downloadable(newTracks).size,
                            onDownload = { requestDownload(it, null) },
                            onPlayLocal = vm::playLocal,
                            refreshing = refreshing,
                            error = error,
                            usingLastFm = usingLastFm,
                            hasLibrary = hasLibrary,
                            onRetry = { vm.refresh(force = true) },
                            onOpenArtist = { a, seed -> vm.opened(a); onOpenArtist(a.name, seed) },
                            onOpenMix = { m ->
                                vm.opened(m)
                                onOpenPlaylist(m.url, m.title, m.owner, m.artworkUrl, m.reason !is com.ferlagod.musika.domain.model.RecommendationReason.PopularInGenre)
                            },
                            newReleases = newReleases,
                            onOpenRelease = { r ->
                                vm.opened(r)
                                vm.openRelease(r) { album -> onOpenPlaylist(album.url, album.title, album.owner, album.artworkUrl ?: r.artworkUrl, false) }
                            },
                            hide = HideActions(
                                artist = vm::hideArtist,
                                item = vm::hideItem,
                                track = vm::hideTrack,
                            ),
                            hiddenCount = hidden.size,
                            onShowHidden = { showHidden = true },
                        )
                    }
                }
            }
            SearchState.Loading -> ShimmerTrackList(rows = 8)
            is SearchState.Error -> ErrorState(s.message, onRetry = vm::search)
            is SearchState.Results -> {
                val tracks = s.results.tracks
                if (tracks.isEmpty()) {
                    EmptyState(stringResource(R.string.discover_no_results), icon = Icons.Default.Search)
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                        s.results.playlistTitle?.let { title ->
                            item {
                                DownloadAllHeader(
                                    title = title,
                                    pending = vm.downloadable(tracks).size,
                                    onDownloadAll = { requestDownload(tracks, query.trim()) },
                                )
                            }
                        }
                        remoteTracks(tracks, statuses, onDownload = { requestDownload(listOf(it), null) }, onPlayLocal = vm::playLocal)
                    }
                }
            }
        }
    }
    }
    DownloadNotice(vm)
    if (showHidden) {
        HiddenDialog(
            hidden = hidden,
            onRestore = vm::unhide,
            onRestoreAll = { vm.clearHidden(); showHidden = false },
            onDismiss = { showHidden = false },
        )
    }
}

/**
 * Da acceso a la escucha previa a las filas de [content]. La escucha se para al salir de la
 * pantalla o al dejar la app en segundo plano.
 */
@Composable
fun ProvideTrackPreview(vm: DownloadingViewModel, content: @Composable () -> Unit) {
    val state = vm.preview.collectAsStateWithLifecycle()
    val ui = remember(vm) { TrackPreviewUi(state, vm::togglePreview) }
    DisposableEffect(vm) { onDispose { vm.stopPreview() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.stopPreview() }
    CompositionLocalProvider(LocalTrackPreview provides ui, content = content)
}

@Composable
internal fun ErrorState(message: Int, onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(message), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onRetry) {
            Icon(Icons.Default.Refresh, null)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.action_retry))
        }
    }
}
