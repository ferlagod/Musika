package com.ferlagod.musika.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ferlagod.musika.R
import com.ferlagod.musika.data.local.mediastore.LibraryGrouping
import com.ferlagod.musika.domain.model.FolderKey
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import com.ferlagod.musika.ui.common.ShimmerTrackList
import com.ferlagod.musika.ui.library.BackTopBar
import com.ferlagod.musika.ui.library.SectionTitle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import javax.inject.Inject

/** Carpeta que se puede excluir, con su ruta completa para distinguir las que se llaman igual. */
data class FolderChoice(val key: String, val name: String, val path: String, val trackCount: Int, val excluded: Boolean)

data class ExcludedFoldersState(val excluded: List<FolderChoice>, val all: List<FolderChoice>)

@HiltViewModel
class ExcludedFoldersViewModel @Inject constructor(
    library: LibraryRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    /** Todas las carpetas con música, también las ya excluidas (para poder volver a mostrarlas). */
    val state: StateFlow<ExcludedFoldersState?> = combine(library.observeAllTracks(), settings.settings) { tracks, s ->
        val excluded = s.excludedFolders
        val choices = LibraryGrouping.flatten(LibraryGrouping.folderTree(tracks) { it })
            .map { f ->
                val key = FolderKey.of(f.volumeName, f.path)
                FolderChoice(key, f.name, f.path, f.totalTrackCount, key in excluded)
            }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.path })
        // Una exclusión puede apuntar a una carpeta que ya no tiene música: se enseña igual para poder quitarla
        val byKey = choices.associateBy { it.key }
        val excludedList = excluded.sorted().map { key ->
            byKey[key] ?: FolderChoice(key, FolderKey.pathOf(key).substringAfterLast('/'), FolderKey.pathOf(key), 0, true)
        }
        // Las excluidas van arriba, en su sección; abajo, el resto para elegir
        ExcludedFoldersState(excludedList, choices.filterNot { it.excluded })
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setExcluded(key: String, excluded: Boolean) = viewModelScope.launch { settings.setFolderExcluded(key, excluded) }
}

/**
 * Lista negra de carpetas: marcar una la oculta de toda la biblioteca al momento (la biblioteca se
 * recalcula sola) y desmarcarla la devuelve.
 */
@Composable
fun ExcludedFoldersScreen(onBack: () -> Unit, vm: ExcludedFoldersViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        BackTopBar(stringResource(R.string.settings_excluded_folders), onBack)
        val s = state ?: return@Column ShimmerTrackList()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text(
                    stringResource(R.string.excluded_folders_explain),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            if (s.excluded.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.excluded_folders_section)) }
                items(s.excluded, key = { "x-${it.key}" }) { FolderChoiceRow(it, vm::setExcluded) }
            }
            item { SectionTitle(stringResource(R.string.excluded_folders_all)) }
            items(s.all, key = { "a-${it.key}" }) { FolderChoiceRow(it, vm::setExcluded) }
        }
    }
}

@Composable
private fun FolderChoiceRow(choice: FolderChoice, onToggle: (String, Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(choice.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                "/" + choice.path + if (choice.trackCount > 0) " · " + pluralStringResource(R.plurals.songs_count, choice.trackCount, choice.trackCount) else "",
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        },
        leadingContent = {
            Icon(
                if (choice.excluded) Icons.Default.FolderOff else Icons.Default.Folder, null,
                tint = if (choice.excluded) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        },
        trailingContent = { Checkbox(checked = choice.excluded, onCheckedChange = { onToggle(choice.key, it) }) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable { onToggle(choice.key, !choice.excluded) },
    )
}
