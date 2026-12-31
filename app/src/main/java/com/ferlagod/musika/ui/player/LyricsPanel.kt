package com.ferlagod.musika.ui.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.Share
import com.ferlagod.musika.data.lyrics.LyricsOffsets
import androidx.compose.ui.platform.LocalConfiguration
import com.ferlagod.musika.ui.common.ShimmerLines
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import com.ferlagod.musika.ui.theme.tabular
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.Lyrics
import com.ferlagod.musika.ui.common.rememberFolderPicker
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
internal fun LyricsPanel(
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
internal fun OffsetPill(label: String, active: Boolean = false, onClick: () -> Unit) {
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
