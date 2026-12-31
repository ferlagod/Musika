package com.ferlagod.musika.ui.discover

import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import com.ferlagod.musika.data.discover.PreviewState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.DownloadStatus
import com.ferlagod.musika.domain.model.RemoteTrack
import com.ferlagod.musika.ui.common.formatDuration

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

@Composable
internal fun DownloadAllHeader(title: String, pending: Int, onDownloadAll: () -> Unit) {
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
