package com.ferlagod.musika.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.luminance
import com.ferlagod.musika.ui.theme.tabular
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.Lyrics
import com.ferlagod.musika.domain.model.RepeatMode
import com.ferlagod.musika.domain.playback.SleepTimerState
import com.ferlagod.musika.ui.artwork.ArtworkPalette
import com.ferlagod.musika.ui.common.Artwork
import com.ferlagod.musika.ui.common.formatDuration
import com.ferlagod.musika.ui.common.rememberFolderPicker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val SleepOptionsMinutes = listOf(15, 30, 45, 60, 90)

/**
 * Reproductor a pantalla completa. Fondo con el degradado de la carátula (estilo Apple Music),
 * carátula grande que se encoge al pausar y se desliza a los lados para cambiar de canción, y una
 * barra de accesos directos (letra, temporizador, ecualizador, cola) sin menús escondidos.
 *
 * Se dibuja dentro de [PlayerSheetScaffold]; [onCollapse] lo devuelve al mini-reproductor.
 */
@Composable
fun NowPlayingScreen(
    vm: PlayerViewModel,
    palette: ArtworkPalette,
    onCollapse: () -> Unit,
    onOpenQueue: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenEqualizer: () -> Unit,
    onEditTags: (Long) -> Unit,
    onEditLyrics: (Long) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val track by vm.currentTrack.collectAsStateWithLifecycle()
    val queue by vm.activeQueue.collectAsStateWithLifecycle()
    val liked by vm.isCurrentLiked.collectAsStateWithLifecycle()
    val lyrics by vm.lyrics.collectAsStateWithLifecycle()
    val sleep by vm.sleepTimerState.collectAsStateWithLifecycle()
    // Se lee solo dentro de la barra y la letra: así el resto de la pantalla no se recompone cada 250 ms
    val positionState = vm.positionUpdates().collectAsStateWithLifecycle(state.positionMs)
    val position = { positionState.value }
    val pages by vm.artworkPages.collectAsStateWithLifecycle()
    val quality by vm.qualityLabel.collectAsStateWithLifecycle()
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    PlayerColors(palette) {
        Box(Modifier.fillMaxSize()) {
        ImmersiveBackground(track?.contentUri, palette, isPlaying = state.showPause, dark = dark)
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Asa de arrastre
            Box(
                Modifier.padding(top = 8.dp).size(36.dp, 4.dp)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f), CircleShape),
            )
            TopBar(
                queueName = queue?.name,
                onCollapse = onCollapse,
                onOpenEqualizer = onOpenEqualizer,
                onEditTags = track?.let { t -> { onEditTags(t.id) } },
                onEditLyrics = track?.let { t -> { onEditLyrics(t.id) } },
            )

            // Carátula o letra
            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                AnimatedContent(showLyrics, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "lyrics") { lyricsVisible ->
                    if (lyricsVisible) {
                        LyricsPanel(lyrics, position, onSeek = vm::seekTo, onPickFolder = vm::setLyricsFolder, onWrite = { track?.let { onEditLyrics(it.id) } })
                    } else {
                        ArtworkPager(
                            pages = pages,
                            fallbackUri = track?.contentUri,
                            isPlaying = state.showPause,
                            onSkipTo = vm::skipToIndex,
                        )
                    }
                }
            }

            // Título, artista y álbum (alineados a la izquierda) con Me gusta a la derecha
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        track?.title ?: state.title.orEmpty(),
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        maxLines = 1, modifier = Modifier.fillMaxWidth().basicMarquee(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            track?.artist ?: state.artist.orEmpty(),
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                                .clickable(enabled = track != null) { track?.let { onOpenArtist(it.artistNames.first()) } },
                        )
                        track?.let { t ->
                            Text(
                                " · ${t.album}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false).clickable { onOpenAlbum(t.albumKey) },
                            )
                        }
                    }
                }
                IconButton(onClick = vm::toggleLike, enabled = track != null) {
                    Icon(
                        if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        stringResource(if (liked) R.string.action_unlike else R.string.action_like),
                        modifier = Modifier.size(28.dp),
                    )
                }
            }

            WavySeekBar(position, state.durationMs, isPlaying = state.showPause, onSeek = vm::seekTo) {
                quality?.let { QualityBadge(it) }
            }

            // Controles de transporte
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToggleIcon(Icons.Default.Shuffle, stringResource(R.string.action_shuffle), state.shuffleEnabled, vm::toggleShuffle)
                IconButton(onClick = vm::previous, modifier = Modifier.size(60.dp)) {
                    Icon(Icons.Default.SkipPrevious, stringResource(R.string.action_previous), Modifier.size(42.dp))
                }
                FilledIconButton(
                    onClick = vm::togglePlayPause,
                    modifier = Modifier.size(76.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.onSurface,
                        contentColor = palette.primary,
                    ),
                ) {
                    AnimatedContent(state.showPause, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "playPause") { playing ->
                        Icon(
                            if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                            stringResource(if (playing) R.string.action_pause else R.string.action_play),
                            Modifier.size(42.dp),
                        )
                    }
                }
                IconButton(onClick = vm::next, modifier = Modifier.size(60.dp)) {
                    Icon(Icons.Default.SkipNext, stringResource(R.string.action_next), Modifier.size(42.dp))
                }
                ToggleIcon(
                    if (state.repeatMode == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    stringResource(R.string.action_repeat),
                    state.repeatMode != RepeatMode.OFF,
                    vm::cycleRepeat,
                )
            }

            // Accesos directos (Musicolet): todo a un toque
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                QuickAction(
                    icon = if (showLyrics) Icons.Default.Lyrics else Icons.Outlined.Lyrics,
                    label = stringResource(R.string.action_lyrics),
                    active = showLyrics,
                ) { showLyrics = !showLyrics }
                SleepTimerAction(
                    sleep = sleep,
                    onStart = vm::startSleepTimer,
                    onEndOfTrack = vm::sleepAtEndOfTrack,
                    onCancel = vm::cancelSleepTimer,
                )
                QuickAction(Icons.Default.GraphicEq, stringResource(R.string.action_equalizer), active = false, onClick = onOpenEqualizer)
                QuickAction(
                    Icons.AutoMirrored.Filled.QueueMusic, stringResource(R.string.quick_queue),
                    active = false, enabled = queue != null,
                ) { queue?.let { onOpenQueue(it.id) } }
            }
        }
        }
    }
}

/** Píldora discreta con el formato real del archivo; «Lossless» destaca con borde. */
@Composable
private fun QualityBadge(label: String) {
    val lossless = AudioQuality.isLossless(label)
    val color = MaterialTheme.colorScheme.onSurface
    Text(
        label,
        style = MaterialTheme.typography.labelSmall.tabular,
        fontWeight = if (lossless) FontWeight.Bold else FontWeight.Medium,
        color = color.copy(alpha = if (lossless) 0.95f else 0.75f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .background(color.copy(alpha = 0.12f), MaterialTheme.shapes.extraSmall)
            .then(if (lossless) Modifier.border(1.dp, color.copy(alpha = 0.35f), MaterialTheme.shapes.extraSmall) else Modifier)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/**
 * Sobre el degradado, el texto pasa a blanco (tema oscuro) o casi negro (claro). Se sobrescriben
 * los colores del tema localmente para que los componentes reutilizados se adapten solos.
 */
@Composable
private fun PlayerColors(palette: ArtworkPalette, content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    val dark = base.background.let { (it.red + it.green + it.blue) / 3f } < 0.5f
    val onColor = if (dark) Color.White else Color(0xFF111111)
    MaterialTheme(
        colorScheme = base.copy(
            onSurface = onColor,
            onBackground = onColor,
            onSurfaceVariant = onColor.copy(alpha = 0.68f),
            primary = onColor,
            surfaceContainerHighest = onColor.copy(alpha = 0.12f),
        ),
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides onColor,
            content = content,
        )
    }
}

@Composable
private fun TopBar(
    queueName: String?,
    onCollapse: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onEditTags: (() -> Unit)?,
    onEditLyrics: (() -> Unit)?,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onCollapse) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.action_close)) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(R.string.now_playing_from).uppercase(),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            queueName?.let { Text(it, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Box {
            var menuOpen by remember { mutableStateOf(false) }
            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.action_more)) }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_equalizer)) },
                    leadingIcon = { Icon(Icons.Default.GraphicEq, null) },
                    onClick = { menuOpen = false; onOpenEqualizer() },
                )
                onEditTags?.let { edit ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_edit_tags)) },
                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                        onClick = { menuOpen = false; edit() },
                    )
                }
                onEditLyrics?.let { edit ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_edit_lyrics)) },
                        leadingIcon = { Icon(Icons.Default.Lyrics, null) },
                        onClick = { menuOpen = false; edit() },
                    )
                }
            }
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
private fun ArtworkPager(pages: ArtworkPages, fallbackUri: String?, isPlaying: Boolean, onSkipTo: (Int) -> Unit) {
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
    LaunchedEffect(pages) {
        shown = pages
        pagerState.scrollToPage(pages.currentPage)
    }
    val latest by rememberUpdatedState(shown)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            val s = latest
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

@Composable
private fun QuickAction(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    badge: String? = null,
    onClick: () -> Unit,
) {
    val tint by animateColorAsState(
        if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "quickTint",
    )
    Column(
        Modifier
            .width(76.dp)
            .background(if (active) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f) else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = if (enabled) tint else tint.copy(alpha = 0.38f), modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(
            badge ?: label, style = MaterialTheme.typography.labelSmall.let { if (badge != null) it.tabular else it }, color = if (enabled) tint else tint.copy(alpha = 0.38f),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun SleepTimerAction(
    sleep: SleepTimerState,
    onStart: (Int) -> Unit,
    onEndOfTrack: () -> Unit,
    onCancel: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    // Minutos restantes, refrescados cada segundo solo mientras hay cuenta atrás
    val remaining by produceState<String?>(null, sleep) {
        value = null
        val countdown = sleep as? SleepTimerState.Countdown ?: return@produceState
        while (true) {
            val ms = (countdown.endsAtEpochMs - System.currentTimeMillis()).coerceAtLeast(0)
            value = formatDuration(ms)
            if (ms == 0L) break
            delay(1_000)
        }
    }
    val active = sleep != SleepTimerState.Off
    val endOfTrackLabel = stringResource(R.string.sleep_end_of_track_short)
    Box {
        QuickAction(
            icon = if (active) Icons.Default.Bedtime else Icons.Outlined.Bedtime,
            label = stringResource(R.string.action_sleep_timer),
            active = active,
            badge = remaining ?: if (sleep == SleepTimerState.EndOfTrack) endOfTrackLabel else null,
        ) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                stringResource(R.string.action_sleep_timer), style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            SleepOptionsMinutes.forEach { minutes ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sleep_minutes, minutes)) },
                    onClick = { open = false; onStart(minutes) },
                )
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.sleep_end_of_track)) }, onClick = { open = false; onEndOfTrack() })
            if (active) {
                HorizontalDivider()
                DropdownMenuItem(text = { Text(stringResource(R.string.sleep_off)) }, onClick = { open = false; onCancel() })
            }
        }
    }
}

@Composable
private fun ToggleIcon(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    val tint by animateColorAsState(
        if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        label = "tint",
    )
    Box(contentAlignment = Alignment.BottomCenter) {
        IconButton(onClick = onClick, colors = IconButtonDefaults.iconButtonColors(contentColor = tint)) { Icon(icon, label) }
        // Punto bajo el icono cuando está activo, para que se distinga sin depender solo del color
        if (active) Box(Modifier.padding(bottom = 2.dp).size(4.dp).background(tint, CircleShape))
    }
}

@Composable
private fun LyricsPanel(
    state: LyricsState,
    position: () -> Long,
    onSeek: (Long) -> Unit,
    onPickFolder: (String) -> Unit,
    onWrite: () -> Unit,
) {
    val pickFolder = rememberFolderPicker(onPickFolder)
    when (state) {
        LyricsState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        is LyricsState.NotFound -> Column(
            Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.lyrics_not_found), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            if (!state.hasFolderAccess) {
                Text(
                    stringResource(R.string.lyrics_need_folder), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                FilledTonalButton(onClick = pickFolder) { Text(stringResource(R.string.action_pick_music_folder)) }
            } else {
                Text(
                    stringResource(R.string.lyrics_hint), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onWrite) { Text(stringResource(R.string.action_create_lyrics)) }
        }
        is LyricsState.Loaded -> when (val l = state.lyrics) {
            is Lyrics.Plain -> Text(
                l.text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            )
            is Lyrics.Synced -> SyncedLyrics(l, position, onSeek)
        }
    }
}


/**
 * Letra sincronizada al estilo Apple Music: la línea activa grande y nítida, las demás atenuadas y
 * (Android 12+) desenfocadas según su distancia. Los bordes superior e inferior se funden con el
 * fondo. Al desplazar a mano todo se ve nítido y la letra deja de seguir la canción unos segundos.
 */
@Composable
private fun SyncedLyrics(lyrics: Lyrics.Synced, position: () -> Long, onSeek: (Long) -> Unit) {
    // Solo cambia (y recompone) al pasar de línea, no con cada tic de posición
    val current by remember(lyrics) { derivedStateOf { lyrics.indexAt(position()) } }
    val listState = rememberLazyListState()
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    // Modo manual: mientras arrastra y 3 s después
    var manual by remember { mutableStateOf(false) }
    LaunchedEffect(dragged) {
        if (dragged) manual = true else if (manual) { delay(3_000); manual = false }
    }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    Brush.verticalGradient(0f to Color.Transparent, 0.14f to Color.Black, 0.86f to Color.Black, 1f to Color.Transparent),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        // Con el relleno superior de 1/3, desplazarse a la línea la deja a esa altura
        LaunchedEffect(current, manual) {
            if (!manual && current >= 0) listState.animateScrollToItem(current)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = maxHeight / 3),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(lyrics.lines) { i, line ->
                val active = i == current
                val distance = if (current < 0) 0 else abs(i - current)
                val alpha by animateFloatAsState(if (active || manual) 1f else (0.42f - 0.06f * distance).coerceAtLeast(0.18f), label = "alpha")
                val scale by animateFloatAsState(if (active) 1.04f else 1f, label = "scale")
                val blur by animateDpAsState(
                    if (!BlurLyrics || active || manual) 0.dp else (1.2f * distance.coerceAtMost(4)).dp,
                    label = "blur",
                )
                Text(
                    line.text.ifBlank { "♪" },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            this.alpha = if (manual && !active) 0.75f * alpha else alpha
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .then(if (blur > 0.dp) Modifier.blur(blur, BlurredEdgeTreatment.Unbounded) else Modifier)
                        .clickable { onSeek(line.timeMs) },
                )
            }
        }
    }
}

/** El desenfoque de las líneas inactivas necesita RenderEffect (Android 12+). */
private val BlurLyrics = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
