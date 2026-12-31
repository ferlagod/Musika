package com.ferlagod.musika.ui.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.DragInteraction
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.material.icons.filled.Cast
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ferlagod.musika.R
import com.ferlagod.musika.ui.common.Artwork
import kotlin.math.abs

@Composable
internal fun TitleRow(
    title: String,
    artist: String,
    album: String?,
    liked: Boolean,
    likeEnabled: Boolean,
    onToggleLike: () -> Unit,
    onDislike: () -> Unit,
    onArtist: () -> Unit,
    onAlbum: () -> Unit,
) {
    // Título, artista y álbum (alineados a la izquierda) con Me gusta a la derecha
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                maxLines = 1, modifier = Modifier.fillMaxWidth().basicMarquee(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    artist, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).clickable(enabled = likeEnabled, onClick = onArtist),
                )
                album?.let {
                    Text(
                        " · $it", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).clickable(onClick = onAlbum),
                    )
                }
            }
        }
        DislikeButton(likeEnabled, onDislike, size = 24.dp)
        Spacer(Modifier.width(4.dp))
        LikeButton(liked, likeEnabled, onToggleLike, size = 28.dp)
    }
}

/** Mini carátula, título y artista sobre la letra. */
@Composable
internal fun CompactHeader(
    artworkUri: String?,
    title: String,
    artist: String,
    liked: Boolean,
    likeEnabled: Boolean,
    onToggleLike: () -> Unit,
    onDislike: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(artworkUri, Modifier.size(52.dp), MaterialTheme.shapes.small)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                maxLines = 1, modifier = Modifier.basicMarquee(),
            )
            Text(
                artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        DislikeButton(likeEnabled, onDislike, size = 24.dp)
        LikeButton(liked, likeEnabled, onToggleLike, size = 24.dp)
    }
}

@Composable
internal fun TopBar(
    queueName: String?,
    onCollapse: () -> Unit,
    onOpenOutput: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    Box(Modifier.fillMaxWidth()) {
        IconButton(onClick = onCollapse, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.action_close))
        }
        Column(
            Modifier.align(Alignment.Center).padding(horizontal = 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.now_playing_from).uppercase(),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            queueName?.let { Text(it, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onOpenOutput) { Icon(Icons.Default.Cast, stringResource(R.string.action_output_switcher)) }
            IconButton(onClick = onOpenMenu) { Icon(Icons.Default.MoreVert, stringResource(R.string.action_more)) }
        }
    }
}

/** Abre el selector nativo de salida de audio de Android (Bluetooth, altavoces en red / Cast). */
internal fun openMediaOutputSwitcher(context: Context) {
    val launched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching {
            context.startActivity(
                Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG")
                    .setPackage("com.android.systemui")
                    .putExtra("package_name", context.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            true
        }.getOrDefault(false)
    } else false
    if (!launched) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/**
 * Carrusel de carátulas sincronizado con la cola: deslizar enseña la carátula anterior o siguiente
 * (con escala y profundidad) y, al soltar, salta a esa pista. Solo hay tres páginas (anterior,
 * actual, siguiente según el orden real con aleatorio), así que da igual el tamaño de la cola.
 * La carátula se encoge con un muelle al pausar, como en Apple Music.
 */
@Composable
internal fun ArtworkPager(pages: ArtworkPages, fallbackUri: String?, isPlaying: Boolean, onSkipTo: (Int) -> Unit) {
    val scale by animateFloatAsState(
        if (isPlaying) 1f else 0.84f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "artScale",
    )
    val elevation by animateDpAsState(if (isPlaying) 28.dp else 10.dp, label = "artShadow")
    val shared = LocalSharedArtwork.current
    DisposableEffect(shared) { onDispose { shared?.clear() } }

    // Lo que se ve y la página en la que está cambian juntos, así no asoma la carátula equivocada
    var shown by remember { mutableStateOf(pages) }
    val pagerState = rememberPagerState(initialPage = pages.currentPage) { shown.pages.size.coerceAtLeast(1) }
    // Solo salta si lo movió el usuario: al cambiar las páginas (p. ej. al activar aleatorio
    // desaparece la anterior) la página asentada cambia sin arrastre y no debe saltar de pista
    var userDragged by remember { mutableStateOf(false) }
    LaunchedEffect(pages) {
        userDragged = false
        shown = pages
        pagerState.scrollToPage(pages.currentPage)
    }
    val latest by rememberUpdatedState(shown)
    LaunchedEffect(pagerState) {
        pagerState.interactionSource.interactions.collect { if (it is DragInteraction.Start) userDragged = true }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            val s = latest
            if (!userDragged) return@collect
            userDragged = false
            if (page != s.currentPage) s.pages.getOrNull(page)?.let { onSkipTo(it.queueIndex) }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        HorizontalPager(
            state = pagerState,
            // Todo el alto disponible: si el carrusel midiera lo que la carátula, recortaría su sombra
            modifier = Modifier.fillMaxSize(),
            pageSpacing = 24.dp,
            beyondViewportPageCount = 1,
            userScrollEnabled = shown.pages.size > 1,
        ) { page ->
            val uri = shown.pages.getOrNull(page)?.uri ?: fallbackUri.takeIf { shown.pages.isEmpty() }
            val isCurrent = page == shown.currentPage
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Artwork(
                    uri,
                    Modifier
                        .size(side)
                        .graphicsLayer {
                            // Profundidad: las vecinas más pequeñas y tenues según se alejan del centro
                            val offset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).let(::abs).coerceIn(0f, 1f)
                            val depth = 1f - 0.16f * offset
                            scaleX = scale * depth
                            scaleY = scale * depth
                            alpha = (1f - 0.45f * offset) * if (!isCurrent || shared?.showFull != false) 1f else 0f
                        }
                        .then(if (isCurrent) Modifier.sharedFullArtwork(shared) else Modifier)
                        .shadow(elevation, MaterialTheme.shapes.large, ambientColor = Color.Black, spotColor = Color.Black),
                    MaterialTheme.shapes.large,
                    iconSize = 96.dp,
                )
            }
        }
    }
}
