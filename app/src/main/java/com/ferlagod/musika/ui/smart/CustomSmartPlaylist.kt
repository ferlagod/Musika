package com.ferlagod.musika.ui.smart

import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.CustomSmartPlaylist
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.SmartRules
import com.ferlagod.musika.domain.model.SmartSort
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.SmartPlaylistRepository
import com.ferlagod.musika.ui.common.TrackActions
import com.ferlagod.musika.ui.common.TrackListViewModel
import com.ferlagod.musika.ui.library.BackTopBar
import com.ferlagod.musika.ui.library.CustomSmartIcon
import com.ferlagod.musika.ui.library.LibraryNav
import com.ferlagod.musika.ui.library.SmartPlaylistDetail
import com.ferlagod.musika.ui.navigation.CustomSmartPlaylistRoute
import com.ferlagod.musika.ui.navigation.SmartPlaylistEditorRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

private val sharing = SharingStarted.WhileSubscribed(5_000)

@HiltViewModel
class CustomSmartPlaylistViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repository: SmartPlaylistRepository,
    playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {
    val id: Long = savedState.toRoute<CustomSmartPlaylistRoute>().id

    val playlist: StateFlow<CustomSmartPlaylist?> = repository.observeAll().map { all -> all.firstOrNull { it.id == id } }
        .stateIn(viewModelScope, sharing, null)

    val tracks: StateFlow<List<LocalTrack>?> =
        repository.observeTracks(repository.observeAll().map { all -> all.filter { it.id == id }.map { it.rules } })
            .map { it.firstOrNull() }
            .stateIn(viewModelScope, sharing, null)

    val currentTrackId = playback.state.map { it.currentTrackId }.distinctUntilChanged().stateIn(viewModelScope, sharing, null)

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        repository.delete(id)
        onDone()
    }
}

@Composable
fun CustomSmartPlaylistScreen(nav: LibraryNav, onBack: () -> Unit, vm: CustomSmartPlaylistViewModel = hiltViewModel()) {
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val tracks by vm.tracks.collectAsStateWithLifecycle()
    val current by vm.currentTrackId.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val name = playlist?.name.orEmpty()
    SmartPlaylistDetail(
        title = name, icon = CustomSmartIcon, tint = MaterialTheme.colorScheme.primary,
        loaded = tracks, current = current, vm = vm, nav = nav, onBack = onBack,
        actions = {
            IconButton(onClick = { nav.toSmartPlaylistEditor(vm.id) }) { Icon(Icons.Default.Edit, stringResource(R.string.smart_edit)) }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, stringResource(R.string.action_delete_playlist)) }
        },
    )
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.action_delete_playlist)) },
            text = { Text(stringResource(R.string.smart_delete_confirm, name)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.delete(onBack) }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@HiltViewModel
class SmartPlaylistEditorViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val repository: SmartPlaylistRepository,
    library: LibraryRepository,
    private val json: Json,
) : ViewModel() {
    private val id: Long = savedState.toRoute<SmartPlaylistEditorRoute>().id
    val isNew: Boolean = id == 0L

    // Estado de Compose (el texto se escribe sin saltos) copiado al SavedStateHandle: sobrevive a que Android cierre la app
    var name by mutableStateOf(savedState.get<String>(KEY_NAME).orEmpty())
        private set
    var rules by mutableStateOf(savedState.get<String>(KEY_RULES)?.let { json.decodeFromString(SmartRules.serializer(), it) } ?: SmartRules())
        private set

    val genres: StateFlow<List<String>> = library.observeGenres()
        .map { all -> all.sortedByDescending { it.trackCount }.map { it.name } }
        .stateIn(viewModelScope, sharing, emptyList())

    /** Cuántas canciones cumplen las reglas tal y como están. */
    val count: StateFlow<Int?> = repository.observeTracks(snapshotFlow { listOf(rules) }).map { it.first().size }
        .stateIn(viewModelScope, sharing, null)

    init {
        if (!isNew && savedState.get<Boolean>(KEY_LOADED) != true) {
            viewModelScope.launch {
                repository.observeAll().first().firstOrNull { it.id == id }?.let {
                    setTitle(it.name)
                    update { _ -> it.rules }
                }
                savedState[KEY_LOADED] = true
            }
        }
    }

    fun setTitle(value: String) {
        name = value
        savedState[KEY_NAME] = value
    }

    fun update(transform: (SmartRules) -> SmartRules) {
        rules = transform(rules)
        savedState[KEY_RULES] = json.encodeToString(SmartRules.serializer(), rules)
    }

    fun save(fallbackName: String, onDone: () -> Unit) = viewModelScope.launch {
        repository.save(id.takeIf { !isNew }, name.trim().ifEmpty { fallbackName }, rules)
        onDone()
    }

    private companion object {
        const val KEY_NAME = "name"
        const val KEY_RULES = "rules"
        const val KEY_LOADED = "loaded"
    }
}

/** Géneros a la vista antes de pulsar «Ver más». */
private const val GENRES_VISIBLE = 12

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartPlaylistEditorScreen(onBack: () -> Unit, vm: SmartPlaylistEditorViewModel = hiltViewModel()) {
    val rules = vm.rules
    val genres by vm.genres.collectAsStateWithLifecycle()
    val count by vm.count.collectAsStateWithLifecycle()
    var allGenres by rememberSaveable { mutableStateOf(false) }
    val fallbackName = stringResource(R.string.smart_default_name)
    val any = stringResource(R.string.smart_any)

    Column(Modifier.fillMaxSize().imePadding()) {
        BackTopBar(stringResource(if (vm.isNew) R.string.smart_new else R.string.smart_edit), onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.smart_rules_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Field(vm.name, vm::setTitle, stringResource(R.string.smart_name), Modifier.fillMaxWidth())
            if (genres.isNotEmpty()) {
                // Los elegidos siempre a la vista, aunque sean de los menos frecuentes
                val visible = if (allGenres) genres else (rules.genres + genres.take(GENRES_VISIBLE)).distinct()
                Section(stringResource(R.string.stats_genres)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        visible.forEach { g ->
                            val selected = g in rules.genres
                            FilterChip(
                                selected = selected,
                                onClick = { vm.update { it.copy(genres = if (selected) it.genres - g else it.genres + g) } },
                                label = { Text(g) },
                                leadingIcon = checkIcon(selected),
                            )
                        }
                    }
                    if (genres.size > GENRES_VISIBLE) {
                        TextButton(onClick = { allGenres = !allGenres }) {
                            Text(stringResource(if (allGenres) R.string.stats_show_less else R.string.stats_show_more))
                        }
                    }
                }
            }
            Field(rules.artist, { v -> vm.update { it.copy(artist = v) } }, stringResource(R.string.smart_artist), Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                YearField(rules.yearFrom, stringResource(R.string.smart_year_from), Modifier.weight(1f)) { v -> vm.update { it.copy(yearFrom = v) } }
                YearField(rules.yearTo, stringResource(R.string.smart_year_to), Modifier.weight(1f)) { v -> vm.update { it.copy(yearTo = v) } }
            }
            Choices(
                stringResource(R.string.smart_plays),
                listOf<Pair<Pair<Int?, Int?>, String>>((null to null) to any, (null to 0) to stringResource(R.string.smart_plays_never)) +
                    listOf(1, 5, 10, 25).map { (it to null) to stringResource(R.string.smart_plays_min, it) },
                rules.minPlays to rules.maxPlays,
            ) { (min, max) -> vm.update { it.copy(minPlays = min, maxPlays = max) } }
            Choices(
                stringResource(R.string.smart_added),
                listOf<Pair<Int?, String>>(null to any) + listOf(7, 30, 90, 365).map { it to stringResource(R.string.smart_days, it) },
                rules.addedWithinDays,
            ) { v -> vm.update { it.copy(addedWithinDays = v) } }
            Choices(
                stringResource(R.string.smart_silent),
                listOf<Pair<Int?, String>>(null to any) + listOf(30, 90, 180, 365).map { it to stringResource(R.string.smart_days, it) },
                rules.notPlayedForDays,
            ) { v -> vm.update { it.copy(notPlayedForDays = v) } }
            Column {
                SwitchRow(stringResource(R.string.smart_only_favorites), rules.onlyFavorites) { v -> vm.update { it.copy(onlyFavorites = v) } }
                SwitchRow(stringResource(R.string.smart_only_lossless), rules.onlyLossless) { v -> vm.update { it.copy(onlyLossless = v) } }
            }
            Choices(
                stringResource(R.string.smart_sort),
                SmartSort.entries.map { it to stringResource(it.label) },
                rules.sort,
            ) { v -> vm.update { it.copy(sort = v) } }
            Choices(
                stringResource(R.string.smart_limit),
                listOf<Pair<Int?, String>>(null to stringResource(R.string.smart_no_limit)) + listOf(25, 50, 100, 200).map { it to it.toString() },
                rules.limit,
            ) { v -> vm.update { it.copy(limit = v) } }
        }
        Button(onClick = { vm.save(fallbackName, onBack) }, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            val songs = count?.let { " · " + pluralStringResource(R.plurals.songs_count, it, it) }.orEmpty()
            Text(stringResource(R.string.action_save) + songs)
        }
    }
}

private val SmartSort.label: Int
    get() = when (this) {
        SmartSort.TITLE -> R.string.smart_sort_title
        SmartSort.ARTIST -> R.string.smart_sort_artist
        SmartSort.NEWEST -> R.string.smart_sort_newest
        SmartSort.MOST_PLAYED -> R.string.smart_sort_most_played
        SmartSort.LEAST_RECENT -> R.string.smart_sort_least_recent
    }

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
        content()
    }
}

/** Marca de elegido: solo con el color del tema apenas se distingue sobre negro. */
private fun checkIcon(selected: Boolean): (@Composable () -> Unit)? =
    if (selected) ({ Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }) else null

/** Opciones excluyentes en fichas. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Section(title) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, label) -> 
                FilterChip(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    label = { Text(label) },
                    leadingIcon = checkIcon(value == selected),
                )
            }
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, numeric: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(if (numeric) v.filter(Char::isDigit).take(4) else v) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = if (numeric) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = modifier,
    )
}

@Composable
private fun YearField(value: Int?, label: String, modifier: Modifier, onChange: (Int?) -> Unit) =
    Field(value?.toString().orEmpty(), { v -> onChange(v.toIntOrNull()) }, label, modifier, numeric = true)

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
