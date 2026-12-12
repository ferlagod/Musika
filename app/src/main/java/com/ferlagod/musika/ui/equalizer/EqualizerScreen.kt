package com.ferlagod.musika.ui.equalizer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.ferlagod.musika.ui.theme.tabular
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.EqCapabilities
import com.ferlagod.musika.domain.model.EqProfile
import com.ferlagod.musika.domain.model.EqualizerSettings
import com.ferlagod.musika.domain.model.TransitionSettings
import com.ferlagod.musika.ui.library.BackTopBar
import kotlin.math.roundToInt

@Composable
fun EqualizerScreen(onBack: () -> Unit, vm: EqualizerViewModel = hiltViewModel()) {
    val eq by vm.eq.collectAsStateWithLifecycle()
    val profiles by vm.userProfiles.collectAsStateWithLifecycle()
    val transitions by vm.transitions.collectAsStateWithLifecycle()
    val caps = vm.capabilities

    Column(Modifier.fillMaxSize()) {
        BackTopBar(stringResource(R.string.eq_title), onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val s = eq
            if (caps == null) {
                Text(stringResource(R.string.eq_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (s != null) {
                EqualizerCard(s, caps, profiles, vm)
            }
            TransitionsCard(transitions, vm)
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun EqualizerCard(s: EqualizerSettings, caps: EqCapabilities, profiles: List<EqProfile>, vm: EqualizerViewModel) {
    var saveDialog by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<EqProfile?>(null) }

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.eq_enabled), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Switch(checked = s.enabled, onCheckedChange = vm::setEnabled)
            }

            // Perfiles: los del sistema, los del usuario y guardar el actual
            Text(stringResource(R.string.eq_profiles), style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(end = 8.dp)) {
                item {
                    FilterChip(
                        selected = s.profileName == null,
                        onClick = {},
                        label = { Text(stringResource(R.string.eq_custom)) },
                    )
                }
                items(caps.presets + profiles, key = { it.id }) { p ->
                    val selected = s.profileName == p.name
                    FilterChip(
                        selected = selected,
                        onClick = { if (selected && !p.builtIn) toDelete = p else vm.applyProfile(p) },
                        label = { Text(p.name) },
                        trailingIcon = if (selected && !p.builtIn) ({ Icon(Icons.Default.Close, stringResource(R.string.action_delete), Modifier.size(16.dp)) }) else null,
                    )
                }
                item {
                    AssistChip(
                        onClick = { saveDialog = true },
                        label = { Text(stringResource(R.string.action_save_profile)) },
                        leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) },
                    )
                }
            }

            // Bandas, con la curva de respuesta dibujada detrás
            val levels = caps.fit(s.bandLevels)
            val curveColor = MaterialTheme.colorScheme.primary
            val zeroColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            Row(
                Modifier
                    .fillMaxWidth()
                    .alpha(if (s.enabled) 1f else 0.5f)
                    .drawBehind { drawEqCurve(levels, caps.minLevel, caps.maxLevel, curveColor, zeroColor) },
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                levels.forEachIndexed { band, level ->
                    BandSlider(
                        level = level,
                        min = caps.minLevel,
                        max = caps.maxLevel,
                        frequencyHz = caps.bandFrequenciesHz[band],
                        onChange = { vm.setBand(band, it) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (caps.bassBoostSupported) {
                Column(Modifier.alpha(if (s.enabled) 1f else 0.5f)) {
                    Row {
                        Text(stringResource(R.string.eq_bass_boost), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        Text("${s.bassBoost / 10} %", style = MaterialTheme.typography.labelLarge)
                    }
                    Slider(
                        value = s.bassBoost.toFloat(),
                        onValueChange = { vm.setBassBoost(it.roundToInt()) },
                        valueRange = 0f..1000f,
                    )
                }
            }

            OutlinedButton(onClick = vm::reset, modifier = Modifier.align(Alignment.End)) {
                Icon(Icons.Default.RestartAlt, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_reset))
            }
        }
    }

    if (saveDialog) {
        var name by remember { mutableStateOf(s.profileName.orEmpty()) }
        AlertDialog(
            onDismissRequest = { saveDialog = false },
            title = { Text(stringResource(R.string.action_save_profile)) },
            text = {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.eq_profile_name)) }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = { vm.saveProfile(name); saveDialog = false }, enabled = name.isNotBlank()) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = { TextButton(onClick = { saveDialog = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.eq_profile_delete_title, p.name)) },
            confirmButton = { TextButton(onClick = { vm.deleteProfile(p); toDelete = null }) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** Deslizador vertical de una banda: dB arriba, frecuencia abajo. */
@Composable
private fun BandSlider(level: Int, min: Int, max: Int, frequencyHz: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(BandLabelHeight), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.eq_db, level / 100f),
                style = MaterialTheme.typography.labelSmall.tabular,
                textAlign = TextAlign.Center,
            )
        }
        Box(Modifier.height(BandSliderHeight), contentAlignment = Alignment.Center) {
            Slider(
                value = level.toFloat(),
                onValueChange = { onChange(it.roundToInt()) },
                valueRange = min.toFloat()..max.toFloat(),
                modifier = Modifier.verticalSlider().width(200.dp),
            )
        }
        Text(
            formatFrequency(frequencyHz),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val BandLabelHeight = 20.dp
private val BandSliderHeight = 200.dp
/** Margen del recorrido del selector dentro del deslizador (medio selector a cada extremo). */
private val BandSliderInset = 8.dp

/**
 * Curva de respuesta suave (spline de Catmull-Rom convertida a Bézier) que pasa por el nivel de cada
 * banda, con relleno degradado y la línea de 0 dB discontinua. Se redibuja al mover cualquier banda.
 */
private fun DrawScope.drawEqCurve(levels: List<Int>, min: Int, max: Int, color: Color, zeroColor: Color) {
    if (levels.isEmpty() || max <= min) return
    val top = BandLabelHeight.toPx() + BandSliderInset.toPx()
    val travel = BandSliderHeight.toPx() - 2 * BandSliderInset.toPx()
    val bottom = top + travel
    fun y(level: Int) = top + (1f - (level - min).toFloat() / (max - min)) * travel
    val width = size.width
    val step = width / levels.size
    // Extremos planos fuera de las bandas para que la curva llegue a los bordes
    val points = buildList {
        add(Offset(0f, y(levels.first())))
        levels.forEachIndexed { i, l -> add(Offset(step * (i + 0.5f), y(l))) }
        add(Offset(width, y(levels.last())))
    }
    val curve = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 0 until points.size - 1) {
            val p0 = points[(i - 1).coerceAtLeast(0)]
            val p1 = points[i]
            val p2 = points[i + 1]
            val p3 = points[(i + 2).coerceAtMost(points.size - 1)]
            cubicTo(
                p1.x + (p2.x - p0.x) / 6f, p1.y + (p2.y - p0.y) / 6f,
                p2.x - (p3.x - p1.x) / 6f, p2.y - (p3.y - p1.y) / 6f,
                p2.x, p2.y,
            )
        }
    }
    val fill = Path().apply {
        addPath(curve)
        lineTo(size.width, bottom)
        lineTo(0f, bottom)
        close()
    }
    drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.32f), color.copy(alpha = 0.02f)), startY = top, endY = bottom))
    val zero = y(0.coerceIn(min, max))
    drawLine(
        zeroColor, Offset(0f, zero), Offset(size.width, zero), strokeWidth = 1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
    )
    drawPath(curve, color, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** Gira un Slider 90° intercambiando ancho y alto, para que ocupe una columna. */
private fun Modifier.verticalSlider(): Modifier = this
    .graphicsLayer {
        rotationZ = 270f
        transformOrigin = TransformOrigin(0f, 0f)
    }
    .layout { measurable, constraints ->
        val placeable = measurable.measure(
            Constraints(
                minWidth = constraints.minHeight,
                maxWidth = constraints.maxHeight,
                minHeight = constraints.minWidth,
                maxHeight = constraints.maxWidth,
            ),
        )
        layout(placeable.height, placeable.width) { placeable.place(-placeable.width, 0) }
    }

private fun formatFrequency(hz: Int): String = when {
    hz < 1000 -> "$hz Hz"
    hz % 1000 == 0 -> "${hz / 1000} kHz"
    else -> "%.1f kHz".format(hz / 1000f)
}

@Composable
private fun TransitionsCard(t: TransitionSettings, vm: EqualizerViewModel) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.transitions), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.gapless_always), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            var seconds by remember(t.crossfadeMs) { mutableFloatStateOf(t.crossfadeMs / 1000f) }
            Row {
                Text(stringResource(R.string.crossfade), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                Text(
                    if (seconds.roundToInt() == 0) stringResource(R.string.crossfade_off)
                    else stringResource(R.string.crossfade_seconds, seconds.roundToInt()),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Slider(
                value = seconds,
                onValueChange = { seconds = it },
                onValueChangeFinished = { vm.setCrossfadeSeconds(seconds.roundToInt()) },
                valueRange = 0f..(TransitionSettings.MAX_CROSSFADE_MS / 1000f),
                steps = TransitionSettings.MAX_CROSSFADE_MS / 1000 - 1,
            )
            Text(stringResource(R.string.crossfade_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.gapless_albums), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.gapless_albums_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = t.gaplessAlbums,
                    onCheckedChange = vm::setGaplessAlbums,
                )
            }
        }
    }
}
