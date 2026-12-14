package com.ferlagod.musika.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.ui.common.AlbumCard
import com.ferlagod.musika.ui.common.Artwork
import com.ferlagod.musika.ui.common.ArtistAvatar
import com.ferlagod.musika.ui.theme.tabular
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.pluralStringResource
import com.ferlagod.musika.ui.library.LibraryPage
import java.util.Calendar
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight

/** Navegación desde Inicio. */
data class HomeNav(
    val toFavorites: () -> Unit,
    val toFolders: () -> Unit,
    val toLibraryPage: (Int) -> Unit,
    val toAlbum: (Long) -> Unit,
    val toQueues: () -> Unit,
    val toSettings: () -> Unit,
    val toSearch: () -> Unit,
    val toArtist: (String) -> Unit,
    val toStats: () -> Unit,
)

/**
 * Inicio: lo que se escuchó hace poco y accesos directos a toda la biblioteca local
 * (carpetas, álbumes, artistas, listas), sin tener que bajar por menús.
 */
@Composable
fun HomeScreen(nav: HomeNav, vm: HomeViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val s = state ?: HomeState()
    val c = s.counts
    val listState = rememberLazyListState()
    val aura = MaterialTheme.colorScheme.primary
    val auraSecond = MaterialTheme.colorScheme.tertiary

    LazyColumn(
        Modifier
            .fillMaxSize()
            // Aura ambiental: dos manchas de color muy suaves arriba que se van con el desplazamiento
            .drawBehind {
                val shift = if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else size.height
                val fade = (1f - shift / (size.height * 0.5f)).coerceIn(0f, 1f)
                if (fade <= 0f) return@drawBehind
                drawCircle(
                    Brush.radialGradient(
                        listOf(aura.copy(alpha = 0.22f * fade), Color.Transparent),
                        center = Offset(size.width * 0.15f, -shift * 0.5f), radius = size.width * 0.95f,
                    ),
                    radius = size.width * 0.95f, center = Offset(size.width * 0.15f, -shift * 0.5f),
                )
                drawCircle(
                    Brush.radialGradient(
                        listOf(auraSecond.copy(alpha = 0.14f * fade), Color.Transparent),
                        center = Offset(size.width * 0.95f, size.width * 0.1f - shift * 0.5f), radius = size.width * 0.7f,
                    ),
                    radius = size.width * 0.7f, center = Offset(size.width * 0.95f, size.width * 0.1f - shift * 0.5f),
                )
            },
        state = listState,
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item { Header(onSettings = nav.toSettings, onSearch = nav.toSearch) }
        item {
            QuickGrid(
                listOf(
                    QuickTile(R.string.favorites_title, Icons.Default.Favorite, pluralStringResource(R.plurals.songs_count, c.favorites, c.favorites), Color(0xFFE0457B), nav.toFavorites),
                    QuickTile(R.string.tab_folders, Icons.Default.Folder, pluralStringResource(R.plurals.folders_count, c.folders, c.folders), Color(0xFFFB8C00), nav.toFolders),
                    QuickTile(R.string.tab_albums, Icons.Default.Album, pluralStringResource(R.plurals.albums_count, c.albums, c.albums), Color(0xFF00ACC1)) { nav.toLibraryPage(LibraryPage.ALBUMS) },
                    QuickTile(R.string.tab_artists, Icons.Default.Person, pluralStringResource(R.plurals.artists_count, c.artists, c.artists), Color(0xFF5C6BC0)) { nav.toLibraryPage(LibraryPage.ARTISTS) },
                    QuickTile(R.string.tab_playlists, Icons.AutoMirrored.Filled.PlaylistPlay, pluralStringResource(R.plurals.playlists_count, c.playlists, c.playlists), Color(0xFF8E24AA)) { nav.toLibraryPage(LibraryPage.PLAYLISTS) },
                    QuickTile(R.string.home_shuffle_all, Icons.Default.Shuffle, pluralStringResource(R.plurals.songs_count, s.libraryTrackCount, s.libraryTrackCount), MaterialTheme.colorScheme.primary, vm::shuffleAll),
                ),
            )
        }
        item { StatsBanner(nav.toStats) }

        if (s.queues.isNotEmpty()) {
            item { HomeSection(stringResource(R.string.home_your_queues), action = stringResource(R.string.home_see_all), onAction = nav.toQueues) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(s.queues, key = { it.id }) { q -> QueueCard(q) { vm.resumeQueue(q.id) } }
                }
            }
        }

        if (s.recentTracks.isNotEmpty()) {
            item { HomeSection(stringResource(R.string.home_recently_played)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(s.recentTracks, key = { _, t -> t.id }) { i, t -> TrackCard(t) { vm.play(s.recentTracks, i) } }
                }
            }
        }

        if (s.recentAlbums.isNotEmpty()) {
            item { HomeSection(stringResource(R.string.home_recent_albums)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(s.recentAlbums, key = { it.id }) { a -> AlbumCard(a, onClick = { nav.toAlbum(a.id) }, modifier = Modifier.width(156.dp)) }
                }
            }
        }

        if (s.mostPlayed.isNotEmpty()) {
            item { HomeSection(stringResource(R.string.home_most_played)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(s.mostPlayed, key = { _, t -> t.id }) { i, t -> TrackCard(t) { vm.play(s.mostPlayed, i) } }
                }
            }
        }

        if (s.favoriteArtists.isNotEmpty()) {
            item { HomeSection(stringResource(R.string.home_favorite_artists)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(s.favoriteArtists, key = { it.name }) { a -> ArtistCard(a) { nav.toArtist(a.name) } }
                }
            }
        }

        if (s.recentlyAdded.isNotEmpty()) {
            item { HomeSection(stringResource(R.string.home_recently_added)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(s.recentlyAdded, key = { _, t -> t.id }) { i, t -> TrackCard(t) { vm.play(s.recentlyAdded, i) } }
                }
            }
        }

        if (s.rediscover.isNotEmpty()) {
            item { HomeSection(stringResource(R.string.home_rediscover), action = stringResource(R.string.action_shuffle), onAction = { vm.shuffle(s.rediscover) }) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(s.rediscover, key = { _, t -> "rd-${t.id}" }) { i, t -> TrackCard(t) { vm.play(s.rediscover, i) } }
                }
            }
        }

        if (state != null && s.recentTracks.isEmpty() && s.queues.isEmpty()) {
            item { EmptyHome(s.libraryTrackCount > 0, onShuffle = vm::shuffleAll) }
        }
    }
}

@Composable
private fun Header(onSettings: () -> Unit, onSearch: () -> Unit) {
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 6..12 -> R.string.home_greeting_morning
            in 13..20 -> R.string.home_greeting_afternoon
            else -> R.string.home_greeting_night
        }
    }
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.logo_musika), null, Modifier.size(34.dp))
        Spacer(Modifier.width(12.dp))
        Text(stringResource(greeting), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = onSearch) { Icon(Icons.Default.Search, stringResource(R.string.search_title)) }
        IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, stringResource(R.string.settings_title)) }
    }
}

private data class QuickTile(val label: Int, val icon: ImageVector, val count: String, val accent: Color, val onClick: () -> Unit)

/** Rejilla 2×3 de accesos directos con acentos propios por categoría. */
@Composable
private fun QuickGrid(tiles: List<QuickTile>) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tile ->
                    Surface(
                        onClick = tile.onClick,
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f).height(58.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.padding(8.dp).size(40.dp).background(tile.accent.copy(alpha = 0.18f), MaterialTheme.shapes.small),
                                contentAlignment = Alignment.Center,
                            ) { Icon(tile.icon, null, tint = tile.accent, modifier = Modifier.size(22.dp)) }
                            Column(Modifier.padding(end = 8.dp)) {
                                Text(
                                    stringResource(tile.label), style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    tile.count, style = MaterialTheme.typography.labelSmall.tabular,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeSection(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 24.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (action != null) {
            Text(
                action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onAction).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun QueueCard(q: HomeQueue, onClick: () -> Unit) {
    Column(Modifier.width(144.dp).clip(MaterialTheme.shapes.medium).clickable(onClick = onClick)) {
        Box {
            Artwork(q.currentTrack.contentUri, Modifier.fillMaxWidth().aspectRatio(1f), MaterialTheme.shapes.medium, iconSize = 40.dp)
            Box(
                Modifier.align(Alignment.BottomEnd).padding(8.dp).size(36.dp)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (q.isActive) Icons.Default.Equalizer else Icons.Default.PlayArrow,
                    stringResource(R.string.action_resume_queue), tint = Color.White, modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            q.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        )
        Text(
            q.currentTrack.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        )
    }
}

@Composable
private fun TrackCard(track: LocalTrack, onClick: () -> Unit) {
    Column(Modifier.width(136.dp).clip(MaterialTheme.shapes.medium).clickable(onClick = onClick)) {
        Artwork(track.contentUri, Modifier.fillMaxWidth().aspectRatio(1f), MaterialTheme.shapes.medium, iconSize = 40.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            track.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        )
        Text(
            track.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        )
    }
}

@Composable
private fun ArtistCard(artist: HomeArtist, onClick: () -> Unit) {
    Column(
        Modifier.width(112.dp).clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ArtistAvatar(artist.name, 104.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            artist.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            pluralStringResource(R.plurals.plays_count, artist.plays, artist.plays),
            style = MaterialTheme.typography.labelSmall.tabular, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
        )
    }
}

@Composable
private fun EmptyHome(hasMusic: Boolean, onShuffle: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Default.MusicNote, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(if (hasMusic) R.string.home_empty else R.string.home_empty_no_music),
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (hasMusic) {
            Spacer(Modifier.height(16.dp))
            androidx.compose.material3.FilledTonalButton(onClick = onShuffle) {
                Icon(Icons.Default.Shuffle, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.home_shuffle_all))
            }
        }
    }
}

/** Acceso a «Tu resumen»: tarjeta ancha con degradado bajo los accesos directos. */
@Composable
private fun StatsBanner(onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val endColor = androidx.compose.ui.graphics.lerp(scheme.primaryContainer, scheme.surfaceContainerHigh, 0.45f)
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(Brush.horizontalGradient(listOf(scheme.primaryContainer, endColor)))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Icon(Icons.Default.Insights, null, tint = scheme.onPrimaryContainer)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.stats_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = scheme.onPrimaryContainer)
            Text(stringResource(R.string.stats_subtitle), style = MaterialTheme.typography.bodySmall, color = scheme.onPrimaryContainer.copy(alpha = 0.8f))
        }
        androidx.compose.material3.Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = scheme.onPrimaryContainer)
    }
}
