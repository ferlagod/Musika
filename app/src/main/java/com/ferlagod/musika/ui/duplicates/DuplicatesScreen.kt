package com.ferlagod.musika.ui.duplicates

import android.Manifest
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R
import com.ferlagod.musika.data.library.DuplicateFinder
import com.ferlagod.musika.data.library.DuplicateGroup
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.ui.common.Artwork
import com.ferlagod.musika.ui.common.EmptyState
import com.ferlagod.musika.ui.common.formatDuration
import com.ferlagod.musika.ui.library.BackTopBar
import java.util.Locale

@Composable
fun DuplicatesScreen(onBack: () -> Unit, vm: DuplicatesViewModel = hiltViewModel()) {
    val groups by vm.groups.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val current by vm.currentTrackId.collectAsStateWithLifecycle()
    val confirmLegacy by vm.confirmLegacy.collectAsStateWithLifecycle()

    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onAccessResult(it.resultCode == Activity.RESULT_OK)
    }
    val legacyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.onAccessResult(it)
    }
    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is DuplicatesEvent.RequestDelete -> deleteLauncher.launch(IntentSenderRequest.Builder(e.intentSender).build())
                DuplicatesEvent.RequestLegacyPermission -> legacyLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
    }

    val list = groups
    val selectedTracks = list.orEmpty().flatMap { it.tracks }.filter { it.id in selected }

    Column(Modifier.fillMaxSize()) {
        BackTopBar(stringResource(R.string.duplicates_title), onBack) {
            if (!list.isNullOrEmpty()) {
                if (selected.isEmpty()) {
                    IconButton(onClick = vm::selectSuggested) { Icon(Icons.Default.DoneAll, stringResource(R.string.duplicates_select_suggested)) }
                } else {
                    IconButton(onClick = vm::clearSelection) { Icon(Icons.Default.RemoveDone, stringResource(R.string.action_clear)) }
                }
            }
        }
        when {
            list == null -> Column(
                Modifier.fillMaxSize().padding(top = 64.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.duplicates_scanning), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            list.isEmpty() -> EmptyState(stringResource(R.string.duplicates_none), icon = Icons.Default.ContentCopy)
            else -> {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp)) {
                    item {
                        val extra = list.sumOf { it.tracks.size - 1 }
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text(
                                pluralStringResource(R.plurals.duplicates_summary, list.size, list.size, extra),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                stringResource(R.string.duplicates_explain),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(list, key = { it.key }) { group ->
                        GroupCard(
                            group = group,
                            selected = selected,
                            current = current,
                            canSelect = { t -> vm.canSelect(group, t, selected, current) },
                            onToggle = { t -> vm.toggle(group, t) },
                        )
                    }
                }
                if (selectedTracks.isNotEmpty()) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Button(
                            onClick = vm::delete,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Default.Delete, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                pluralStringResource(
                                    R.plurals.duplicates_delete, selectedTracks.size, selectedTracks.size,
                                    formatSize(selectedTracks.sumOf { it.sizeBytes }),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmLegacy) {
        AlertDialog(
            onDismissRequest = vm::dismissLegacyConfirm,
            icon = { Icon(Icons.Default.Delete, null) },
            title = { Text(stringResource(R.string.duplicates_confirm_title)) },
            text = { Text(pluralStringResource(R.plurals.duplicates_confirm_text, selectedTracks.size, selectedTracks.size)) },
            confirmButton = { TextButton(onClick = vm::confirmLegacyDelete) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = { TextButton(onClick = vm::dismissLegacyConfirm) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun GroupCard(
    group: DuplicateGroup,
    selected: Set<Long>,
    current: Long?,
    canSelect: (LocalTrack) -> Boolean,
    onToggle: (LocalTrack) -> Unit,
) {
    val first = group.tracks.first()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(vertical = 8.dp),
    ) {
        Text(
            first.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Text(
            first.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(4.dp))
        group.tracks.forEach { t ->
            CopyRow(
                track = t,
                checked = t.id in selected,
                enabled = canSelect(t),
                isBest = t.id == group.bestId,
                isPlaying = t.id == current,
                onToggle = { onToggle(t) },
            )
        }
    }
}

@Composable
private fun CopyRow(track: LocalTrack, checked: Boolean, enabled: Boolean, isBest: Boolean, isPlaying: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onToggle)
            .padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() }, enabled = enabled)
        Artwork(track.contentUri, Modifier.size(48.dp).alpha(if (checked) 0.5f else 1f))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    listOfNotNull(track.album, track.year?.toString()).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                if (isBest) Tag(stringResource(R.string.duplicates_best), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
                if (isPlaying) Tag(stringResource(R.string.duplicates_playing), MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.surface)
            }
            Text(
                track.relativePath + track.displayName,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOf(
                    formatName(track),
                    if (DuplicateFinder.isLossless(track)) null else "${DuplicateFinder.bitrateKbps(track)} kbps",
                    formatSize(track.sizeBytes),
                    formatDuration(track.durationMs),
                ).filterNotNull().joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Tag(text: String, bg: Color, fg: Color) {
    Box(Modifier.clip(RoundedCornerShape(4.dp)).background(bg).padding(horizontal = 6.dp, vertical = 1.dp)) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = fg, fontWeight = FontWeight.SemiBold)
    }
}

private fun formatName(track: LocalTrack): String =
    track.displayName.substringAfterLast('.', "").uppercase().ifEmpty { track.mimeType.substringAfter('/').uppercase() }

private fun formatSize(bytes: Long): String = String.format(Locale.getDefault(), "%.1f MB", bytes / 1_048_576.0)
