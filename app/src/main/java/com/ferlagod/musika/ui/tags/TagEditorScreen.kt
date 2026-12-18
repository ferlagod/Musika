package com.ferlagod.musika.ui.tags

import androidx.compose.ui.focus.onFocusChanged
import android.Manifest
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.ImageNotSupported
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R
import com.ferlagod.musika.ui.common.ShimmerLines
import com.ferlagod.musika.domain.model.ArtworkEdit
import com.ferlagod.musika.domain.model.TagField
import com.ferlagod.musika.ui.common.Artwork
import com.ferlagod.musika.ui.library.BackTopBar
import com.ferlagod.musika.domain.model.MetadataSuggestion
import com.ferlagod.musika.ui.common.formatDuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow

@Composable
fun TagEditorScreen(onBack: () -> Unit, vm: TagEditorViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val genres by vm.knownGenres.collectAsStateWithLifecycle()
    val lookup by vm.lookup.collectAsStateWithLifecycle()
    val downloadingCover by vm.downloadingCover.collectAsStateWithLifecycle()
    var confirming by remember { mutableStateOf<MetadataSuggestion?>(null) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }

    val writeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onWriteAccessResult(it.resultCode == Activity.RESULT_OK)
    }
    val legacyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.onWriteAccessResult(it)
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(vm::onArtworkPicked)
    }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is TagEditorEvent.RequestWrite -> writeLauncher.launch(IntentSenderRequest.Builder(e.intentSender).build())
                TagEditorEvent.RequestLegacyPermission -> legacyLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                TagEditorEvent.Finished -> onBack()
            }
        }
    }

    val tryBack = { if (state.hasChanges && state.saving == null) confirmDiscard = true else onBack() }
    BackHandler(enabled = state.hasChanges, onBack = tryBack)

    Column(Modifier.fillMaxSize()) {
        BackTopBar(
            title = if (state.multi) stringResource(R.string.tags_title_many, state.tracks.size) else stringResource(R.string.tags_title_one),
            onBack = tryBack,
        ) {
            IconButton(onClick = vm::save, enabled = !state.loading && state.saving == null) {
                Icon(Icons.Default.Check, stringResource(R.string.action_save))
            }
        }
        state.saving?.let { (done, total) ->
            LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.tags_saving, done + 1, total),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (state.loading) {
            ShimmerLines(Modifier.fillMaxSize(), lines = 8, lineHeight = 48.dp)
            return@Column
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkSection(
                state = state,
                onPick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onRemove = vm::removeArtwork,
            )
            if (!state.multi) {
                OutlinedButton(onClick = vm::lookupMetadata, enabled = lookup != MetadataLookupState.Loading && !downloadingCover, modifier = Modifier.fillMaxWidth()) {
                    if (downloadingCover || lookup == MetadataLookupState.Loading) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.TravelExplore, null, Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(
                            when {
                                downloadingCover -> R.string.metadata_downloading_cover
                                lookup == MetadataLookupState.Loading -> R.string.metadata_searching
                                else -> R.string.action_lookup_metadata
                            },
                        ),
                    )
                }
            }
            if (state.readError) {
                Text(stringResource(R.string.tags_read_error), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            FieldRows(state, genres, vm::onFieldChange)
            if (!state.multi) {
                state.tracks.firstOrNull()?.let { t ->
                    Text(
                        stringResource(R.string.tag_file, t.relativePath + t.displayName),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    pluralStringResource(R.plurals.songs_count, state.tracks.size, state.tracks.size) + ": " +
                        state.tracks.joinToString(" · ") { it.title },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    (lookup as? MetadataLookupState.Results)?.let { results ->
        MetadataResultsSheet(results.items, onPick = { confirming = it }, onDismiss = vm::closeLookup)
    }
    if (lookup == MetadataLookupState.Error) {
        AlertDialog(
            onDismissRequest = vm::closeLookup,
            text = { Text(stringResource(R.string.metadata_error)) },
            confirmButton = { TextButton(onClick = vm::closeLookup) { Text(stringResource(android.R.string.ok)) } },
        )
    }
    confirming?.let { s ->
        var includeCover by remember(s) { mutableStateOf(s.releaseId != null || s.releaseGroupId != null) }
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = { Text(stringResource(R.string.metadata_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    s.fields.filterKeys { it in state.visibleFields }.forEach { (field, value) ->
                        Row {
                            Text(stringResource(field.label) + ": ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                    }
                    if (s.hasCoverSource) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            Checkbox(checked = includeCover, onCheckedChange = { includeCover = it })
                            Text(stringResource(R.string.metadata_include_cover), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.applySuggestion(s, includeCover); confirming = null }) { Text(stringResource(R.string.metadata_apply)) }
            },
            dismissButton = { TextButton(onClick = { confirming = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.tags_discard_title)) },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onBack() }) { Text(stringResource(R.string.action_discard)) } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun ArtworkSection(state: TagEditorState, onPick: () -> Unit, onRemove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val modifier = Modifier.size(120.dp).clip(MaterialTheme.shapes.medium)
        val preview = state.artworkPreview
        when {
            preview != null -> Image(preview, null, modifier, contentScale = ContentScale.Crop)
            state.artwork == ArtworkEdit.Remove -> Artwork(null, modifier, iconSize = 40.dp)
            else -> Artwork(state.tracks.firstOrNull()?.contentUri, modifier, iconSize = 40.dp)
        }
        Spacer(Modifier.width(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.tags_artwork), style = MaterialTheme.typography.titleSmall)
            FilledTonalButton(onClick = onPick) {
                Icon(Icons.Default.Image, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.tags_artwork_change))
            }
            val canRemove = (state.hasArtwork && state.artwork != ArtworkEdit.Remove) || state.artworkPreview != null
            OutlinedButton(onClick = onRemove, enabled = canRemove) {
                Icon(Icons.Default.ImageNotSupported, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.tags_artwork_remove))
            }
        }
    }
    if (state.artworkMixed) {
        Text(stringResource(R.string.tags_artwork_mixed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FieldRows(state: TagEditorState, genres: List<String>, onChange: (TagField, String) -> Unit) {
    val fields = state.visibleFields
    var genreFocused by remember { mutableStateOf(false) }
    @Composable
    fun field(f: TagField, modifier: Modifier = Modifier.fillMaxWidth()) {
        val s = state.fields.getValue(f)
        val numeric = f == TagField.YEAR || f == TagField.TRACK || f == TagField.DISC
        OutlinedTextField(
            value = s.value,
            onValueChange = { onChange(f, it) },
            label = { Text(stringResource(f.label)) },
            placeholder = if (s.mixed) ({ Text(stringResource(R.string.tag_mixed)) }) else null,
            supportingText = if (s.mixed && s.value.isEmpty()) ({ Text(stringResource(R.string.tag_mixed)) }) else null,
            singleLine = f != TagField.COMMENT,
            keyboardOptions = KeyboardOptions(
                capitalization = if (numeric) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
                keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
                imeAction = ImeAction.Next,
            ),
            modifier = if (f == TagField.GENRE) modifier.onFocusChanged { genreFocused = it.isFocused } else modifier,
        )
    }
    fields.filter { it !in NUMBER_ROW && it != TagField.COMPOSER && it != TagField.COMMENT }.forEach { f ->
        field(f)
        if (f == TagField.GENRE && genreFocused) GenreSuggestions(state.fields.getValue(f).value, genres) { onChange(f, it) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NUMBER_ROW.filter { it in fields }.forEach { field(it, Modifier.weight(1f)) }
    }
    field(TagField.COMPOSER)
    field(TagField.COMMENT)
}

/** Géneros existentes que empiezan por lo escrito (o todos si está vacío), para no crear variantes. */
@Composable
private fun GenreSuggestions(typed: String, genres: List<String>, onPick: (String) -> Unit) {
    val query = typed.trim()
    val matches = remember(query, genres) {
        genres.filter { it.startsWith(query, ignoreCase = true) && !it.equals(query, ignoreCase = true) }.take(12)
    }
    if (matches.isEmpty()) return
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 0.dp)) {
        items(matches) { g -> SuggestionChip(onClick = { onPick(g) }, label = { Text(g) }) }
    }
}

private val NUMBER_ROW = listOf(TagField.YEAR, TagField.TRACK, TagField.DISC)

private val TagField.label: Int
    get() = when (this) {
        TagField.TITLE -> R.string.tag_title
        TagField.ARTIST -> R.string.tag_artist
        TagField.ALBUM -> R.string.tag_album
        TagField.ALBUM_ARTIST -> R.string.tag_album_artist
        TagField.GENRE -> R.string.tag_genre
        TagField.YEAR -> R.string.tag_year
        TagField.TRACK -> R.string.tag_track
        TagField.DISC -> R.string.tag_disc
        TagField.COMPOSER -> R.string.tag_composer
        TagField.COMMENT -> R.string.tag_comment
    }

/** Propuestas de MusicBrainz: una fila por edición (álbum, año, pista). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun MetadataResultsSheet(items: List<MetadataSuggestion>, onPick: (MetadataSuggestion) -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp)) {
            Text(
                stringResource(R.string.metadata_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            if (items.isEmpty()) {
                Text(
                    stringResource(R.string.metadata_empty), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp),
                )
            } else {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
                    items(items) { s ->
                        Column(
                            Modifier.fillMaxWidth().clickable { onPick(s) }.padding(horizontal = 20.dp, vertical = 12.dp),
                        ) {
                            Text(
                                s.title + " · " + s.artist, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            val details = listOfNotNull(
                                s.album,
                                s.year,
                                s.trackNumber?.let { stringResource(R.string.tag_track) + " " + it },
                                s.durationMs?.let(::formatDuration),
                            ).joinToString(" · ")
                            if (details.isNotEmpty()) {
                                Text(
                                    details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.metadata_source), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
    }
}
