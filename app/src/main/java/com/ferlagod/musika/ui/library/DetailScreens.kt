package com.ferlagod.musika.ui.library

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.RowScope
import com.ferlagod.musika.ui.common.TrackListViewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.ui.artwork.rememberArtworkPalette
import com.ferlagod.musika.ui.common.ArtistImage
import com.ferlagod.musika.ui.common.MosaicArtwork
import com.ferlagod.musika.ui.common.ShimmerTrackList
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.ferlagod.musika.domain.usecase.PlaylistEdits
import com.ferlagod.musika.ui.common.ActionSheet
import com.ferlagod.musika.ui.common.ActionSheetHeader
import com.ferlagod.musika.ui.common.SelectionBar
import com.ferlagod.musika.ui.common.SheetAction
import com.ferlagod.musika.ui.common.rememberSelection
import com.ferlagod.musika.ui.common.trackBatchActions
import com.ferlagod.musika.ui.playlists.LocalPlaylistPicker
import com.ferlagod.musika.ui.playlists.PlaylistNameDialog
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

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
    val listState = rememberLazyListState()
    val colors = MaterialTheme.colorScheme
    val palette = rememberArtworkPalette(detail?.album?.coverTrackUri, colors.background, colors.background.luminance() < 0.5f)
    val tint = palette.vibrant.takeIf { it != Color.Unspecified } ?: colors.primary
    val d = detail
    val albumMenu = trackMenu(vm, nav, d?.tracks.orEmpty(), showAlbum = false)
    val picker = LocalPlaylistPicker.current
    CollapsingDetailScaffold(
        title = d?.album?.title.orEmpty(),
        onBack = onBack,
        listState = listState,
        actions = {
            d?.let {
                picker?.let { pk ->
                    IconButton(onClick = { pk.open(it.tracks.map { t -> t.id }) }) {
                        Icon(Icons.Default.LibraryAdd, stringResource(R.string.action_add_to_playlist))
                    }
                }
                IconButton(onClick = { nav.toEditTags(it.tracks.map { t -> t.id }) }) {
                    Icon(Icons.Default.Edit, stringResource(R.string.action_edit_album))
                }
            }
        },
    ) {
        if (d == null) {
            item { StatusBarSpacer(); ShimmerTrackList() }
            return@CollapsingDetailScaffold
        }
        val tracks = d.tracks
        val menu = albumMenu
        item(key = "header", contentType = "header") {
            GradientHeader(tint) {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                    Artwork(
                        d.album.coverTrackUri,
                        Modifier
                            .size(232.dp)
                            .shadow(28.dp, MaterialTheme.shapes.large, ambientColor = Color.Black, spotColor = Color.Black),
                        MaterialTheme.shapes.large,
                        iconSize = 64.dp,
                    )
                }
                Spacer(Modifier.height(20.dp))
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
                Spacer(Modifier.height(8.dp))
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

@Composable
fun ArtistScreen(nav: LibraryNav, onBack: () -> Unit, vm: ArtistViewModel = hiltViewModel()) {
    val detail by vm.detail.collectAsStateWithLifecycle()
    val current by vm.currentTrackId.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val d = detail
    val artistMenu = trackMenu(vm, nav, d?.tracks.orEmpty(), showArtist = false)
    CollapsingDetailScaffold(title = d?.name.orEmpty(), onBack = onBack, listState = listState, collapseAfter = HeroHeight - 80.dp) {
        if (d == null) {
            item { StatusBarSpacer(); ShimmerTrackList() }
            return@CollapsingDetailScaffold
        }
        if (d.tracks.isEmpty()) {
            item { StatusBarSpacer(); EmptyState(stringResource(R.string.library_empty)) }
            return@CollapsingDetailScaffold
        }
        val menu = artistMenu
        item(key = "hero", contentType = "hero") {
            ArtistHero(d, listState)
        }
        item(key = "play") {
            PlayButtonsRow(
                onPlay = { vm.play(d.tracks) },
                onShuffle = { vm.shuffle(d.tracks) },
                onNewQueue = { vm.playInNewQueue(d.tracks) },
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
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

/**
 * Cabecera a sangre del artista: su foto ocupa todo el ancho, se desplaza más despacio que la lista
 * (paralaje) y se funde con el fondo por abajo, con el nombre grande encima.
 */
@Composable
private fun ArtistHero(d: ArtistDetail, listState: LazyListState) {
    val background = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth().height(HeroHeight).clipToBounds()) {
        ArtistImage(
            d.name,
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Paralaje: la foto baja a la mitad de velocidad y se aclara al salir
                    val scrolled = listState.headerScrollPx()
                    translationY = scrolled * 0.5f
                    alpha = 1f - (scrolled / size.height).coerceIn(0f, 0.6f)
                },
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.35f), 0.25f to Color.Transparent,
                    0.6f to background.copy(alpha = 0.35f), 1f to background,
                ),
            ),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(
                stringResource(R.string.artist_subtitle).uppercase(),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                d.name, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                pluralStringResource(R.plurals.albums_count, d.albums.size, d.albums.size) + " · " +
                    pluralStringResource(R.plurals.songs_count, d.tracks.size, d.tracks.size),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Cabecera de lista, género o Favoritas: portada, título y datos sobre un degradado temático. */
@Composable
private fun CollectionHeader(
    tint: Color,
    overline: String,
    title: String,
    meta: String,
    cover: @Composable () -> Unit,
    buttons: (@Composable () -> Unit)?,
) {
    GradientHeader(tint) {
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) { cover() }
        Spacer(Modifier.height(20.dp))
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(overline.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (buttons != null) {
            Spacer(Modifier.height(16.dp))
            buttons()
        }
        Spacer(Modifier.height(8.dp))
    }
}

private val CoverModifier = Modifier.size(200.dp)

/** Portada: mosaico con las carátulas de hasta cuatro álbumes distintos. */
private fun mosaicUris(tracks: List<LocalTrack>): List<String> =
    tracks.distinctBy { it.albumKey }.take(4).map { it.contentUri }

@Composable
fun GenreScreen(nav: LibraryNav, onBack: () -> Unit, vm: GenreViewModel = hiltViewModel()) {
    val tracks by vm.tracks.collectAsStateWithLifecycle()
    val current by vm.currentTrackId.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val tint = genreColor(vm.name)
    val menu = trackMenu(vm, nav, tracks)
    CollapsingDetailScaffold(title = vm.name, onBack = onBack, listState = listState) {
        item(key = "header") {
            CollectionHeader(
                tint = tint,
                overline = stringResource(R.string.genre_subtitle),
                title = vm.name,
                meta = pluralStringResource(R.plurals.songs_count, tracks.size, tracks.size),
                cover = {
                    Box(
                        CoverModifier.shadow(20.dp, MaterialTheme.shapes.large).background(
                            Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.55f).compositeOver(Color.Black))),
                            MaterialTheme.shapes.large,
                        ),
                        contentAlignment = Alignment.BottomStart,
                    ) {
                        Text(
                            vm.name, color = Color.White, style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                },
                buttons = {
                    PlayButtonsRow(
                        onPlay = { vm.play(tracks) },
                        onShuffle = { vm.shuffle(tracks) },
                        onNewQueue = { vm.playInNewQueue(tracks) },
                    )
                },
            )
        }
        itemsIndexed(tracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
            TrackRow(track, onClick = { vm.play(tracks, index) }, menu = menu, isCurrent = track.id == current)
        }
    }
}

/** Tono de Favoritas: rosa intenso, como el corazón. */
private val FavoritesTint = Color(0xFFE0457B)

@Composable
fun FavoritesScreen(nav: LibraryNav, onBack: () -> Unit, vm: FavoritesViewModel = hiltViewModel()) {
    val loaded by vm.tracks.collectAsStateWithLifecycle()
    val current by vm.currentTrackId.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val title = stringResource(R.string.favorites_title)
    val favMenu = trackMenu(vm, nav, loaded.orEmpty())
    val selection = rememberSelection<Long>()
    LaunchedEffect(loaded) { loaded?.let { l -> selection.retain(l.mapTo(HashSet()) { it.id }) } }
    val selected = { loaded.orEmpty().filter { selection.isSelected(it.id) } }
    val batch = trackBatchActions(
        vm, selected, nav.toEditTags, selection::clear,
        removeLabel = stringResource(R.string.action_remove_from_favorites),
        onRemove = vm::unlike,
    )
    CollapsingDetailScaffold(
        title = title, onBack = onBack, listState = listState,
        topBarOverride = if (selection.active) ({
            SelectionBar(selection.count, selection::clear, { selection.selectAll(loaded.orEmpty().map { it.id }) }, batch)
        }) else null,
    ) {
        val tracks = loaded
        if (tracks == null) {
            item { StatusBarSpacer(); ShimmerTrackList() }
            return@CollapsingDetailScaffold
        }
        val menu = favMenu
        item(key = "header") {
            CollectionHeader(
                tint = FavoritesTint,
                overline = stringResource(R.string.favorites_subtitle),
                title = title,
                meta = pluralStringResource(R.plurals.songs_count, tracks.size, tracks.size),
                cover = {
                    val uris = mosaicUris(tracks)
                    if (uris.size >= 4) {
                        MosaicArtwork(uris, CoverModifier.shadow(20.dp, MaterialTheme.shapes.large))
                    } else {
                        Box(
                            CoverModifier.shadow(20.dp, MaterialTheme.shapes.large).background(
                                Brush.linearGradient(listOf(FavoritesTint, Color(0xFF7B1FA2))), MaterialTheme.shapes.large,
                            ),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Default.Favorite, null, tint = Color.White, modifier = Modifier.size(84.dp)) }
                    }
                },
                buttons = if (tracks.isEmpty()) null else {
                    {
                        PlayButtonsRow(
                            onPlay = { vm.play(tracks) },
                            onShuffle = { vm.shuffle(tracks) },
                            onNewQueue = { vm.playInNewQueue(tracks) },
                        )
                    }
                },
            )
        }
        if (tracks.isEmpty()) {
            item { EmptyState(stringResource(R.string.favorites_empty), icon = Icons.Default.FavoriteBorder, modifier = Modifier.height(240.dp)) }
        }
        itemsIndexed(tracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
            TrackRow(
                track,
                onClick = { if (selection.active) selection.toggle(track.id) else vm.play(tracks, index) },
                menu = menu,
                isCurrent = track.id == current,
                selected = selection.isSelected(track.id),
                selectionMode = selection.active,
                onLongClick = { selection.toggle(track.id) },
            )
        }
    }
}

/** Pista de una lista con una clave estable aunque la canción esté repetida. */
private data class PlaylistEntry(val key: String, val track: LocalTrack)

private fun entriesOf(tracks: List<LocalTrack>): List<PlaylistEntry> {
    val seen = HashMap<Long, Int>()
    return tracks.map { t ->
        val n = seen.merge(t.id, 1, Int::plus)!!
        PlaylistEntry("t:${t.id}#$n", t)
    }
}

@Composable
fun PlaylistScreen(nav: LibraryNav, onBack: () -> Unit, vm: PlaylistViewModel = hiltViewModel()) {
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val current by vm.currentTrackId.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val p = playlist
    val tint = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val playlistMenu = trackMenu(vm, nav, p?.tracks.orEmpty()).copy(onRemove = { vm.remove(it) }, removeLabel = R.string.action_remove_from_playlist)
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        uri?.let { vm.exportTo(it.toString()) }
    }

    // Copia local para que el arrastre sea fluido; se rehace cuando cambia la lista guardada
    var entries by remember(p?.tracks) { mutableStateOf(entriesOf(p?.tracks.orEmpty())) }
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        val fromIndex = entries.indexOfFirst { it.key == from.key }
        val toIndex = entries.indexOfFirst { it.key == to.key }
        // Solo entre canciones: la cabecera no se mueve
        if (fromIndex >= 0 && toIndex >= 0) entries = PlaylistEdits.move(entries, fromIndex, toIndex)
    }

    val selection = rememberSelection<String>()
    LaunchedEffect(entries) { selection.retain(entries.mapTo(HashSet()) { it.key }) }
    val selectedTracks = { entries.filter { selection.isSelected(it.key) }.map { it.track } }
    val batch = trackBatchActions(
        vm, selectedTracks, nav.toEditTags, selection::clear,
        removeLabel = stringResource(R.string.action_remove_from_playlist),
        onRemove = vm::removeAll,
    )

    CollapsingDetailScaffold(
        title = p?.name.orEmpty(),
        onBack = onBack,
        listState = listState,
        actions = {
            IconButton(onClick = { menuOpen = true }, enabled = p != null) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.action_more))
            }
        },
        topBarOverride = if (selection.active) ({
            SelectionBar(selection.count, selection::clear, { selection.selectAll(entries.map { it.key }) }, batch)
        }) else null,
    ) {
        if (p == null) {
            item { StatusBarSpacer(); ShimmerTrackList() }
            return@CollapsingDetailScaffold
        }
        val tracks = p.tracks
        val menu = playlistMenu
        item(key = "header") {
            CollectionHeader(
                tint = tint,
                overline = stringResource(R.string.playlist_subtitle),
                title = p.name,
                meta = pluralStringResource(R.plurals.songs_count, tracks.size, tracks.size) +
                    (if (p.missingCount > 0) " · " + pluralStringResource(R.plurals.playlist_missing, p.missingCount, p.missingCount) else "") +
                    (if (tracks.isNotEmpty()) " · " + formatTotal(tracks.sumOf { it.durationMs }) else ""),
                cover = { MosaicArtwork(mosaicUris(tracks), CoverModifier.shadow(20.dp, MaterialTheme.shapes.large)) },
                buttons = if (tracks.isEmpty()) null else {
                    {
                        PlayButtonsRow(
                            onPlay = { vm.play(tracks) },
                            onShuffle = { vm.shuffle(tracks) },
                            onNewQueue = { vm.playInNewQueue(tracks) },
                        )
                    }
                },
            )
        }
        if (tracks.isEmpty()) {
            item(key = "empty") {
                EmptyState(stringResource(R.string.playlist_empty), icon = Icons.Default.LibraryAdd, modifier = Modifier.height(240.dp))
            }
        }
        itemsIndexed(entries, key = { _, e -> e.key }, contentType = { _, _ -> "track" }) { index, entry ->
            ReorderableItem(reorder, key = entry.key) { dragging ->
                val elevation by animateDpAsState(if (dragging) 8.dp else 0.dp, label = "dragElevation")
                Surface(color = Color.Transparent, shadowElevation = elevation, tonalElevation = elevation) {
                    TrackRow(
                        entry.track,
                        onClick = {
                            if (selection.active) selection.toggle(entry.key)
                            else vm.play(entries.map { it.track }, index)
                        },
                        menu = menu,
                        isCurrent = entry.track.id == current,
                        selected = selection.isSelected(entry.key),
                        selectionMode = selection.active,
                        onLongClick = { selection.toggle(entry.key) },
                        trailing = {
                            IconButton(
                                onClick = {},
                                modifier = Modifier.draggableHandle(
                                    onDragStarted = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                                    onDragStopped = { vm.reorder(entries.map { it.track.id }) },
                                ),
                            ) { Icon(Icons.Default.DragHandle, stringResource(R.string.action_reorder)) }
                        },
                    )
                }
            }
        }
    }
    if (menuOpen && p != null) {
        ActionSheet(
            onDismiss = { menuOpen = false },
            header = { ActionSheetHeader(p.tracks.firstOrNull()?.contentUri, p.name, pluralStringResource(R.plurals.songs_count, p.tracks.size, p.tracks.size)) },
        ) {
            SheetAction(Icons.Default.Edit, stringResource(R.string.action_rename_playlist), onClick = { menuOpen = false; renaming = true })
            SheetAction(Icons.Default.FileDownload, stringResource(R.string.action_export_m3u), onClick = {
                menuOpen = false
                export.launch(safeFileName(p.name) + ".m3u")
            })
            SheetAction(Icons.Default.Delete, stringResource(R.string.action_delete_playlist), onClick = { menuOpen = false; confirmDelete = true })
        }
    }
    if (renaming && p != null) {
        PlaylistNameDialog(
            title = stringResource(R.string.action_rename_playlist),
            initial = p.name,
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = { renaming = false; vm.rename(it) },
            onDismiss = { renaming = false },
        )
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

/** Nombre de archivo válido en cualquier sistema (sin `/ \\ : * ? " < > |`). */
private fun safeFileName(name: String): String =
    name.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().ifEmpty { "Lista" }

@Composable
fun SmartPlaylistScreen(nav: LibraryNav, onBack: () -> Unit, vm: SmartPlaylistViewModel = hiltViewModel()) {
    val loaded by vm.tracks.collectAsStateWithLifecycle()
    val current by vm.currentTrackId.collectAsStateWithLifecycle()
    val (titleRes, icon, tint) = smartPlaylistMeta(vm.kind)
    SmartPlaylistDetail(stringResource(titleRes), icon, tint, loaded, current, vm, nav, onBack)
}

/** Pantalla de una lista inteligente, sea de las de siempre o creada por el usuario. */
@Composable
internal fun SmartPlaylistDetail(
    title: String,
    icon: ImageVector,
    tint: Color,
    loaded: List<LocalTrack>?,
    current: Long?,
    vm: TrackListViewModel,
    nav: LibraryNav,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val listState = rememberLazyListState()
    val menu = trackMenu(vm, nav, loaded.orEmpty())
    CollapsingDetailScaffold(title = title, onBack = onBack, listState = listState, actions = actions) {
        val tracks = loaded
        if (tracks == null) {
            item { StatusBarSpacer(); ShimmerTrackList() }
            return@CollapsingDetailScaffold
        }
        item(key = "header") {
            CollectionHeader(
                tint = tint,
                overline = stringResource(R.string.playlist_auto),
                title = title,
                meta = pluralStringResource(R.plurals.songs_count, tracks.size, tracks.size) +
                    (if (tracks.isNotEmpty()) " · " + formatTotal(tracks.sumOf { it.durationMs }) else ""),
                cover = {
                    val uris = mosaicUris(tracks)
                    if (uris.size >= 4) {
                        MosaicArtwork(uris, CoverModifier.shadow(20.dp, MaterialTheme.shapes.large))
                    } else {
                        Box(
                            CoverModifier.shadow(20.dp, MaterialTheme.shapes.large).background(
                                Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.55f).compositeOver(Color.Black))),
                                MaterialTheme.shapes.large,
                            ),
                            contentAlignment = Alignment.Center,
                        ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(84.dp)) }
                    }
                },
                buttons = if (tracks.isEmpty()) null else {
                    {
                        PlayButtonsRow(
                            onPlay = { vm.play(tracks) },
                            onShuffle = { vm.shuffle(tracks) },
                            onNewQueue = { vm.playInNewQueue(tracks) },
                        )
                    }
                },
            )
        }
        if (tracks.isEmpty()) {
            item { EmptyState(stringResource(R.string.smart_playlist_empty), icon = icon, modifier = Modifier.height(240.dp)) }
        }
        itemsIndexed(tracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
            TrackRow(track, onClick = { vm.play(tracks, index) }, menu = menu, isCurrent = track.id == current)
        }
    }
}
