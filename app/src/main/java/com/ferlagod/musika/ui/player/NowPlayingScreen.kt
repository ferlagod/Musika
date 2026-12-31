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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.Dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.material.icons.filled.Cast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.Share
import com.ferlagod.musika.data.lyrics.LyricsOffsets
import com.ferlagod.musika.data.playback.LongTrackPositions
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.ferlagod.musika.ui.common.ActionSheet
import com.ferlagod.musika.ui.common.ActionSheetHeader
import com.ferlagod.musika.ui.common.SheetAction
import com.ferlagod.musika.ui.common.ShimmerLines
import com.ferlagod.musika.ui.common.ShimmerTrackList
import com.ferlagod.musika.ui.common.TrackMenu
import com.ferlagod.musika.ui.common.formatTotal
import com.ferlagod.musika.ui.common.popScale
import com.ferlagod.musika.ui.common.rememberPopState
import com.ferlagod.musika.ui.queues.ActiveQueueViewModel
import com.ferlagod.musika.ui.queues.QueueTrackList
import com.ferlagod.musika.ui.theme.readableAccent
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
import androidx.compose.material.icons.outlined.ThumbDown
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.CloudDownload
import com.ferlagod.musika.domain.playback.AbRepeat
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
import androidx.compose.ui.draw.clip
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
import com.ferlagod.musika.domain.model.DislikeAction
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

/** Acento de los estados activos (aleatorio, repetir, Me gusta...) dentro del reproductor. */
private val LocalPlayerAccent = staticCompositionLocalOf { Color.White }

@Composable
private fun TitleRow(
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
private fun CompactHeader(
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

/** «No me gusta»: quita la canción de la cola y (según ajustes) envía el archivo a la papelera. */
@Composable
private fun DislikeButton(enabled: Boolean, onDislike: () -> Unit, size: Dp) {
    val pop = rememberPopState()
    IconButton(onClick = { pop.pop(); onDislike() }, enabled = enabled) {
        Icon(
            Icons.Outlined.ThumbDown,
            stringResource(R.string.action_dislike),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(size).popScale(pop),
        )
    }
}

/** Corazón con rebote al pulsarlo; relleno con el acento de la carátula. */
@Composable
private fun LikeButton(liked: Boolean, enabled: Boolean, onToggle: () -> Unit, size: Dp) {
    val pop = rememberPopState()
    val tint by animateColorAsState(if (liked) LocalPlayerAccent.current else MaterialTheme.colorScheme.onSurface, label = "likeTint")
    IconButton(onClick = { pop.pop(); onToggle() }, enabled = enabled) {
        Icon(
            if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            stringResource(if (liked) R.string.action_unlike else R.string.action_like),
            tint = tint,
            modifier = Modifier.size(size).popScale(pop),
        )
    }
}

@Composable
private fun TransportControls(
    showPause: Boolean,
    shuffle: Boolean,
    repeatMode: RepeatMode,
    playIconColor: Color,
    onToggleShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onCycleRepeat: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToggleIcon(Icons.Default.Shuffle, stringResource(R.string.action_shuffle), shuffle, onToggleShuffle)
        IconButton(onClick = onPrevious, modifier = Modifier.size(60.dp)) {
            Icon(Icons.Default.SkipPrevious, stringResource(R.string.action_previous), Modifier.size(42.dp))
        }
        val pop = rememberPopState()
        FilledIconButton(
            onClick = { pop.pop(); onPlayPause() },
            modifier = Modifier.size(76.dp).popScale(pop),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.onSurface,
                contentColor = playIconColor,
            ),
        ) {
            AnimatedContent(showPause, transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.6f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.6f)) }, label = "playPause") { playing ->
                Icon(
                    if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    stringResource(if (playing) R.string.action_pause else R.string.action_play),
                    Modifier.size(42.dp),
                )
            }
        }
        IconButton(onClick = onNext, modifier = Modifier.size(60.dp)) {
            Icon(Icons.Default.SkipNext, stringResource(R.string.action_next), Modifier.size(42.dp))
        }
        ToggleIcon(
            if (repeatMode == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
            stringResource(R.string.action_repeat),
            repeatMode != RepeatMode.OFF,
            onCycleRepeat,
        )
    }
}

/**
 * Cola activa dentro del reproductor, sin recogerlo: reordenable arrastrando el asa y con acceso a
 * todas las colas.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(
    onDismiss: () -> Unit,
    onOpenAllQueues: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (String) -> Unit,
    onEditTags: (Long) -> Unit,
    onEditLyrics: (Long) -> Unit,
    vm: ActiveQueueViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val liked by vm.likedIds.collectAsStateWithLifecycle()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.queue_sheet_title), style = MaterialTheme.typography.titleLarge)
                state?.let { s ->
                    Text(
                        s.queue.name + " · " + pluralStringResource(R.plurals.songs_count, s.tracks.size, s.tracks.size) +
                            " · " + formatTotal(s.totalDurationMs),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            TextButton(onClick = onOpenAllQueues) { Text(stringResource(R.string.action_all_queues)) }
        }
        val s = state
        if (s == null) {
            ShimmerTrackList(rows = 6)
        } else {
            QueueTrackList(
                s, vm,
                menu = TrackMenu(
                    onToggleLike = { vm.toggleLike(it) },
                    isLiked = { it.id in liked },
                    onPlayNext = { vm.playNext(listOf(it)) },
                    onAddToQueue = { vm.addToQueue(listOf(it)) },
                    onGoToAlbum = { onOpenAlbum(it.albumKey) },
                    onGoToArtist = { onOpenArtist(it.artistNames.first()) },
                    onEditTags = { onEditTags(it.id) },
                    onEditLyrics = { onEditLyrics(it.id) },
                ),
                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f),
                contentPadding = PaddingValues(bottom = 24.dp),
            )
        }
    }
}

/** Píldora con la velocidad cuando no es 1x; tocarla abre la hoja de velocidad y tono. */
@Composable
private fun SpeedBadge(label: String, onClick: () -> Unit) {
    val accent = LocalPlayerAccent.current
    Text(
        label,
        style = MaterialTheme.typography.labelSmall.tabular,
        fontWeight = FontWeight.Bold,
        color = accent,
        maxLines = 1,
        modifier = Modifier
            .clip(MaterialTheme.shapes.extraSmall)
            .background(accent.copy(alpha = 0.16f))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** Repetición A-B activa (o esperando B), con su botón para quitarla siempre a la vista. */
@Composable
private fun AbChip(awaitingEnd: Boolean, onClear: () -> Unit) {
    val accent = LocalPlayerAccent.current
    Row(
        Modifier
            .clip(MaterialTheme.shapes.extraSmall)
            .background(accent.copy(alpha = 0.16f))
            .clickable(onClick = onClear)
            .padding(start = 8.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Repeat, null, tint = accent, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            stringResource(if (awaitingEnd) R.string.ab_waiting_b else R.string.ab_active),
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = accent, maxLines = 1,
        )
        Spacer(Modifier.width(2.dp))
        Icon(Icons.Default.Close, stringResource(R.string.ab_off), tint = accent, modifier = Modifier.size(16.dp))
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
private fun openMediaOutputSwitcher(context: Context) {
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

@Composable
private fun QuickAction(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    badge: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tint by animateColorAsState(
        if (active) LocalPlayerAccent.current else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "quickTint",
    )
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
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
    modifier: Modifier = Modifier,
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
    QuickAction(
        icon = if (active) Icons.Default.Bedtime else Icons.Outlined.Bedtime,
        label = stringResource(R.string.action_sleep_timer),
        active = active,
        badge = remaining ?: if (sleep == SleepTimerState.EndOfTrack) endOfTrackLabel else null,
        modifier = modifier,
    ) { open = true }
    if (open) {
        ActionSheet(
            onDismiss = { open = false },
            header = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Bedtime, null, Modifier.size(28.dp))
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(stringResource(R.string.action_sleep_timer), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        (remaining ?: if (sleep == SleepTimerState.EndOfTrack) stringResource(R.string.sleep_end_of_track) else null)?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium.tabular, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
        ) {
            SleepOptionsMinutes.forEach { minutes ->
                SheetAction(null, stringResource(R.string.sleep_minutes, minutes), onClick = { open = false; onStart(minutes) })
            }
            SheetAction(
                null, stringResource(R.string.sleep_end_of_track), selected = sleep == SleepTimerState.EndOfTrack,
                onClick = { open = false; onEndOfTrack() },
            )
            if (active) {
                SheetAction(Icons.Default.Close, stringResource(R.string.sleep_off), onClick = { open = false; onCancel() })
            }
        }
    }
}

@Composable
private fun ToggleIcon(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    val tint by animateColorAsState(
        if (active) LocalPlayerAccent.current else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        label = "tint",
    )
    val pop = rememberPopState()
    Box(contentAlignment = Alignment.BottomCenter) {
        IconButton(onClick = { pop.pop(); onClick() }, colors = IconButtonDefaults.iconButtonColors(contentColor = tint)) {
            Icon(icon, label, Modifier.popScale(pop))
        }
        // Punto bajo el icono cuando está activo, para que se distinga sin depender solo del color
        if (active) Box(Modifier.padding(bottom = 2.dp).size(4.dp).background(tint, CircleShape))
    }
}

@Composable
private fun LyricsPanel(
    state: LyricsState,
    position: () -> Long,
    offsetMs: Long,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onSeek: (Long) -> Unit,
    onPickFolder: (String) -> Unit,
    onWrite: () -> Unit,
    searching: Boolean,
    onDownload: () -> Unit,
    onShareLines: (List<String>) -> Unit,
) {
    val pickFolder = rememberFolderPicker(onPicked = onPickFolder)
    when (state) {
        LyricsState.Loading -> ShimmerLines(Modifier.fillMaxSize(), lines = 7, lineHeight = 26.dp)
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
            Spacer(Modifier.height(12.dp))
            // LRCLIB: letra sincronizada en un toque
            FilledTonalButton(onClick = onDownload, enabled = !searching) {
                if (searching) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.CloudDownload, null, Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (searching) R.string.lyrics_searching else R.string.action_search_lyrics_online))
            }
            TextButton(onClick = onWrite) { Text(stringResource(R.string.action_create_lyrics)) }
        }
        is LyricsState.Loaded -> when (val l = state.lyrics) {
            is Lyrics.Plain -> Text(
                l.text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            )
            is Lyrics.Synced -> SyncedLyrics(l, position, offsetMs, onAdjustOffset, onResetOffset, onSeek, onShareLines)
        }
    }
}


/**
 * Letra sincronizada al estilo Apple Music: la línea activa grande y nítida, las demás atenuadas y
 * (Android 12+) desenfocadas según su distancia. Incluye ajuste fino de desfase (±0,5 s) y
 * selección de hasta 4 versos para compartir tarjeta.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SyncedLyrics(
    lyrics: Lyrics.Synced,
    position: () -> Long,
    offsetMs: Long,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onSeek: (Long) -> Unit,
    onShareLines: (List<String>) -> Unit,
) {
    // Solo cambia (y recompone) al pasar de línea, no con cada tic de posición
    val current by remember(lyrics, offsetMs) {
        derivedStateOf { lyrics.indexAt((position() + offsetMs).coerceAtLeast(0L)) }
    }
    val listState = rememberLazyListState()
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    // Selección de hasta 4 versos para tarjeta compartible
    var selectedIndices by remember(lyrics) { mutableStateOf<Set<Int>>(emptySet()) }
    val selecting = selectedIndices.isNotEmpty()
    // Modo manual: mientras arrastra y 3 s después (o mientras selecciona versos)
    var manual by remember { mutableStateOf(false) }
    LaunchedEffect(dragged, selecting) {
        if (dragged || selecting) manual = true else if (manual) { delay(3_000); manual = false }
    }
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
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
                    val picked = i in selectedIndices
                    val distance = if (current < 0) 0 else abs(i - current)
                    val alpha by animateFloatAsState(
                        if (active || manual || picked) 1f else (0.42f - 0.06f * distance).coerceAtLeast(0.18f),
                        label = "alpha",
                    )
                    val scale by animateFloatAsState(if (active && !selecting) 1.04f else 1f, label = "scale")
                    val blur by animateDpAsState(
                        if (!BlurLyrics || active || manual || selecting) 0.dp else (1.2f * distance.coerceAtMost(4)).dp,
                        label = "blur",
                    )
                    val accent = LocalPlayerAccent.current
                    fun togglePick() {
                        if (line.text.isBlank()) return
                        selectedIndices = when {
                            i in selectedIndices -> selectedIndices - i
                            selectedIndices.size < 4 -> selectedIndices + i
                            else -> selectedIndices
                        }
                    }
                    Text(
                        line.text.ifBlank { "♪" },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (picked) accent else MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Start,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .background(if (picked) accent.copy(alpha = 0.16f) else Color.Transparent)
                            .padding(horizontal = if (picked) 8.dp else 0.dp, vertical = if (picked) 4.dp else 0.dp)
                            .graphicsLayer {
                                this.alpha = if ((manual || selecting) && !active && !picked) 0.65f else alpha
                                scaleX = scale
                                scaleY = scale
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            }
                            .then(if (blur > 0.dp) Modifier.blur(blur, BlurredEdgeTreatment.Unbounded) else Modifier)
                            .combinedClickable(
                                onClick = {
                                    if (selecting) togglePick()
                                    else onSeek((line.timeMs - offsetMs).coerceAtLeast(0L))
                                },
                                onLongClick = ::togglePick,
                            ),
                    )
                }
            }
        }
        // Barra discreta inferior: ajuste de desfase ±0,5 s o confirmar tarjeta compartida
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecting) {
                TextButton(onClick = { selectedIndices = emptySet() }) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurface)
                }
                FilledTonalButton(
                    onClick = {
                        val chosen = selectedIndices.sorted().mapNotNull { lyrics.lines.getOrNull(it)?.text?.takeIf(String::isNotBlank) }
                        selectedIndices = emptySet()
                        if (chosen.isNotEmpty()) onShareLines(chosen)
                    },
                ) {
                    Icon(Icons.Default.Share, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.lyrics_share_verses, selectedIndices.size))
                }
            } else {
                OffsetPill("-0,5 s") { onAdjustOffset(-LyricsOffsets.STEP_MS) }
                val offsetLabel = if (offsetMs == 0L) {
                    stringResource(R.string.lyrics_offset_zero)
                } else {
                    String.format(LocalConfiguration.current.locales[0], "%+.1f s", offsetMs / 1000f)
                }
                OffsetPill(offsetLabel, active = offsetMs != 0L, onClick = onResetOffset)
                OffsetPill("+0,5 s") { onAdjustOffset(LyricsOffsets.STEP_MS) }
                IconButton(
                    onClick = {
                        val seed = current.takeIf { it in lyrics.lines.indices && lyrics.lines[it].text.isNotBlank() }
                            ?: lyrics.lines.indexOfFirst { it.text.isNotBlank() }
                        if (seed >= 0) selectedIndices = setOf(seed)
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(Icons.Default.Share, stringResource(R.string.action_share_card), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun OffsetPill(label: String, active: Boolean = false, onClick: () -> Unit) {
    val accent = LocalPlayerAccent.current
    val fg = if (active) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
    val bg = if (active) accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    Text(
        label,
        style = MaterialTheme.typography.labelSmall.tabular,
        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        color = fg,
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/** El desenfoque de las líneas inactivas necesita RenderEffect (Android 12+). */
private val BlurLyrics = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
