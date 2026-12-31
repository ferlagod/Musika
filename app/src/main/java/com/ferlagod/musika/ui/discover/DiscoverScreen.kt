package com.ferlagod.musika.ui.discover

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ferlagod.musika.data.discover.PreviewState
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.ferlagod.musika.domain.model.HiddenRecommendation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.ferlagod.musika.R
import com.ferlagod.musika.ui.common.ShimmerTrackList
import com.ferlagod.musika.domain.model.DiscoveredItem
import com.ferlagod.musika.domain.model.DownloadStatus
import com.ferlagod.musika.domain.model.RemoteTrack
import com.ferlagod.musika.ui.common.ArtistAvatar
import com.ferlagod.musika.ui.common.EmptyState
import com.ferlagod.musika.ui.common.SectionHeader
import com.ferlagod.musika.ui.common.formatDuration
import com.ferlagod.musika.ui.library.BackTopBar
import com.ferlagod.musika.ui.library.genreColor
import kotlin.math.abs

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

/** Acciones de «No me interesa» de la pantalla principal de Descubrir. */
class HideActions(
    val artist: (String) -> Unit,
    val item: (DiscoveredItem) -> Unit,
    val track: (RemoteTrack) -> Unit,
)

/** Menú al mantener pulsado: cada entrada es un texto y lo que hace. */
@Composable
private fun LongPressMenu(expanded: Boolean, onDismiss: () -> Unit, entries: List<Pair<String, () -> Unit>>) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        entries.forEach { (label, action) ->
            DropdownMenuItem(
                text = { Text(label) },
                leadingIcon = { Icon(Icons.Default.VisibilityOff, null) },
                onClick = { onDismiss(); action() },
            )
        }
    }
}

@Composable
private fun HiddenDialog(
    hidden: List<HiddenRecommendation>,
    onRestore: (HiddenRecommendation) -> Unit,
    onRestoreAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.discover_hidden_title)) },
        text = {
            if (hidden.isEmpty()) {
                Text(stringResource(R.string.discover_hidden_empty))
            } else {
                LazyColumn {
                    items(hidden, key = { (if (it.isArtist) "a:" else "i:") + it.target }) { h ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.weight(1f)) {
                                Text(h.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    stringResource(if (h.isArtist) R.string.discover_hidden_kind_artist else R.string.discover_hidden_kind_item),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { onRestore(h) }) { Text(stringResource(R.string.discover_hidden_restore)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
        dismissButton = {
            if (hidden.size > 1) TextButton(onClick = onRestoreAll) { Text(stringResource(R.string.discover_hidden_restore_all)) }
        },
    )
}

@Composable
private fun GenreChipBar(
    genres: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        item(key = "for_you") {
            DiscoverGenreChip(
                label = stringResource(R.string.discover_for_you),
                accent = null,
                selected = selected == null,
                onClick = { onSelect(null) },
            )
        }
        items(genres, key = { it.lowercase() }) { genre ->
            DiscoverGenreChip(
                label = genre,
                accent = genreColor(genre),
                selected = selected == genre,
                onClick = { onSelect(genre) },
            )
        }
    }
}

@Composable
private fun DiscoverGenreChip(
    label: String,
    accent: Color?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh
    val fg = if (selected) scheme.onPrimaryContainer else scheme.onSurface
    Row(
        Modifier
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (accent != null) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun GenreExploreContent(
    state: GenreExploreState,
    statuses: Map<String, DownloadStatus>,
    pendingCount: (List<RemoteTrack>) -> Int,
    onDownload: (List<RemoteTrack>) -> Unit,
    onPlayLocal: (Long) -> Unit,
    onOpenPlaylist: (DiscoveredItem.Playlist) -> Unit,
    onOpenArtist: (String) -> Unit,
    onRetry: () -> Unit,
) {
    when (state) {
        GenreExploreState.Idle, GenreExploreState.Loading -> ShimmerTrackList(rows = 7)
        is GenreExploreState.Error -> ErrorState(state.message, onRetry = onRetry)
        is GenreExploreState.Loaded -> {
            val d = state.discovery
            if (d.playlists.isEmpty() && d.tracks.isEmpty()) {
                EmptyState(stringResource(R.string.discover_no_results), icon = Icons.Default.Explore)
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                    if (d.playlists.isNotEmpty()) {
                        item(key = "genre_playlists") {
                            SectionHeader(
                                stringResource(R.string.discover_genre_playlists, d.genre),
                                Modifier.padding(top = 8.dp),
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(d.playlists, key = { it.key }) { pl -> MixCard(pl) { onOpenPlaylist(pl) } }
                            }
                        }
                    }
                    if (d.artists.isNotEmpty()) {
                        item(key = "genre_artists") {
                            SectionHeader(stringResource(R.string.discover_genre_artists, d.genre), Modifier.padding(top = 16.dp))
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(d.artists, key = { it.lowercase() }) { name -> NameArtistCard(name) { onOpenArtist(name) } }
                            }
                        }
                    }
                    if (d.tracks.isNotEmpty()) {
                        item(key = "genre_tracks_header") {
                            Column(Modifier.padding(top = 16.dp)) {
                                DownloadAllHeader(
                                    title = stringResource(R.string.discover_genre_tracks, d.genre),
                                    pending = pendingCount(d.tracks),
                                    onDownloadAll = { onDownload(d.tracks) },
                                )
                            }
                        }
                        remoteTracks(
                            d.tracks,
                            statuses,
                            onDownload = { onDownload(listOf(it)) },
                            onPlayLocal = onPlayLocal,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Recommendations(
    groups: List<RecommendationGroup>,
    mixes: List<DiscoveredItem.Playlist>,
    genrePlaylists: List<GenrePlaylistGroup>,
    newTracks: List<RemoteTrack>,
    fromLikes: Boolean,
    statuses: Map<String, DownloadStatus>,
    pendingNew: Int,
    onDownload: (List<RemoteTrack>) -> Unit,
    onPlayLocal: (Long) -> Unit,
    refreshing: Boolean,
    error: Int?,
    usingLastFm: Boolean,
    hasLibrary: Boolean,
    onRetry: () -> Unit,
    onOpenArtist: (DiscoveredItem.Artist, String?) -> Unit,
    onOpenMix: (DiscoveredItem.Playlist) -> Unit,
    hide: HideActions,
    hiddenCount: Int,
    onShowHidden: () -> Unit,
    newReleases: List<DiscoveredItem.Album>,
    onOpenRelease: (DiscoveredItem.Album) -> Unit,
) {
    val empty = groups.isEmpty() && mixes.isEmpty() && newTracks.isEmpty() && genrePlaylists.isEmpty() && newReleases.isEmpty()
    var showAllNew by rememberSaveable { mutableStateOf(false) }
    when {
        empty && refreshing -> Column(Modifier.fillMaxSize().padding(top = 24.dp)) {
            Text(
                stringResource(R.string.discover_loading), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
            )
            ShimmerTrackList(rows = 7)
        }
        empty && error != null -> ErrorState(error, onRetry)
        empty -> EmptyState(
            stringResource(if (hasLibrary) R.string.discover_empty else R.string.discover_empty_library),
            icon = Icons.Default.Explore,
        )
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (error != null) {
                item {
                    Text(
                        stringResource(error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            if (mixes.isNotEmpty()) {
                item(key = "mixes") {
                    SectionHeader(stringResource(R.string.discover_mixes), Modifier.padding(top = 8.dp))
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(mixes, key = { it.key }) { m -> MixCard(m, onHide = { hide.item(m) }) { onOpenMix(m) } }
                    }
                }
            }
            if (newReleases.isNotEmpty()) {
                item(key = "releases") {
                    SectionHeader(stringResource(R.string.discover_new_releases), Modifier.padding(top = 16.dp))
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(newReleases, key = { it.key }) { r -> ReleaseCard(r, onHide = { hide.item(r) }) { onOpenRelease(r) } }
                    }
                }
            }
            if (newTracks.isNotEmpty()) {
                item(key = "new_header") {
                    Column(Modifier.padding(top = 16.dp)) {
                        DownloadAllHeader(stringResource(R.string.discover_new_tracks), pendingNew, onDownloadAll = { onDownload(newTracks) })
                        Text(
                            stringResource(R.string.discover_new_tracks_hint), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
                val shown = if (showAllNew) newTracks else newTracks.take(NEW_TRACKS_PREVIEW)
                remoteTracks(
                    shown, statuses, onDownload = { onDownload(listOf(it)) }, onPlayLocal = onPlayLocal,
                    onHide = hide.track, onHideArtist = hide.artist,
                )
                if (newTracks.size > NEW_TRACKS_PREVIEW) {
                    item(key = "new_more") {
                        TextButton(onClick = { showAllNew = !showAllNew }, modifier = Modifier.padding(horizontal = 8.dp)) {
                            Text(
                                if (showAllNew) stringResource(R.string.discover_show_less)
                                else stringResource(R.string.discover_show_all, newTracks.size),
                            )
                        }
                    }
                }
            }
            items(genrePlaylists, key = { "genre_${it.genre}" }) { gp ->
                SectionHeader(
                    title = gp.genre,
                    overline = stringResource(R.string.discover_genre_overline),
                    modifier = Modifier.padding(top = 16.dp),
                )
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(gp.playlists, key = { it.key }) { pl -> MixCard(pl, onHide = { hide.item(pl) }) { onOpenMix(pl) } }
                }
            }
            items(groups, key = { (if (it.byGenre) "genre_artists_" else "seed_") + it.seed }) { g ->
                SectionHeader(
                    title = g.seed,
                    overline = stringResource(
                        when {
                            g.byGenre -> R.string.discover_genre_artists_overline
                            g.fromLikes -> R.string.discover_because_liked_overline
                            else -> R.string.discover_because_overline
                        },
                    ),
                    modifier = Modifier.padding(top = 16.dp),
                )
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(g.artists, key = { it.key }) { a -> ArtistCard(a, onHide = { hide.artist(a.name) }) { onOpenArtist(a, if (g.byGenre) null else g.seed) } }
                }
            }
            item {
                if (!fromLikes) {
                    Text(
                        stringResource(R.string.discover_like_hint), style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp),
                    )
                }
                if (hiddenCount > 0) {
                    TextButton(onClick = onShowHidden, modifier = Modifier.padding(start = 8.dp, top = 16.dp)) {
                        Icon(Icons.Default.VisibilityOff, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(pluralStringResource(R.plurals.discover_hidden_count, hiddenCount, hiddenCount))
                    }
                }
                Text(
                    stringResource(if (usingLastFm) R.string.discover_source_lastfm else R.string.discover_source_listenbrainz),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArtistCard(artist: DiscoveredItem.Artist, onHide: (() -> Unit)? = null, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    Column(
        Modifier.width(128.dp).clip(MaterialTheme.shapes.small)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onHide?.let { { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true } },
            )
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (onHide != null) {
            LongPressMenu(menu, { menu = false }, listOf(stringResource(R.string.discover_hide_artist, artist.name) to onHide))
        }
        ArtistAvatar(artist.name, 120.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            artist.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2,
            textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

private const val NEW_TRACKS_PREVIEW = 8

@Composable
private fun NameArtistCard(name: String, onClick: () -> Unit) {
    Column(
        Modifier.width(128.dp).clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ArtistAvatar(name, 120.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2,
            textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

/** Disco nuevo de un artista que escuchas: portada, título, artista y «Álbum · 3 nov». */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReleaseCard(release: DiscoveredItem.Album, onHide: () -> Unit, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    Column(
        Modifier.width(140.dp).clip(MaterialTheme.shapes.small).combinedClickable(
            onClick = onClick,
            onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
        ),
    ) {
        LongPressMenu(menu, { menu = false }, listOf(stringResource(R.string.discover_hide_release) to onHide))
        RemoteArtwork(release.artworkUrl, Modifier.size(140.dp))
        Spacer(Modifier.height(6.dp))
        Text(release.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(release.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            releaseLine(release), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
        )
    }
}

@Composable
private fun releaseLine(release: DiscoveredItem.Album): String {
    val kind = when (release.kind?.lowercase()) {
        "album" -> stringResource(R.string.discover_release_album)
        "ep" -> "EP"
        "single" -> stringResource(R.string.discover_release_single)
        else -> null
    }
    val locale = LocalConfiguration.current.locales[0]
    val date = release.releaseDate?.let { raw ->
        com.ferlagod.musika.data.discover.NewReleases.parseDate(raw)?.let { d ->
            val pattern = if (raw.count { it == '-' } >= 2) "d MMM" else "MMM yyyy"
            d.format(java.time.format.DateTimeFormatter.ofPattern(pattern, locale))
        }
    }
    return listOfNotNull(kind, date).joinToString(" · ")
}

/** Tarjeta cuadrada de un mix: carátula de la canción semilla con el nombre del mix encima. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MixCard(mix: DiscoveredItem.Playlist, onHide: (() -> Unit)? = null, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    Column(
        Modifier.width(160.dp).clip(MaterialTheme.shapes.small).combinedClickable(
            onClick = onClick,
            onLongClick = onHide?.let { { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true } },
        ),
    ) {
        if (onHide != null) {
            val label = stringResource(
                if (mix.reason is com.ferlagod.musika.domain.model.RecommendationReason.PopularInGenre) R.string.discover_hide_playlist else R.string.discover_hide_mix,
            )
            LongPressMenu(menu, { menu = false }, listOf(label to onHide))
        }
        Box(Modifier.size(160.dp)) {
            RemoteArtwork(mix.artworkUrl, Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize().clip(MaterialTheme.shapes.small).background(
                    Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f)),
                ),
            )
            val label = if (mix.reason is com.ferlagod.musika.domain.model.RecommendationReason.PopularInGenre) {
                mix.title
            } else {
                stringResource(R.string.discover_mix_of, mix.title)
            }
            Text(
                label, color = Color.White,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            mix.owner.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Círculo con las iniciales del artista en un color estable derivado de su nombre. */
@Composable
fun Initials(name: String, size: Dp) {
    val palette = listOf(
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer,
    )
    val (bg, fg) = palette[abs(name.lowercase().hashCode()) % palette.size]
    val initials = remember(name) {
        name.split(' ', '-', '&').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
    }
    Box(Modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Text(initials, color = fg, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun RemoteArtwork(url: String?, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Default.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

fun LazyListScope.remoteTracks(
    tracks: List<RemoteTrack>,
    statuses: Map<String, DownloadStatus>,
    onDownload: (RemoteTrack) -> Unit,
    onPlayLocal: (Long) -> Unit,
    numbered: Boolean = false,
    onHide: ((RemoteTrack) -> Unit)? = null,
    onHideArtist: ((String) -> Unit)? = null,
) {
    items(tracks.size, key = { i -> "${tracks[i].sourceUrl ?: tracks[i].key()}#$i" }) { i ->
        val t = tracks[i]
        RemoteTrackRow(
            t, statuses[t.key()], number = if (numbered) i + 1 else null, onDownload = { onDownload(t) }, onPlayLocal = onPlayLocal,
            onHide = onHide?.let { { it(t) } },
            onHideArtist = onHideArtist?.let { { it(com.ferlagod.musika.domain.model.ArtistNames.split(t.artist).first()) } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RemoteTrackRow(
    track: RemoteTrack,
    status: DownloadStatus?,
    number: Int?,
    onDownload: () -> Unit,
    onPlayLocal: (Long) -> Unit,
    onHide: (() -> Unit)? = null,
    onHideArtist: (() -> Unit)? = null,
) {
    val owned = track.localTrackId
    val preview = LocalTrackPreview.current
    val previewState = preview?.state?.value
    val canPreview = preview != null && owned == null
    val previewing = canPreview && previewState?.key == track.key()
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val hasMenu = onHide != null || onHideArtist != null
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                enabled = owned != null || canPreview || hasMenu,
                onClick = { if (owned != null) onPlayLocal(owned) else if (canPreview) preview?.toggle?.invoke(track) },
                onLongClick = if (hasMenu) ({ haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true }) else null,
            )
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasMenu) {
            val artistName = com.ferlagod.musika.domain.model.ArtistNames.split(track.artist).first()
            LongPressMenu(
                menu, { menu = false },
                buildList {
                    onHide?.let { add(stringResource(R.string.discover_hide_track) to it) }
                    onHideArtist?.let { add(stringResource(R.string.discover_hide_artist, artistName) to it) }
                },
            )
        }
        val showArtwork = track.artworkUrl != null || number == null
        if (number != null) {
            Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
                // Sin carátula, el número deja sitio al indicador de la escucha
                if (previewing && !showArtwork) {
                    PreviewIndicator(loading = previewState?.loading == true, tint = MaterialTheme.colorScheme.primary)
                } else {
                    Text(
                        number.toString(), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (showArtwork) {
            Box(Modifier.size(48.dp).padding(start = if (number != null) 4.dp else 0.dp), contentAlignment = Alignment.Center) {
                RemoteArtwork(track.artworkUrl, Modifier.fillMaxSize())
                if (canPreview) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(MaterialTheme.shapes.small)
                            .background(Color.Black.copy(alpha = if (previewing) 0.55f else 0.25f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (previewing) {
                            PreviewIndicator(loading = previewState?.loading == true, tint = Color.White)
                        } else {
                            Icon(Icons.Default.PlayArrow, stringResource(R.string.preview_play), tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (previewing) MaterialTheme.colorScheme.primary else Color.Unspecified,
            )
            val sub = buildList {
                add(track.artist)
                if (owned != null) add(stringResource(R.string.discover_owned))
            }.joinToString(" · ")
            Text(sub, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (previewing) {
                LinearProgressIndicator(
                    progress = { preview?.state?.value?.progress ?: 0f },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, end = 8.dp).height(2.dp),
                    drawStopIndicator = {},
                    gapSize = 0.dp,
                )
            }
        }
        track.durationMs?.let {
            Text(formatDuration(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
        }
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            when {
                owned != null || status == DownloadStatus.COMPLETED ->
                    Icon(Icons.Default.CheckCircle, stringResource(R.string.discover_owned), tint = MaterialTheme.colorScheme.primary)
                status != null && status in DownloadStatus.ACTIVE ->
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                else -> IconButton(onClick = onDownload) {
                    Icon(Icons.Default.Download, stringResource(R.string.action_download), tint = if (status == DownloadStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Cargando (círculo) o sonando (botón de parar) en la canción que se está escuchando. */
@Composable
private fun PreviewIndicator(loading: Boolean, tint: Color) {
    if (loading) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = tint)
    } else {
        Icon(Icons.Default.Stop, stringResource(R.string.preview_stop), tint = tint, modifier = Modifier.size(24.dp))
    }
}

/** Escucha previa disponible para las filas de canciones de la pantalla. */
class TrackPreviewUi(val state: State<PreviewState>, val toggle: (RemoteTrack) -> Unit)

val LocalTrackPreview = staticCompositionLocalOf<TrackPreviewUi?> { null }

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
private fun DownloadAllHeader(title: String, pending: Int, onDownloadAll: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (pending > 0) {
            Button(
                onClick = onDownloadAll,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onSurface,
                    contentColor = MaterialTheme.colorScheme.surface,
                ),
            ) {
                Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(pluralStringResource(R.plurals.discover_download_all, pending, pending))
            }
        }
    }
}

@Composable
private fun ErrorState(message: Int, onRetry: () -> Unit) {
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

/**
 * Lanza descargas; en Android 9 o anterior pide antes el permiso de escritura (desde Android 10
 * la app guarda en Música sin permisos).
 */
@Composable
fun rememberDownloadRequester(vm: DownloadingViewModel): (List<RemoteTrack>, String?) -> Unit {
    val context = LocalContext.current
    val pending = remember { mutableStateOf<Pair<List<RemoteTrack>, String?>?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pending.value?.let { (t, url) -> vm.download(t, url) }
        pending.value = null
    }
    return remember(vm) {
        { tracks, url ->
            val legacy = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            if (legacy) {
                pending.value = tracks to url
                launcher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                vm.download(tracks, url)
            }
        }
    }
}

@Composable
fun DownloadNotice(vm: DownloadingViewModel) {
    val pending by vm.pendingNotice.collectAsStateWithLifecycle()
    if (pending == null) return
    AlertDialog(
        onDismissRequest = vm::dismissNotice,
        icon = { Icon(Icons.Default.Download, null) },
        title = { Text(stringResource(R.string.download_notice_title)) },
        text = { Text(stringResource(R.string.download_notice_text)) },
        confirmButton = { TextButton(onClick = vm::confirmNotice) { Text(stringResource(R.string.download_notice_accept)) } },
        dismissButton = { TextButton(onClick = vm::dismissNotice) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
fun DiscoverArtistScreen(onBack: () -> Unit, vm: DiscoverArtistViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val requestDownload = rememberDownloadRequester(vm)
    ProvideTrackPreview(vm) {
    Column(Modifier.fillMaxSize()) {
        BackTopBar("", onBack)
        when (val s = state) {
            ArtistTracksState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            is ArtistTracksState.Error -> ErrorState(s.message, onRetry = vm::load)
            is ArtistTracksState.Loaded -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        ArtistAvatar(vm.route.name, 168.dp)
                        Spacer(Modifier.height(12.dp))
                        Text(vm.route.name, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                        vm.route.seed?.let {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.discover_because, it),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (s.tracks.isEmpty()) {
                    item { EmptyState(stringResource(R.string.discover_no_results), icon = Icons.Default.Search) }
                } else {
                    item {
                        DownloadAllHeader(
                            title = stringResource(R.string.discover_popular),
                            pending = vm.downloadable(s.tracks).size,
                            onDownloadAll = { requestDownload(s.tracks, null) },
                        )
                    }
                    remoteTracks(s.tracks, statuses, onDownload = { requestDownload(listOf(it), null) }, onPlayLocal = vm::playLocal, numbered = true)
                }
            }
        }
    }
    }
    DownloadNotice(vm)
}

/** Canciones de un mix o lista de YouTube Music, con cabecera grande y «Descargar N». */
@Composable
fun DiscoverPlaylistScreen(onBack: () -> Unit, vm: DiscoverPlaylistViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val requestDownload = rememberDownloadRequester(vm)
    val route = vm.route
    ProvideTrackPreview(vm) {
    Column(Modifier.fillMaxSize()) {
        BackTopBar("", onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    RemoteArtwork(route.artworkUrl, Modifier.size(220.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(
                        if (route.isMix) stringResource(R.string.discover_mix_of, route.title) else route.title, style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                    )
                    route.subtitle?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            when (val s = state) {
                ArtistTracksState.Loading -> item { ShimmerTrackList(rows = 5) }
                is ArtistTracksState.Error -> item { ErrorState(s.message, onRetry = vm::load) }
                is ArtistTracksState.Loaded -> if (s.tracks.isEmpty()) {
                    item { EmptyState(stringResource(R.string.discover_no_results), icon = Icons.Default.Search) }
                } else {
                    item {
                        DownloadAllHeader(
                            title = pluralStringResource(R.plurals.discover_mix_songs, s.tracks.size, s.tracks.size),
                            pending = vm.downloadable(s.tracks).size,
                            onDownloadAll = { requestDownload(s.tracks, route.url) },
                        )
                    }
                    remoteTracks(s.tracks, statuses, onDownload = { requestDownload(listOf(it), route.url) }, onPlayLocal = vm::playLocal)
                }
            }
        }
    }
    }
    DownloadNotice(vm)
}
