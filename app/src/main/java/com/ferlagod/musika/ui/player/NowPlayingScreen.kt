package com.ferlagod.musika.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Share
import com.ferlagod.musika.data.playback.LongTrackPositions
import androidx.compose.ui.platform.LocalContext
import com.ferlagod.musika.ui.common.ActionSheet
import com.ferlagod.musika.ui.common.ActionSheetHeader
import com.ferlagod.musika.ui.common.SheetAction
import com.ferlagod.musika.ui.theme.readableAccent
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.Speed
import com.ferlagod.musika.domain.playback.AbRepeat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.DislikeAction
import com.ferlagod.musika.domain.model.Lyrics
import com.ferlagod.musika.ui.artwork.ArtworkPalette
import kotlinx.coroutines.launch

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
    isVisible: Boolean = true,
    onCollapse: () -> Unit,
    onOpenAllQueues: () -> Unit,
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
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showSpeed by rememberSaveable { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var confirmDislike by rememberSaveable { mutableStateOf(false) }
    val dislikeAction by vm.dislikeAction.collectAsStateWithLifecycle()
    val ab by vm.abRepeat.collectAsStateWithLifecycle()
    val lyricsSearching by vm.lyricsSearching.collectAsStateWithLifecycle()
    val lyricsOffsetMs by vm.lyricsOffsetMs.collectAsStateWithLifecycle()
    val shareScope = rememberCoroutineScope()
    val appScheme = MaterialTheme.colorScheme
    val dark = appScheme.background.luminance() < 0.5f
    // Acento de la carátula para los estados activos, aclarado u oscurecido hasta que contraste
    val accent = readableAccent(palette.accent, dark)
    val picker = com.ferlagod.musika.ui.playlists.LocalPlaylistPicker.current
    val context = LocalContext.current
    val animationsActive = isVisible && !showQueue && !showSpeed && !showMenu
    val onRequestDislike = {
        if (dislikeAction == DislikeAction.DELETE) confirmDislike = true else vm.dislike()
    }

    PlayerColors(palette) {
        CompositionLocalProvider(LocalPlayerAccent provides accent) {
        Box(Modifier.fillMaxSize()) {
            ImmersiveBackground(track?.contentUri, palette, isPlaying = state.showPause, dark = dark, animate = animationsActive)

            val topBar: @Composable () -> Unit = {
                TopBar(
                    queueName = queue?.name,
                    onCollapse = onCollapse,
                    onOpenOutput = { openMediaOutputSwitcher(context) },
                    onOpenMenu = { showMenu = true },
                )
            }
            val artwork: @Composable () -> Unit = {
                ArtworkPager(pages = pages, fallbackUri = track?.contentUri, isPlaying = state.showPause, onSkipTo = vm::skipToIndex)
            }
            val lyricsPanel: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier) {
                    // Cabecera compacta: con la letra a la vista la carátula grande no está
                    CompactHeader(
                        artworkUri = track?.contentUri,
                        title = track?.title ?: state.title.orEmpty(),
                        artist = track?.artist ?: state.artist.orEmpty(),
                        liked = liked,
                        likeEnabled = track != null,
                        onToggleLike = vm::toggleLike,
                        onDislike = onRequestDislike,
                    )
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        LyricsPanel(
                            state = lyrics,
                            position = position,
                            offsetMs = lyricsOffsetMs,
                            onAdjustOffset = vm::adjustLyricsOffset,
                            onResetOffset = vm::resetLyricsOffset,
                            onSeek = vm::seekTo,
                            onPickFolder = vm::setLyricsFolder,
                            onWrite = { track?.let { onEditLyrics(it.id) } },
                            searching = lyricsSearching,
                            onDownload = vm::downloadLyrics,
                            onShareLines = { lines ->
                                shareScope.launch {
                                    ShareCard.share(
                                        context = context,
                                        title = track?.title ?: state.title.orEmpty(),
                                        artist = track?.artist ?: state.artist.orEmpty(),
                                        artworkUri = track?.contentUri,
                                        palette = palette,
                                        lines = lines,
                                    )
                                }
                            },
                        )
                    }
                }
            }
            val titleRow: @Composable () -> Unit = {
                TitleRow(
                    title = track?.title ?: state.title.orEmpty(),
                    artist = track?.artist ?: state.artist.orEmpty(),
                    album = track?.album,
                    liked = liked,
                    likeEnabled = track != null,
                    onToggleLike = vm::toggleLike,
                    onDislike = onRequestDislike,
                    onArtist = { track?.let { onOpenArtist(it.artistNames.first()) } },
                    onAlbum = { track?.let { onOpenAlbum(it.albumKey) } },
                )
            }
            val controls: @Composable () -> Unit = {
                Column {
                    val abFractions = ab.fractions(state.durationMs)
                    WavySeekBar(
                        position, state.durationMs, isPlaying = state.showPause && animationsActive, onSeek = vm::seekTo,
                        abStart = abFractions?.first, abEnd = abFractions?.second, markerColor = accent,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            val isLong = LongTrackPositions.isLongTrack(state.durationMs)
                            if (isLong) {
                                OffsetPill("-15 s") {
                                    vm.seekTo((position() - LongTrackPositions.JUMP_MS).coerceAtLeast(0L))
                                }
                            }
                            if (ab != AbRepeat.None) {
                                AbChip(awaitingEnd = ab.awaitingEnd, onClear = vm::clearAbRepeat)
                            } else {
                                quality?.let { Box(Modifier.weight(1f, fill = false)) { QualityBadge(it) } }
                            }
                            if (state.speed != 1f) SpeedBadge(formatSpeed(state.speed)) { showSpeed = true }
                            if (isLong) {
                                OffsetPill("+15 s") {
                                    vm.seekTo((position() + LongTrackPositions.JUMP_MS).coerceAtMost(state.durationMs))
                                }
                            }
                        }
                    }
                    TransportControls(
                        showPause = state.showPause,
                        shuffle = state.shuffleEnabled,
                        repeatMode = state.repeatMode,
                        playIconColor = palette.primary,
                        onToggleShuffle = vm::toggleShuffle,
                        onPrevious = vm::previous,
                        onPlayPause = vm::togglePlayPause,
                        onNext = vm::next,
                        onCycleRepeat = vm::cycleRepeat,
                    )
                    // Accesos directos (Musicolet): todo a un toque
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp)) {
                        QuickAction(
                            icon = if (showLyrics) Icons.Default.Lyrics else Icons.Outlined.Lyrics,
                            label = stringResource(R.string.action_lyrics),
                            active = showLyrics,
                            modifier = Modifier.weight(1f),
                        ) { showLyrics = !showLyrics }
                        SleepTimerAction(
                            sleep = sleep,
                            onStart = vm::startSleepTimer,
                            onEndOfTrack = vm::sleepAtEndOfTrack,
                            onCancel = vm::cancelSleepTimer,
                            modifier = Modifier.weight(1f),
                        )
                        QuickAction(
                            icon = Icons.Default.GraphicEq,
                            label = stringResource(R.string.action_equalizer),
                            active = false,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenEqualizer,
                        )
                        QuickAction(
                            Icons.AutoMirrored.Filled.QueueMusic, stringResource(R.string.quick_queue),
                            active = showQueue, enabled = queue != null,
                            modifier = Modifier.weight(1f),
                        ) { showQueue = true }
                    }
                }
            }

            BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
                val wide = maxWidth > maxHeight && maxWidth >= 560.dp
                if (wide) {
                    // Horizontal / tableta: carátula a la izquierda; información y controles (o letra) a la derecha
                    Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).fillMaxHeight().padding(vertical = 24.dp), contentAlignment = Alignment.Center) { artwork() }
                        Spacer(Modifier.width(32.dp))
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            topBar()
                            if (showLyrics) {
                                lyricsPanel(Modifier.weight(1f).fillMaxWidth())
                            } else {
                                Spacer(Modifier.weight(1f))
                                titleRow()
                            }
                            controls()
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        // Asa de arrastre
                        Box(
                            Modifier.padding(top = 8.dp).size(36.dp, 4.dp)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f), CircleShape),
                        )
                        topBar()
                        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                            AnimatedContent(showLyrics, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "lyrics") { lyricsVisible ->
                                if (lyricsVisible) lyricsPanel(Modifier.fillMaxSize()) else artwork()
                            }
                        }
                        AnimatedVisibility(!showLyrics, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                            titleRow()
                        }
                        controls()
                    }
                }
            }
        }
        }
    }

    if (showMenu) {
        MaterialTheme(colorScheme = appScheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
            ActionSheet(
                onDismiss = { showMenu = false },
                header = {
                    ActionSheetHeader(
                        artworkUri = track?.contentUri,
                        title = track?.title ?: state.title.orEmpty(),
                        subtitle = track?.artist ?: state.artist.orEmpty(),
                    )
                },
            ) {
                track?.let { t ->
                    picker?.let { pk ->
                        SheetAction(Icons.Default.LibraryAdd, stringResource(R.string.action_add_to_playlist), onClick = {
                            showMenu = false; pk.open(listOf(t.id))
                        })
                    }
                }
                SheetAction(Icons.Default.Cast, stringResource(R.string.action_output_switcher), onClick = {
                    showMenu = false; openMediaOutputSwitcher(context)
                })
                SheetAction(Icons.Default.Share, stringResource(R.string.action_share_card), onClick = {
                    showMenu = false
                    shareScope.launch {
                        ShareCard.share(
                            context = context,
                            title = track?.title ?: state.title.orEmpty(),
                            artist = track?.artist ?: state.artist.orEmpty(),
                            artworkUri = track?.contentUri,
                            palette = palette,
                        )
                    }
                })
                SheetAction(
                    Icons.Default.Speed,
                    stringResource(R.string.speed_and_pitch),
                    trailing = if (state.speed != 1f) formatSpeed(state.speed) else null,
                    onClick = { showMenu = false; showSpeed = true },
                )
                if (state.durationMs > 0) {
                    SheetAction(
                        Icons.Default.Repeat,
                        stringResource(
                            when {
                                ab.isActive -> R.string.ab_new_range
                                ab.awaitingEnd -> R.string.ab_mark_b
                                else -> R.string.ab_mark_a
                            },
                        ),
                        selected = ab != AbRepeat.None,
                        onClick = { showMenu = false; vm.markAbPoint() },
                    )
                }
                if (ab != AbRepeat.None) {
                    SheetAction(Icons.Default.Close, stringResource(R.string.ab_off), onClick = {
                        showMenu = false; vm.clearAbRepeat()
                    })
                }
                SheetAction(Icons.Default.GraphicEq, stringResource(R.string.action_equalizer), onClick = {
                    showMenu = false; onOpenEqualizer()
                })
                track?.let { t ->
                    SheetAction(Icons.Default.Edit, stringResource(R.string.action_edit_tags), onClick = {
                        showMenu = false; onEditTags(t.id)
                    })
                    SheetAction(Icons.Default.Lyrics, stringResource(R.string.action_edit_lyrics), onClick = {
                        showMenu = false; onEditLyrics(t.id)
                    })
                }
            }
        }
    }

    if (confirmDislike) {
        MaterialTheme(colorScheme = appScheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
            AlertDialog(
                onDismissRequest = { confirmDislike = false },
                icon = { Icon(Icons.Outlined.ThumbDown, null) },
                title = { Text(stringResource(R.string.dislike_confirm_title)) },
                text = { Text(stringResource(R.string.dislike_confirm_text, track?.title ?: state.title.orEmpty())) },
                confirmButton = {
                    TextButton(onClick = { confirmDislike = false; vm.dislike() }) {
                        Text(stringResource(R.string.action_dislike_confirm), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDislike = false }) { Text(stringResource(R.string.action_cancel)) }
                },
            )
        }
    }

    if (showSpeed) {
        MaterialTheme(colorScheme = appScheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
            SpeedPitchSheet(state.speed, state.pitch, onChange = vm::setSpeedAndPitch, onDismiss = { showSpeed = false })
        }
    }

    if (showQueue) {
        // La hoja usa los colores normales de la app, no los del reproductor
        MaterialTheme(colorScheme = appScheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
            QueueSheet(
                onDismiss = { showQueue = false },
                onOpenAllQueues = { showQueue = false; onOpenAllQueues() },
                onOpenAlbum = { showQueue = false; onOpenAlbum(it) },
                onOpenArtist = { showQueue = false; onOpenArtist(it) },
                onEditTags = { showQueue = false; onEditTags(it) },
                onEditLyrics = { showQueue = false; onEditLyrics(it) },
            )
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
