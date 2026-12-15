package com.ferlagod.musika.ui.damaged

import android.Manifest
import android.app.Activity
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.ui.common.EmptyState
import com.ferlagod.musika.ui.common.ShimmerTrackList
import com.ferlagod.musika.ui.library.BackTopBar

/** Lista de archivos dañados para revisarlos y enviarlos a la papelera. */
@Composable
fun DamagedFilesScreen(onBack: () -> Unit, vm: DamagedFilesViewModel = hiltViewModel()) {
    val files by vm.files.collectAsStateWithLifecycle()
    val deselected by vm.deselected.collectAsStateWithLifecycle()
    val confirmLegacy by vm.confirmLegacy.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val accessLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onAccessResult(it.resultCode == Activity.RESULT_OK)
    }
    val legacyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.onAccessResult(it)
    }
    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is DamagedFilesEvent.RequestAccess -> accessLauncher.launch(IntentSenderRequest.Builder(e.intentSender).build())
                DamagedFilesEvent.RequestLegacyPermission -> legacyLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
    }

    val list = files
    val selected = list.orEmpty().filter { it.id !in deselected }
    val hasTrash = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    Column(Modifier.fillMaxSize()) {
        BackTopBar(stringResource(R.string.damaged_title), onBack)
        when {
            list == null -> ShimmerTrackList(rows = 5)
            list.isEmpty() -> EmptyState(stringResource(R.string.damaged_none), icon = Icons.Default.TaskAlt)
            else -> {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp)) {
                    item {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text(
                                pluralStringResource(R.plurals.damaged_summary, list.size, list.size),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                stringResource(if (hasTrash) R.string.damaged_explain else R.string.damaged_explain_no_trash),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(list, key = { it.id }) { track ->
                        DamagedRow(track, checked = track.id !in deselected, onToggle = { vm.toggle(track) })
                    }
                }
                if (selected.isNotEmpty()) {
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
                                    if (hasTrash) R.plurals.damaged_trash else R.plurals.damaged_delete,
                                    selected.size, selected.size,
                                    Formatter.formatShortFileSize(context, selected.sumOf { it.sizeBytes }),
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
            title = { Text(stringResource(R.string.damaged_confirm_title)) },
            text = { Text(pluralStringResource(R.plurals.damaged_confirm_text, selected.size, selected.size)) },
            confirmButton = { TextButton(onClick = vm::confirmLegacyDelete) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = { TextButton(onClick = vm::dismissLegacyConfirm) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun DamagedRow(track: LocalTrack, checked: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.folderPath + " · " + Formatter.formatShortFileSize(context, track.sizeBytes),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
