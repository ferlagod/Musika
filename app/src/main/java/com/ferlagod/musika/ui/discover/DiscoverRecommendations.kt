package com.ferlagod.musika.ui.discover

import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.VisibilityOff
import com.ferlagod.musika.domain.model.HiddenRecommendation
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ferlagod.musika.R
import com.ferlagod.musika.ui.common.ShimmerTrackList
import com.ferlagod.musika.domain.model.DiscoveredItem
import com.ferlagod.musika.domain.model.DownloadStatus
import com.ferlagod.musika.domain.model.RemoteTrack
import com.ferlagod.musika.ui.common.EmptyState
import com.ferlagod.musika.ui.common.SectionHeader

/** Acciones de «No me interesa» de la pantalla principal de Descubrir. */
class HideActions(
    val artist: (String) -> Unit,
    val item: (DiscoveredItem) -> Unit,
    val track: (RemoteTrack) -> Unit,
)

@Composable
internal fun HiddenDialog(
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
internal fun Recommendations(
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
    // Las secciones llegan por partes y algunas van encima de las que ya se ven: mientras no se haya
    // tocado la lista se queda arriba, para que no aparezcan escondidas
    val listState = rememberLazyListState()
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    var touched by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(dragged) { if (dragged) touched = true }
    LaunchedEffect(groups, mixes, genrePlaylists, newTracks, newReleases) { if (!touched) listState.scrollToItem(0) }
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
        else -> LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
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

private const val NEW_TRACKS_PREVIEW = 8
