package com.ferlagod.musika.ui.library

import com.ferlagod.musika.ui.common.PillChip
import com.ferlagod.musika.ui.common.ArtistAvatar
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R
import com.ferlagod.musika.ui.common.ShimmerTrackList
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.ui.common.AlbumCard
import com.ferlagod.musika.ui.common.EmptyState
import com.ferlagod.musika.ui.common.TrackMenu
import com.ferlagod.musika.ui.common.TrackRow
import com.ferlagod.musika.ui.common.FastScroller
import com.ferlagod.musika.ui.common.fastScrollLetter
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.launch

/** Índices de las sub-pestañas de la biblioteca (para abrirla directamente en una). */
object LibraryPage {
    const val SONGS = 0
    const val PLAYLISTS = 1
    const val ALBUMS = 2
    const val ARTISTS = 3
    const val GENRES = 4
}

/** Navegación que necesitan las pantallas de biblioteca. */
data class LibraryNav(
    val toAlbum: (Long) -> Unit,
    val toArtist: (String) -> Unit,
    val toGenre: (String) -> Unit,
    val toFavorites: () -> Unit = {},
    val toPlaylist: (Long) -> Unit = {},
    val toSettings: () -> Unit,
    val toEditTags: (List<Long>) -> Unit = {},
    val toEditLyrics: (Long) -> Unit = {},
    val toSearch: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(nav: LibraryNav, initialPage: Int = 0, vm: LibraryViewModel = hiltViewModel()) {
    val tabs = listOf(R.string.tab_songs, R.string.tab_playlists, R.string.tab_albums, R.string.tab_artists, R.string.tab_genres)
    val pager = rememberPagerState(initialPage.coerceIn(0, tabs.lastIndex)) { tabs.size }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.logo_musika), null, Modifier.size(36.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold)
                }
            },
            actions = {
                IconButton(onClick = nav.toSearch) { Icon(Icons.Default.Search, stringResource(R.string.search_title)) }
                IconButton(onClick = nav.toSettings) { Icon(Icons.Default.Settings, stringResource(R.string.settings_title)) }
            },
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tabs.forEachIndexed { i, label ->
                PillChip(
                    stringResource(label),
                    selected = pager.currentPage == i,
                    onClick = { scope.launch { pager.animateScrollToPage(i) } },
                )
            }
        }
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            when (page) {
                0 -> SongsTab(vm, nav)
                1 -> PlaylistsTab(vm, nav)
                2 -> AlbumsTab(vm, nav)
                3 -> ArtistsTab(vm, nav)
                else -> GenresTab(vm, nav)
            }
        }
    }
}

@Composable
private fun SongsTab(vm: LibraryViewModel, nav: LibraryNav) {
    val tracks by vm.tracks.collectAsStateWithLifecycle()
    val current by vm.currentTrackId.collectAsStateWithLifecycle()
    val list = tracks ?: return ShimmerTrackList()
    if (list.isEmpty()) return EmptyState(stringResource(R.string.library_empty))
    val menu = trackMenu(vm, nav, list)
    val listState = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), state = listState) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    pluralStringResource(R.plurals.songs_count, list.size, list.size),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { vm.shuffle(list) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.onSurface,
                        contentColor = MaterialTheme.colorScheme.surface,
                    ),
                ) {
                    Icon(Icons.Default.Shuffle, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_shuffle_all))
                }
            }
        }
        itemsIndexed(list, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
            TrackRow(track, onClick = { vm.play(list, index) }, menu = menu, isCurrent = track.id == current)
        }
    }
    // El índice 0 es la cabecera: la pista i está en el índice i + 1
    FastScroller(
        listState,
        label = { i -> list.getOrNull(i - 1)?.let { fastScrollLetter(it.title) } },
        modifier = Modifier.align(Alignment.TopEnd),
    )
    }
}

@Composable
private fun PlaylistsTab(vm: LibraryViewModel, nav: LibraryNav) {
    val favorites by vm.favoriteTracks.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.favorites_title), fontWeight = FontWeight.SemiBold) },
                supportingContent = {
                    Text(
                        stringResource(R.string.playlist_auto) + " · " +
                            pluralStringResource(R.plurals.songs_count, favorites.size, favorites.size),
                    )
                },
                leadingContent = { FavoritesCover(favorites.firstOrNull()) },
                modifier = Modifier.clickable(onClick = nav.toFavorites),
            )
        }
        items(playlists, key = { it.id }) { p ->
            ListItem(
                headlineContent = { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(pluralStringResource(R.plurals.songs_count, p.tracks.size, p.tracks.size)) },
                leadingContent = { PlaylistCover(p.tracks.firstOrNull()) },
                modifier = Modifier.clickable { nav.toPlaylist(p.id) },
            )
        }
        item { com.ferlagod.musika.ui.importer.MusicoletImportCard(Modifier.padding(16.dp)) }
    }
}

@Composable
private fun PlaylistCover(first: LocalTrack?) {
    Box(
        Modifier.size(56.dp).clip(MaterialTheme.shapes.extraSmall).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (first != null) com.ferlagod.musika.ui.common.Artwork(first.contentUri, Modifier.fillMaxSize())
        else Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Portada de Favoritas: la carátula de la última canción con Me gusta, con un corazón encima. */
@Composable
private fun FavoritesCover(latest: LocalTrack?) {
    Box(Modifier.size(56.dp).clip(MaterialTheme.shapes.extraSmall), contentAlignment = Alignment.Center) {
        if (latest != null) {
            com.ferlagod.musika.ui.common.Artwork(latest.contentUri, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
        } else {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primaryContainer))
        }
        Icon(Icons.Default.Favorite, null, tint = Color.White, modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun AlbumsTab(vm: LibraryViewModel, nav: LibraryNav) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    if (albums.isEmpty()) return EmptyState(stringResource(R.string.library_empty))
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(albums, key = { it.id }, contentType = { "album" }) { album -> AlbumCard(album, onClick = { nav.toAlbum(album.id) }) }
    }
}

@Composable
private fun ArtistsTab(vm: LibraryViewModel, nav: LibraryNav) {
    val artists by vm.artists.collectAsStateWithLifecycle()
    if (artists.isEmpty()) return EmptyState(stringResource(R.string.library_empty))
    val listState = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), state = listState) {
        items(artists, key = { it.name.lowercase() }, contentType = { "artist" }) { artist ->
            ListItem(
                headlineContent = { Text(artist.name) },
                supportingContent = {
                    Text(
                        pluralStringResource(R.plurals.albums_count, artist.albumCount, artist.albumCount) + " · " +
                            pluralStringResource(R.plurals.songs_count, artist.trackCount, artist.trackCount),
                    )
                },
                leadingContent = { ArtistAvatar(artist.name, 56.dp) },
                modifier = Modifier.clickable { nav.toArtist(artist.name) },
            )
        }
    }
    FastScroller(
        listState,
        label = { i -> artists.getOrNull(i)?.let { fastScrollLetter(it.name) } },
        modifier = Modifier.align(Alignment.TopEnd),
    )
    }
}

@Composable
private fun GenresTab(vm: LibraryViewModel, nav: LibraryNav) {
    val genres by vm.genres.collectAsStateWithLifecycle()
    if (genres.isEmpty()) return EmptyState(stringResource(R.string.genres_empty), icon = Icons.Default.Category)
    // Mosaico de «Estados de ánimo y géneros»: cada género con su franja de color.
    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(genres, key = { it.name.lowercase() }) { genre ->
            GenreTile(genre.name, genre.trackCount) { nav.toGenre(genre.name) }
        }
    }
}

internal val genreColors = listOf(
    Color(0xFFE53935), Color(0xFFFB8C00), Color(0xFFFDD835), Color(0xFF43A047), Color(0xFF00ACC1),
    Color(0xFF1E88E5), Color(0xFF8E24AA), Color(0xFFD81B60), Color(0xFF6D4C41), Color(0xFF88A562),
)

/** Color estable de un género (el mismo en la lista y en su cabecera). */
internal fun genreColor(name: String): Color = genreColors[kotlin.math.abs(name.lowercase().hashCode()) % genreColors.size]

@Composable
private fun GenreTile(name: String, count: Int, onClick: () -> Unit) {
    val stripe = genreColor(name)
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(6.dp).fillMaxHeight().background(stripe))
        Column(Modifier.padding(horizontal = 12.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                pluralStringResource(R.plurals.songs_count, count, count),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun Initial(name: String) {
    Box(
        Modifier.size(44.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?",
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

/** Menú estándar para una pista dentro de [list]. */
@Composable
fun trackMenu(
    vm: com.ferlagod.musika.ui.common.TrackListViewModel,
    nav: LibraryNav,
    list: List<LocalTrack>,
    showAlbum: Boolean = true,
    showArtist: Boolean = true,
): TrackMenu {
    val liked by vm.likedIds.collectAsStateWithLifecycle()
    return trackMenu(vm, nav, list, liked, showAlbum, showArtist)
}

fun trackMenu(
    vm: com.ferlagod.musika.ui.common.TrackListViewModel,
    nav: LibraryNav,
    list: List<LocalTrack>,
    liked: Set<Long>,
    showAlbum: Boolean = true,
    showArtist: Boolean = true,
) = TrackMenu(
    onPlayNext = { vm.playNext(listOf(it)) },
    onAddToQueue = { vm.addToQueue(listOf(it)) },
    onPlayInNewQueue = { t -> vm.playInNewQueue(list, list.indexOf(t).coerceAtLeast(0)) },
    onGoToAlbum = if (showAlbum) ({ nav.toAlbum(it.albumKey) }) else null,
    onGoToArtist = if (showArtist) ({ nav.toArtist(it.artistNames.first()) }) else null,
    onEditTags = { nav.toEditTags(listOf(it.id)) },
    onEditLyrics = { nav.toEditLyrics(it.id) },
    onToggleLike = { vm.toggleLike(it) },
    isLiked = { it.id in liked },
)

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.titleMedium,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
fun DetailHeaderText(title: String, subtitle: String?, meta: String?, onSubtitleClick: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        subtitle?.let {
            Text(
                it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = if (onSubtitleClick != null) Modifier.clickable(onClick = onSubtitleClick) else Modifier,
            )
        }
        meta?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
