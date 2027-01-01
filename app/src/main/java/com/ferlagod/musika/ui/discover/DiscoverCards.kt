package com.ferlagod.musika.ui.discover

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.DiscoveredItem
import com.ferlagod.musika.ui.common.ArtistAvatar
import kotlin.math.abs

/** Menú al mantener pulsado: cada entrada es un texto y lo que hace. */
@Composable
internal fun LongPressMenu(expanded: Boolean, onDismiss: () -> Unit, entries: List<Pair<String, () -> Unit>>) {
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ArtistCard(artist: DiscoveredItem.Artist, onHide: (() -> Unit)? = null, onClick: () -> Unit) {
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
        ArtistAvatar(artist.name, 120.dp, inDiscover = true)
        Spacer(Modifier.height(8.dp))
        Text(
            artist.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2,
            textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
internal fun NameArtistCard(name: String, onClick: () -> Unit) {
    Column(
        Modifier.width(128.dp).clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ArtistAvatar(name, 120.dp, inDiscover = true)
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
internal fun ReleaseCard(release: DiscoveredItem.Album, onHide: () -> Unit, onClick: () -> Unit) {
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
internal fun MixCard(mix: DiscoveredItem.Playlist, onHide: (() -> Unit)? = null, onClick: () -> Unit) {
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
