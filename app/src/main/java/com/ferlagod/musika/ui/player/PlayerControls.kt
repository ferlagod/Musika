package com.ferlagod.musika.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import com.ferlagod.musika.ui.common.ActionSheet
import com.ferlagod.musika.ui.common.SheetAction
import com.ferlagod.musika.ui.common.popScale
import com.ferlagod.musika.ui.common.rememberPopState
import androidx.compose.foundation.border
import com.ferlagod.musika.ui.theme.tabular
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.RepeatMode
import com.ferlagod.musika.domain.playback.SleepTimerState
import com.ferlagod.musika.ui.common.formatDuration
import kotlinx.coroutines.delay

private val SleepOptionsMinutes = listOf(15, 30, 45, 60, 90)

/** Acento de los estados activos (aleatorio, repetir, Me gusta...) dentro del reproductor. */
internal val LocalPlayerAccent = staticCompositionLocalOf { Color.White }

/** «No me gusta»: quita la canción de la cola y (según ajustes) envía el archivo a la papelera. */
@Composable
internal fun DislikeButton(enabled: Boolean, onDislike: () -> Unit, size: Dp) {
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
internal fun LikeButton(liked: Boolean, enabled: Boolean, onToggle: () -> Unit, size: Dp) {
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
internal fun TransportControls(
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

/** Píldora con la velocidad cuando no es 1x; tocarla abre la hoja de velocidad y tono. */
@Composable
internal fun SpeedBadge(label: String, onClick: () -> Unit) {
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
internal fun AbChip(awaitingEnd: Boolean, onClear: () -> Unit) {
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
internal fun QualityBadge(label: String) {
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

@Composable
internal fun QuickAction(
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
internal fun SleepTimerAction(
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
