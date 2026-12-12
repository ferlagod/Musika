package com.ferlagod.musika.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.ui.playlists.LocalPlaylistPicker
import com.ferlagod.musika.ui.theme.tabular

/**
 * Selección múltiple de una lista. Se activa con una pulsación larga; mientras hay algo
 * seleccionado, tocar una fila la marca o desmarca en vez de abrirla.
 */
@Stable
class SelectionState<K : Any> {
    // Mapa para conservar el orden de selección y tener búsquedas O(1)
    private val keys = mutableStateMapOf<K, Unit>()

    val active: Boolean by derivedStateOf { keys.isNotEmpty() }
    val count: Int get() = keys.size
    val selected: Set<K> get() = keys.keys

    fun isSelected(key: K): Boolean = key in keys
    fun toggle(key: K) { if (keys.remove(key) == null) keys[key] = Unit }
    fun selectAll(all: Collection<K>) {
        // Si ya estaba todo, «Seleccionar todo» deselecciona (como en Archivos de Google)
        if (all.isNotEmpty() && all.all { it in keys }) keys.clear() else all.forEach { keys[it] = Unit }
    }
    fun clear() = keys.clear()
    /** Quita lo que ya no existe en la lista (p. ej. tras borrar o filtrar). */
    fun retain(existing: Set<K>) { keys.keys.filter { it !in existing }.forEach { keys.remove(it) } }
}

/** Selección que sobrevive a recomposiciones; «Atrás» la cancela antes de salir de la pantalla. */
@Composable
fun <K : Any> rememberSelection(): SelectionState<K> {
    val state = remember { SelectionState<K>() }
    BackHandler(enabled = state.active) { state.clear() }
    return state
}

/** Acción en lote de [SelectionBar]. */
data class BatchAction(val icon: ImageVector, val label: String, val onClick: () -> Unit)

/**
 * Barra contextual superior del modo selección: cerrar, contador y «Seleccionar todo», y debajo las
 * acciones en lote como píldoras desplazables (caben todas sin menús escondidos).
 */
@Composable
fun SelectionBar(
    count: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    actions: List<BatchAction>,
    modifier: Modifier = Modifier,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(bottom = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, stringResource(R.string.action_clear_selection)) }
                AnimatedContent(count, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "selCount", modifier = Modifier.weight(1f)) { n ->
                    Text(
                        pluralStringResource(R.plurals.selected_count, n, n),
                        style = MaterialTheme.typography.titleLarge.tabular, fontWeight = FontWeight.SemiBold,
                    )
                }
                IconButton(onClick = onSelectAll) { Icon(Icons.Default.SelectAll, stringResource(R.string.action_select_all)) }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                actions.forEach { BatchChip(it) }
            }
        }
    }
}

@Composable
private fun BatchChip(action: BatchAction) {
    Row(
        Modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = action.onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(action.icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(action.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/**
 * Acciones en lote estándar sobre canciones: a continuación, a la cola, a una lista, editar
 * etiquetas y, si se indica, quitar. [tracks] se evalúa al pulsar, con la selección de ese momento;
 * después la selección se cierra con [onDone].
 */
@Composable
fun trackBatchActions(
    vm: TrackListViewModel,
    tracks: () -> List<LocalTrack>,
    onEditTags: (List<Long>) -> Unit,
    onDone: () -> Unit,
    removeLabel: String? = null,
    onRemove: ((List<LocalTrack>) -> Unit)? = null,
): List<BatchAction> {
    val picker = LocalPlaylistPicker.current
    fun run(block: (List<LocalTrack>) -> Unit): () -> Unit = {
        val list = tracks()
        if (list.isNotEmpty()) block(list)
        onDone()
    }
    return buildList {
        add(BatchAction(Icons.AutoMirrored.Filled.PlaylistPlay, stringResource(R.string.action_play_next), run { vm.playNext(it) }))
        add(BatchAction(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(R.string.action_add_to_queue), run { vm.addToQueue(it) }))
        if (picker != null) {
            add(BatchAction(Icons.Default.LibraryAdd, stringResource(R.string.action_add_to_playlist), run { list -> picker.open(list.map { it.id }) }))
        }
        add(BatchAction(Icons.Default.Edit, stringResource(R.string.action_edit_tags), run { list -> onEditTags(list.map { it.id }) }))
        if (onRemove != null && removeLabel != null) {
            add(BatchAction(Icons.Default.RemoveCircleOutline, removeLabel, run(onRemove)))
        }
    }
}

/** Marca de selección sobre una carátula o icono: círculo con el check. */
@Composable
fun SelectionCheck(selected: Boolean, modifier: Modifier = Modifier) {
    val shape = androidx.compose.foundation.shape.CircleShape
    Box(
        modifier
            .size(24.dp)
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.3f))
            // Sin marcar: aro claro, legible sobre cualquier carátula
            .then(if (selected) Modifier else Modifier.border(2.dp, Color.White.copy(alpha = 0.9f), shape)),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                Icons.Default.Check, null,
                tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp),
            )
        }
    }
}
