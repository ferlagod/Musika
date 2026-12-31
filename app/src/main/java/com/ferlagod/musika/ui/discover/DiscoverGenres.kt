package com.ferlagod.musika.ui.discover

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ferlagod.musika.R
import com.ferlagod.musika.ui.common.ShimmerTrackList
import com.ferlagod.musika.domain.model.DiscoveredItem
import com.ferlagod.musika.domain.model.DownloadStatus
import com.ferlagod.musika.domain.model.RemoteTrack
import com.ferlagod.musika.ui.common.EmptyState
import com.ferlagod.musika.ui.common.SectionHeader
import com.ferlagod.musika.ui.library.genreColor

@Composable
internal fun GenreChipBar(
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
internal fun GenreExploreContent(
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
