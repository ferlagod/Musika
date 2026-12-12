package com.ferlagod.musika.ui.common

import androidx.compose.foundation.background
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material.icons.filled.LibraryAdd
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.Album
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.ui.artwork.TrackArtwork
import com.ferlagod.musika.ui.theme.tabular
import com.ferlagod.musika.ui.playlists.LocalPlaylistPicker

/** Carátula incrustada de [trackUri]; si no la hay, se ve el icono de nota musical. */
@Composable
fun Artwork(
    trackUri: String?,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.extraSmall,
    iconSize: Dp = 24.dp,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Default.MusicNote, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(iconSize),
        )
        if (trackUri != null) {
            AsyncImage(
                model = TrackArtwork(trackUri),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Callbacks del menú contextual de una pista. Los nulos no se muestran. */
data class TrackMenu(
    val onPlayNext: (LocalTrack) -> Unit,
    val onAddToQueue: (LocalTrack) -> Unit,
    val onPlayInNewQueue: ((LocalTrack) -> Unit)? = null,
    val onGoToAlbum: ((LocalTrack) -> Unit)? = null,
    val onGoToArtist: ((LocalTrack) -> Unit)? = null,
    val onRemove: ((LocalTrack) -> Unit)? = null,
    val onEditTags: ((LocalTrack) -> Unit)? = null,
    val onEditLyrics: ((LocalTrack) -> Unit)? = null,
    val onToggleLike: ((LocalTrack) -> Unit)? = null,
    val isLiked: (LocalTrack) -> Boolean = { false },
    @param:androidx.annotation.StringRes val removeLabel: Int = R.string.action_remove_from_queue,
)

/** Deslizar filas de canciones para añadirlas a la cola (Ajustes → Gestos). */
val LocalSwipeToQueue = staticCompositionLocalOf { true }

/** Recorrido a partir del cual soltar la fila lanza la acción. */
private val SwipeThreshold = 88.dp

/**
 * Fila de canción. Con [menu], deslizar a la derecha la pone a continuación y a la izquierda la
 * añade a la cola (si [LocalSwipeToQueue] lo permite). En modo selección muestra la marca y
 * [onClick] debe alternar la selección; la pulsación larga ([onLongClick]) la inicia.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: LocalTrack,
    onClick: () -> Unit,
    menu: TrackMenu?,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    leadingNumber: Int? = null,
    subtitle: String = "${track.artist} • ${track.album}",
    trailing: @Composable (() -> Unit)? = null,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val color = if (isCurrent) colors.primary else colors.onSurface
    val playing = LocalPlaybackActive.current
    val haptic = LocalHapticFeedback.current
    val swipeMenu = menu?.takeIf { !selectionMode && LocalSwipeToQueue.current }
    val swipe = remember { SwipeState() }
    val rowBackground by animateColorAsState(
        when {
            selected -> colors.secondaryContainer
            isCurrent -> colors.primary.copy(alpha = 0.08f)
            else -> Color.Transparent
        },
        label = "rowBg",
    )

    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(MaterialTheme.shapes.medium)
            .then(swipeMenu?.let { Modifier.swipeToQueue(swipe, track, it) } ?: Modifier),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = swipe.offset }
                .background(rowBackground)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick?.let { long ->
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            long()
                        }
                    },
                )
                .padding(start = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingNumber != null) {
                Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
                    when {
                        selectionMode -> SelectionCheck(selected)
                        isCurrent -> PlayingBars(playing, color, Modifier.size(16.dp))
                        else -> Text(
                            text = leadingNumber.toString(),
                            style = MaterialTheme.typography.bodyMedium.tabular,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                Box(contentAlignment = Alignment.Center) {
                    Artwork(track.contentUri, Modifier.size(52.dp))
                    if (isCurrent && !selectionMode) {
                        Box(
                            Modifier.size(52.dp).clip(MaterialTheme.shapes.extraSmall).background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center,
                        ) { PlayingBars(playing, Color.White, Modifier.size(20.dp)) }
                    }
                    if (selectionMode) SelectionCheck(selected, Modifier.align(Alignment.BottomEnd).padding(2.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.title, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                )
                Text(
                    subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            if (menu?.isLiked?.invoke(track) == true) {
                Icon(
                    Icons.Default.Favorite, stringResource(R.string.action_liked),
                    tint = colors.primary, modifier = Modifier.size(16.dp),
                )
            }
            Text(
                formatDuration(track.durationMs),
                style = MaterialTheme.typography.labelSmall.tabular,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            if (!selectionMode) trailing?.invoke()
            if (menu != null && !selectionMode) TrackMenuButton(track, menu) else Spacer(Modifier.width(12.dp))
        }
    }
}

/** Desplazamiento horizontal de la fila mientras se desliza (se lee solo al dibujar). */
private class SwipeState {
    var offset by mutableFloatStateOf(0f)
}

/**
 * Gesto de deslizar: fondo de color que crece con el recorrido, icono que «salta» y vibración al
 * cruzar el umbral. El desplazamiento se lee solo en dibujo: deslizar no recompone la fila.
 */
@Composable
private fun Modifier.swipeToQueue(state: SwipeState, track: LocalTrack, menu: TrackMenu): Modifier {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val threshold = with(density) { SwipeThreshold.toPx() }
    val next = rememberVectorPainter(Icons.AutoMirrored.Filled.PlaylistPlay)
    val queue = rememberVectorPainter(Icons.AutoMirrored.Filled.PlaylistAdd)
    val nextColor = MaterialTheme.colorScheme.primary
    val nextOn = MaterialTheme.colorScheme.onPrimary
    val queueColor = MaterialTheme.colorScheme.tertiary
    val queueOn = MaterialTheme.colorScheme.onTertiary
    var armed by remember { mutableIntStateOf(0) }
    val drag = rememberDraggableState { delta ->
        val current = state.offset
        // Pasado el umbral, el gesto se endurece: se nota que ya está «cargado»
        val resist = if (kotlin.math.abs(current) > threshold) 0.35f else 1f
        state.offset = (current + delta * resist).coerceIn(-threshold * 2f, threshold * 2f)
        val nowArmed = when {
            state.offset >= threshold -> 1
            state.offset <= -threshold -> -1
            else -> 0
        }
        if (nowArmed != armed) {
            if (nowArmed != 0) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            armed = nowArmed
        }
    }
    return this
        .drawBehind {
            val x = state.offset
            if (x == 0f) return@drawBehind
            val progress = (kotlin.math.abs(x) / threshold).coerceIn(0f, 1f)
            val right = x > 0
            val bg = if (right) nextColor else queueColor
            val fg = if (right) nextOn else queueOn
            val left = if (right) 0f else size.width + x
            val width = kotlin.math.abs(x)
            drawRect(bg.copy(alpha = 0.35f + 0.65f * progress), topLeft = Offset(left, 0f), size = Size(width, size.height))
            val iconPx = 24.dp.toPx() * (if (progress >= 1f) 1.2f else 0.85f + 0.15f * progress)
            val margin = 20.dp.toPx()
            clipRect(left, 0f, left + width, size.height) {
                translate(
                    left = if (right) margin else size.width - margin - iconPx,
                    top = (size.height - iconPx) / 2f,
                ) {
                    with(if (right) next else queue) {
                        draw(Size(iconPx, iconPx), alpha = progress, colorFilter = ColorFilter.tint(fg))
                    }
                }
            }
        }
        .draggable(
            state = drag,
            orientation = Orientation.Horizontal,
            onDragStopped = {
                val fired = armed
                armed = 0
                when (fired) {
                    1 -> menu.onPlayNext(track)
                    -1 -> menu.onAddToQueue(track)
                }
                animate(state.offset, 0f, animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f)) { v, _ -> state.offset = v }
            },
        )
}

/** Botón «más» de una pista: abre sus acciones en una hoja inferior. */
@Composable
fun TrackMenuButton(track: LocalTrack, menu: TrackMenu) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.action_more)) }
    if (open) {
        TrackActionSheet(track, menu, onDismiss = { open = false })
    }
}

@Composable
fun TrackActionSheet(track: LocalTrack, menu: TrackMenu, onDismiss: () -> Unit) {
    ActionSheet(
        onDismiss = onDismiss,
        header = { ActionSheetHeader(track.contentUri, track.title, "${track.artist} • ${track.album}") },
    ) {
        @Composable
        fun action(label: Int, icon: ImageVector, action: (LocalTrack) -> Unit) =
            SheetAction(icon, stringResource(label), onClick = { onDismiss(); action(track) })
        menu.onToggleLike?.let {
            if (menu.isLiked(track)) action(R.string.action_unlike, Icons.Default.Favorite, it)
            else action(R.string.action_like, Icons.Default.FavoriteBorder, it)
        }
        action(R.string.action_play_next, Icons.AutoMirrored.Filled.PlaylistPlay, menu.onPlayNext)
        action(R.string.action_add_to_queue, Icons.AutoMirrored.Filled.PlaylistAdd, menu.onAddToQueue)
        LocalPlaylistPicker.current?.let { picker ->
            action(R.string.action_add_to_playlist, Icons.Default.LibraryAdd) { picker.open(listOf(it.id)) }
        }
        menu.onPlayInNewQueue?.let { action(R.string.action_play_in_new_queue, Icons.Default.AddToQueue, it) }
        menu.onGoToAlbum?.let { action(R.string.action_go_to_album, Icons.Default.Album, it) }
        menu.onGoToArtist?.let { action(R.string.action_go_to_artist, Icons.Default.Person, it) }
        menu.onRemove?.let { action(menu.removeLabel, Icons.AutoMirrored.Filled.QueueMusic, it) }
        menu.onEditTags?.let { action(R.string.action_edit_tags, Icons.Default.Edit, it) }
        menu.onEditLyrics?.let { action(R.string.action_edit_lyrics, Icons.Default.Lyrics, it) }
    }
}

/**
 * Reproducir / Aleatorio / En cola nueva, en cabeceras de álbum, artista, carpeta...
 * Como en YouTube Music: el botón principal en blanco (o negro en tema claro) y los demás redondos.
 */
@Composable
fun PlayButtonsRow(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onNewQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIconButton(Icons.Default.Shuffle, stringResource(R.string.action_shuffle), onShuffle)
        Button(
            onClick = onPlay,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.onSurface,
                contentColor = MaterialTheme.colorScheme.surface,
            ),
            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
        ) {
            Icon(Icons.Default.PlayArrow, null, Modifier.size(24.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.action_play), maxLines = 1, style = MaterialTheme.typography.titleSmall)
        }
        RoundIconButton(Icons.Default.AddToQueue, stringResource(R.string.action_new_queue_short), onNewQueue)
    }
}

/** Botón circular gris con icono, como los secundarios de YouTube Music. */
@Composable
fun RoundIconButton(icon: ImageVector, label: String, onClick: () -> Unit, size: Dp = 48.dp) {
    FilledIconButton(
        onClick = onClick,
        modifier = Modifier.size(size),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) { Icon(icon, label) }
}

/**
 * Cabecera de sección: texto pequeño gris encima (opcional) y título grande en negrita, con una
 * acción a la derecha, como las filas de la portada de YouTube Music.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    overline: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 20.dp, bottom = 12.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f)) {
            overline?.let {
                Text(
                    it.uppercase(), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        action?.invoke()
    }
}

/** Píldora de filtro: gris sin seleccionar, blanca (negra en tema claro) seleccionada. */
@Composable
fun PillChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val bg = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHighest
    val fg = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
    Box(
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun AlbumCard(
    album: Album,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val bg by animateColorAsState(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, label = "albumSel")
    Column(
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(bg)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick?.let { long -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); long() } },
            )
            .padding(6.dp),
    ) {
        Box {
            Artwork(album.coverTrackUri, Modifier.fillMaxWidth().aspectRatio(1f), MaterialTheme.shapes.small, iconSize = 40.dp)
            if (selectionMode) SelectionCheck(selected, Modifier.align(Alignment.TopEnd).padding(8.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(album.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            album.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier, icon: ImageVector = Icons.Default.MusicNote) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** `3:07` o `1:02:03`. */
fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** `45 min` o `2 h 5 min`, para totales de álbum o cola. */
fun formatTotal(ms: Long): String {
    val minutes = (ms / 60_000).coerceAtLeast(0)
    return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
}
