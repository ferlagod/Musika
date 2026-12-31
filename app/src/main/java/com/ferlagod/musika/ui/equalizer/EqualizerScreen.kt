package com.ferlagod.musika.ui.equalizer

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.ferlagod.musika.domain.model.OutputDevice
import com.ferlagod.musika.domain.model.ReplayGainMode
import com.ferlagod.musika.domain.model.SoundSettings
import com.ferlagod.musika.ui.player.SpeedPitchControls
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.SpeakerGroup
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import com.ferlagod.musika.ui.common.ActionSheet
import com.ferlagod.musika.ui.common.SheetAction
import com.ferlagod.musika.ui.library.BackTopBar
import kotlin.math.roundToInt

@Composable
fun EqualizerScreen(onBack: () -> Unit, vm: EqualizerViewModel = hiltViewModel()) {
    val eq by vm.eq.collectAsStateWithLifecycle()
    val profiles by vm.userProfiles.collectAsStateWithLifecycle()
    val transitions by vm.transitions.collectAsStateWithLifecycle()
    val sound by vm.sound.collectAsStateWithLifecycle()
    val speedPitch by vm.speedPitch.collectAsStateWithLifecycle()
    val output by vm.currentOutput.collectAsStateWithLifecycle()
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
                OutputProfilesCard(output, sound, caps.presets + profiles, vm)
            }
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.speed_and_pitch), style = MaterialTheme.typography.titleMedium)
                    SpeedPitchControls(speedPitch.first, speedPitch.second, vm::setSpeedAndPitch)
                }
            }
            VolumeCard(sound, vm)
            TransitionsCard(transitions, sound, vm)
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

            // Bandas, con la curva de respuesta dibujada detrás (desplazable si hay 10 bandas)
            val levels = caps.fit(s.bandLevels)
            val curveColor = MaterialTheme.colorScheme.primary
            val zeroColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            val bandScroll = rememberScrollState()
            val rowModifier = if (levels.size > 6) {
                Modifier.fillMaxWidth().horizontalScroll(bandScroll)
            } else {
                Modifier.fillMaxWidth()
            }
            Box(rowModifier.alpha(if (s.enabled) 1f else 0.5f)) {
                Row(
                    Modifier
                        .then(if (levels.size <= 6) Modifier.fillMaxWidth() else Modifier)
                        .drawBehind { drawEqCurve(levels, caps.minLevel, caps.maxLevel, curveColor, zeroColor) },
                    horizontalArrangement = if (levels.size <= 6) Arrangement.SpaceEvenly else Arrangement.Start,
                ) {
                    levels.forEachIndexed { band, level ->
                        BandSlider(
                            level = level,
                            min = caps.minLevel,
                            max = caps.maxLevel,
                            frequencyHz = caps.bandFrequenciesHz[band],
                            onChange = { vm.setBand(band, it) },
                            modifier = if (levels.size <= 6) Modifier.weight(1f) else Modifier.width(52.dp),
                        )
                    }
                }
            }

            if (caps.preampSupported) {
                Column(Modifier.alpha(if (s.enabled) 1f else 0.5f)) {
                    Row {
                        Text(stringResource(R.string.eq_preamp), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        Text(stringResource(R.string.eq_db, s.preamp / 100f), style = MaterialTheme.typography.labelLarge.tabular)
                    }
                    Slider(
                        value = s.preamp.toFloat(),
                        onValueChange = { vm.setPreamp(it.roundToInt()) },
                        valueRange = EqCapabilities.MIN_PREAMP_MB.toFloat()..EqCapabilities.MAX_PREAMP_MB.toFloat(),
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

/** Deslizador vertical táctil propio en Canvas: no compite con el scroll vertical y vibra al cruzar 0 dB. */
@Composable
private fun BandSlider(level: Int, min: Int, max: Int, frequencyHz: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    val activeColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    val thumbColor = MaterialTheme.colorScheme.onPrimary
    var lastLevel by remember { mutableStateOf(level) }
    lastLevel = level

    fun updateFromY(y: Float, height: Float) {
        val inset = (height * 0.05f).coerceAtLeast(8f)
        val travel = (height - 2 * inset).coerceAtLeast(1f)
        val frac = (1f - ((y - inset) / travel)).coerceIn(0f, 1f)
        var raw = (min + frac * (max - min)).roundToInt()
        // Imán suave en 0 dB para dejar una banda plana con facilidad
        if (kotlin.math.abs(raw) < 45) raw = 0
        if ((lastLevel < 0 && raw >= 0) || (lastLevel > 0 && raw <= 0) || (lastLevel != 0 && raw == 0)) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        onChange(raw)
    }

    // Para TalkBack es un único control ajustable: «1 kHz, +3,0 dB»
    val bandName = stringResource(R.string.eq_band_a11y, formatFrequency(frequencyHz))
    val bandValue = stringResource(R.string.eq_db, level / 100f)
    val adjustable = Modifier.clearAndSetSemantics {
        contentDescription = bandName
        stateDescription = bandValue
        progressBarRangeInfo = ProgressBarRangeInfo(level.toFloat(), min.toFloat()..max.toFloat())
        setProgress { value ->
            onChange(value.roundToInt().coerceIn(min, max))
            true
        }
    }

    Column(modifier.then(adjustable), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(BandLabelHeight), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.eq_db, level / 100f),
                style = MaterialTheme.typography.labelSmall.tabular,
                textAlign = TextAlign.Center,
            )
        }
        Canvas(
            Modifier
                .width(44.dp)
                .height(BandSliderHeight)
                .pointerInput(min, max) {
                    detectTapGestures { offset -> updateFromY(offset.y, size.height.toFloat()) }
                }
                .pointerInput(min, max) {
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        updateFromY(change.position.y, size.height.toFloat())
                    }
                },
        ) {
            val inset = BandSliderInset.toPx()
            val travel = (size.height - 2 * inset).coerceAtLeast(1f)
            fun yFor(v: Int): Float = inset + (1f - (v - min).toFloat() / (max - min).coerceAtLeast(1)) * travel
            val cx = size.width / 2f
            val trackW = 5.dp.toPx()
            val zeroY = yFor(0.coerceIn(min, max))
            val curY = yFor(level)

            // Raíl completo
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(cx - trackW / 2f, inset),
                size = Size(trackW, travel),
                cornerRadius = CornerRadius(trackW / 2f),
            )
            // Tramo activo desde 0 dB hasta el nivel actual
            val fillTop = minOf(zeroY, curY)
            val fillHeight = kotlin.math.abs(curY - zeroY).coerceAtLeast(2f)
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(cx - trackW / 2f, fillTop),
                size = Size(trackW, fillHeight),
                cornerRadius = CornerRadius(trackW / 2f),
            )
            // Tirador circular nítido
            val thumbR = 9.dp.toPx()
            drawCircle(activeColor, radius = thumbR, center = Offset(cx, curY))
            drawCircle(thumbColor, radius = thumbR * 0.42f, center = Offset(cx, curY))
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
private fun TransitionsCard(t: TransitionSettings, sound: SoundSettings, vm: EqualizerViewModel) {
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
            SwitchRow(stringResource(R.string.smooth_play_pause), stringResource(R.string.smooth_play_pause_desc), t.smoothPlayPause, vm::setSmoothPlayPause)
            SwitchRow(stringResource(R.string.skip_silence), stringResource(R.string.skip_silence_desc), sound.skipSilence, vm::setSkipSilence)
        }
    }
}

@Composable
private fun SwitchRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Normalización de volumen con ReplayGain: desactivada, por pista o por álbum. */
@Composable
private fun VolumeCard(sound: SoundSettings, vm: EqualizerViewModel) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.sound_volume), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.replay_gain), style = MaterialTheme.typography.bodyLarge)
            val modes = listOf(
                ReplayGainMode.OFF to R.string.replay_gain_off,
                ReplayGainMode.TRACK to R.string.replay_gain_track,
                ReplayGainMode.ALBUM to R.string.replay_gain_album,
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                modes.forEachIndexed { i, (mode, label) ->
                    SegmentedButton(
                        selected = sound.replayGain == mode,
                        onClick = { vm.setReplayGain(mode) },
                        shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                    ) { Text(stringResource(label)) }
                }
            }
            Text(stringResource(R.string.replay_gain_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Nombre legible de una salida: el del dispositivo o, si no lo tiene, el de su tipo. */
@Composable
private fun outputLabel(device: OutputDevice): String = when (device.kind) {
    OutputDevice.Kind.SPEAKER -> stringResource(R.string.output_speaker)
    OutputDevice.Kind.WIRED -> stringResource(R.string.output_wired)
    OutputDevice.Kind.BLUETOOTH -> device.name.ifBlank { stringResource(R.string.output_bluetooth) }
    OutputDevice.Kind.USB -> device.name.ifBlank { stringResource(R.string.output_usb) }
    OutputDevice.Kind.OTHER -> device.name.ifBlank { stringResource(R.string.output_other) }
}

/** Reconstruye la salida a partir de su clave guardada (`bt:Nombre`, `wired`...) para listarla. */
private fun deviceFromKey(key: String): OutputDevice {
    val prefix = key.substringBefore(':')
    val name = key.substringAfter(':', "")
    val kind = when (prefix) {
        "bt" -> OutputDevice.Kind.BLUETOOTH
        "usb" -> OutputDevice.Kind.USB
        "wired" -> OutputDevice.Kind.WIRED
        "speaker" -> OutputDevice.Kind.SPEAKER
        else -> OutputDevice.Kind.OTHER
    }
    return OutputDevice(key, name, kind)
}

private fun outputIcon(kind: OutputDevice.Kind): ImageVector = when (kind) {
    OutputDevice.Kind.SPEAKER -> Icons.Default.Speaker
    OutputDevice.Kind.WIRED -> Icons.Default.Headphones
    OutputDevice.Kind.BLUETOOTH -> Icons.Default.BluetoothAudio
    OutputDevice.Kind.USB -> Icons.Default.Usb
    OutputDevice.Kind.OTHER -> Icons.Default.SpeakerGroup
}

/**
 * Perfil de ecualización por salida (Poweramp): el de los auriculares Bluetooth, el del coche, el
 * del altavoz... y reanudar al conectar.
 */
@Composable
private fun OutputProfilesCard(current: OutputDevice, sound: SoundSettings, allProfiles: List<EqProfile>, vm: EqualizerViewModel) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.output_profiles), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.output_profiles_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutputRow(
                device = current,
                overline = stringResource(R.string.output_current),
                profile = sound.deviceProfiles[current.key],
                profiles = allProfiles,
                onAssign = { label, name -> vm.assignProfile(current.key, label, name) },
            )
            val others = sound.deviceProfiles.keys.filter { it != current.key }.sorted()
            if (others.isNotEmpty()) {
                Text(stringResource(R.string.output_assigned), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                others.forEach { key ->
                    OutputRow(
                        device = deviceFromKey(key),
                        overline = null,
                        profile = sound.deviceProfiles[key],
                        profiles = allProfiles,
                        onAssign = { label, name -> vm.assignProfile(key, label, name) },
                    )
                }
            }
            SwitchRow(stringResource(R.string.auto_resume), stringResource(R.string.auto_resume_desc), sound.autoResumeOnConnect, vm::setAutoResume)
        }
    }
}

@Composable
private fun OutputRow(
    device: OutputDevice,
    overline: String?,
    profile: String?,
    profiles: List<EqProfile>,
    onAssign: (label: String, profile: String?) -> Unit,
) {
    val label = outputLabel(device)
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(outputIcon(device.kind), null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            overline?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onClick = { open = true }) {
            Text(profile ?: stringResource(R.string.output_profile_none), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp))
            Icon(Icons.Default.ArrowDropDown, stringResource(R.string.output_assign))
        }
    }
    if (open) {
        ActionSheet(
            onDismiss = { open = false },
            header = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(outputIcon(device.kind), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(label, style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.output_assign), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
        ) {
            SheetAction(
                icon = if (profile == null) Icons.Default.Check else null,
                indent = profile != null,
                label = stringResource(R.string.output_profile_none),
                selected = profile == null,
                onClick = { open = false; onAssign(label, null) },
            )
            profiles.forEach { p ->
                val isSelected = p.name == profile
                SheetAction(
                    icon = if (isSelected) Icons.Default.Check else null,
                    indent = !isSelected,
                    label = p.name,
                    selected = isSelected,
                    onClick = { open = false; onAssign(label, p.name) },
                )
            }
        }
    }
}
