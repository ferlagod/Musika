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
    var showLyrics by rememberSaveable { mutableStateOf(false) }

    PlayerColors(palette) {
        Column(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(Brush.verticalGradient(0f to palette.primary, 0.6f to palette.secondary, 1f to palette.secondary))
                    // Halo suave del acento arriba a la izquierda: da profundidad sin parecer un degradado plano
                    drawRect(
                        Brush.radialGradient(
                            listOf(palette.accent.copy(alpha = 0.22f), Color.Transparent),
                            center = Offset(size.width * 0.15f, size.height * 0.12f),
                            radius = size.maxDimension * 0.6f,
                        ),
                    )
                }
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
                        SwipeableArtwork(
                            uri = track?.contentUri,
                            isPlaying = state.showPause,
                            onNext = vm::next,
                            onPrevious = vm::previous,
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

            SeekBar(position, state.durationMs, onSeek = vm::seekTo)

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
 * Carátula grande con sombra. Se encoge con un muelle al pausar (como Apple Music) y se arrastra
 * a los lados para pasar a la canción siguiente o anterior (como YouTube Music).
 */
@Composable
private fun SwipeableArtwork(uri: String?, isPlaying: Boolean, onNext: () -> Unit, onPrevious: () -> Unit) {
    val scale by animateFloatAsState(
        if (isPlaying) 1f else 0.84f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "artScale",
    )
    val elevation by animateDpAsState(if (isPlaying) 28.dp else 10.dp, label = "artShadow")
    val offsetX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val thresholdPx = with(LocalDensity.current) { 96.dp.toPx() }

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Box(
            Modifier
                .size(side)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val dx = offsetX.value
                            scope.launch {
                                if (abs(dx) > thresholdPx) {
                                    if (dx < 0) onNext() else onPrevious()
                                    offsetX.snapTo(-dx.coerceIn(-thresholdPx, thresholdPx) * 0.6f)
                                }
                                offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                            }
                        },
                        onDragCancel = { scope.launch { offsetX.animateTo(0f) } },
                    ) { change, drag ->
                        change.consume()
                        scope.launch { offsetX.snapTo(offsetX.value + drag) }
                    }
                }
                .graphicsLayer {
                    translationX = offsetX.value
                    alpha = 1f - (abs(offsetX.value) / (size.width * 1.5f)).coerceIn(0f, 0.6f)
                    scaleX = scale
                    scaleY = scale
                },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(uri, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "art") { u ->
                Artwork(
                    u,
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .shadow(elevation, RoundedCornerShape(14.dp), ambientColor = Color.Black, spotColor = Color.Black),
                    RoundedCornerShape(14.dp),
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
            badge ?: label, style = MaterialTheme.typography.labelSmall, color = if (enabled) tint else tint.copy(alpha = 0.38f),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekBar(position: () -> Long, durationMs: Long, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = durationMs.coerceAtLeast(1)
    val fraction = dragging ?: (position().toFloat() / duration).coerceIn(0f, 1f)
    val sliderColors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.onSurface,
        activeTrackColor = MaterialTheme.colorScheme.onSurface,
        inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
        disabledActiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
        disabledInactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
    )
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Slider(
            value = fraction,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { onSeek((it * duration).toLong()) }
                dragging = null
            },
            enabled = durationMs > 0,
            colors = sliderColors,
            thumb = {
                val size by animateDpAsState(if (dragging != null) 18.dp else 12.dp, label = "thumb")
                Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(size).background(MaterialTheme.colorScheme.onSurface, CircleShape))
                }
            },
            track = { sliderState ->
                SliderDefaults.Track(
                    sliderState = sliderState,
                    modifier = Modifier.height(3.dp),
                    colors = sliderColors,
                    thumbTrackGapSize = 0.dp,
                    drawStopIndicator = null,
                )
            },
        )
        Row(Modifier.fillMaxWidth()) {
            Text(
                formatDuration((fraction * duration).toLong()), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
            )
            Text(formatDuration(durationMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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


@Composable
private fun SyncedLyrics(lyrics: Lyrics.Synced, position: () -> Long, onSeek: (Long) -> Unit) {
    // Solo cambia (y recompone) al pasar de línea, no con cada tic de posición
    val current by remember(lyrics) { derivedStateOf { lyrics.indexAt(position()) } }
    val listState = rememberLazyListState()
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Con el relleno superior de 1/3, desplazarse a la línea la deja a esa altura.
        // No se mueve mientras el usuario arrastra la lista.
        LaunchedEffect(current) {
            if (!dragged && current >= 0) listState.animateScrollToItem(current)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = maxHeight / 3),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(lyrics.lines) { i, line ->
                // Estilo Apple Music: grande, en negrita, alineada a la izquierda; las demás atenuadas
                val active = i == current
                val alpha by animateFloatAsState(if (active) 1f else 0.35f, label = "alpha")
                val scale by animateFloatAsState(if (active) 1.04f else 1f, label = "scale")
                Text(
                    line.text.ifBlank { "♪" },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            this.alpha = alpha
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .clickable { onSeek(line.timeMs) },
                )
            }
        }
    }
}
