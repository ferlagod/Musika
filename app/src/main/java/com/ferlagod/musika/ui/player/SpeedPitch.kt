package com.ferlagod.musika.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.SoundSettings
import com.ferlagod.musika.ui.common.ActionSheet
import com.ferlagod.musika.ui.theme.tabular
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/** `1.25x`, `0.5x`, `2x`: sin ceros sobrantes. */
fun formatSpeed(speed: Float): String {
    val rounded = (speed * 100).roundToInt() / 100f
    val text = if (rounded % 1f == 0f) rounded.toInt().toString() else "%.2f".format(Locale.ROOT, rounded).trimEnd('0')
    return "${text}x"
}

/** Tono como semitonos (`+2 st`, `-1,5 st`): más intuitivo que un factor. */
@Composable
fun formatPitch(pitch: Float): String {
    val semitones = 12f * ln(pitch.toDouble()).toFloat() / ln(2f)
    val rounded = (semitones * 2).roundToInt() / 2f
    if (abs(rounded) < 0.25f) return stringResource(R.string.pitch_original)
    val sign = if (rounded > 0) "+" else ""
    val number = if (rounded % 1f == 0f) rounded.toInt().toString() else "%.1f".format(rounded)
    return stringResource(R.string.pitch_semitones, sign + number)
}

/**
 * Deslizadores de velocidad y tono con atajos de velocidad. Se aplica al soltar (cada cambio
 * reajusta el procesador de audio, y arrastrando sonaría a trompicones).
 */
@Composable
fun SpeedPitchControls(speed: Float, pitch: Float, onChange: (speed: Float, pitch: Float) -> Unit, modifier: Modifier = Modifier) {
    var localSpeed by remember(speed) { mutableFloatStateOf(speed) }
    var localPitch by remember(pitch) { mutableFloatStateOf(pitch) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.speed), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(formatSpeed(localSpeed), style = MaterialTheme.typography.labelLarge.tabular, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = localSpeed,
            onValueChange = { localSpeed = SoundSettings.snap(it, SoundSettings.MIN_SPEED, SoundSettings.MAX_SPEED) },
            onValueChangeFinished = { onChange(localSpeed, localPitch) },
            valueRange = SoundSettings.MIN_SPEED..SoundSettings.MAX_SPEED,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SoundSettings.SPEED_PRESETS) { preset ->
                FilterChip(
                    selected = abs(localSpeed - preset) < 0.01f,
                    onClick = { localSpeed = preset; onChange(preset, localPitch) },
                    label = { Text(formatSpeed(preset), style = MaterialTheme.typography.labelLarge.tabular) },
                )
            }
        }
        Spacer(Modifier.size(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.pitch), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(formatPitch(localPitch), style = MaterialTheme.typography.labelLarge.tabular, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = localPitch,
            onValueChange = { localPitch = SoundSettings.snap(it, SoundSettings.MIN_PITCH, SoundSettings.MAX_PITCH) },
            onValueChangeFinished = { onChange(localSpeed, localPitch) },
            valueRange = SoundSettings.MIN_PITCH..SoundSettings.MAX_PITCH,
        )
        Text(
            stringResource(R.string.speed_pitch_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(
            onClick = { localSpeed = 1f; localPitch = 1f; onChange(1f, 1f) },
            enabled = localSpeed != 1f || localPitch != 1f,
            modifier = Modifier.align(Alignment.End),
        ) {
            Icon(Icons.Default.RestartAlt, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.action_reset))
        }
    }
}

/** Hoja rápida del reproductor con velocidad y tono. */
@Composable
fun SpeedPitchSheet(speed: Float, pitch: Float, onChange: (Float, Float) -> Unit, onDismiss: () -> Unit) {
    ActionSheet(
        onDismiss = onDismiss,
        header = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Speed, null, Modifier.size(28.dp))
                Spacer(Modifier.width(14.dp))
                Text(stringResource(R.string.speed_and_pitch), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        },
    ) {
        SpeedPitchControls(speed, pitch, onChange, Modifier.fillMaxWidth().padding(horizontal = 24.dp))
    }
}
