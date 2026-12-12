package com.ferlagod.musika.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.AlbumSort
import com.ferlagod.musika.domain.model.ArtistSort
import com.ferlagod.musika.domain.model.FolderSort
import com.ferlagod.musika.domain.model.TrackSort

/** Opciones de cada selector de orden, con su texto. */
object SortOptions {
    val tracks = listOf(
        TrackSort.TITLE_ASC to R.string.sort_title_asc,
        TrackSort.TITLE_DESC to R.string.sort_title_desc,
        TrackSort.ARTIST to R.string.sort_artist,
        TrackSort.ALBUM to R.string.sort_album,
        TrackSort.DATE_ADDED to R.string.sort_date_added,
        TrackSort.DURATION to R.string.sort_duration,
        TrackSort.YEAR to R.string.sort_year,
    )
    val albums = listOf(
        AlbumSort.TITLE to R.string.sort_album_title,
        AlbumSort.ARTIST to R.string.sort_artist,
        AlbumSort.YEAR to R.string.sort_year,
        AlbumSort.TRACK_COUNT to R.string.sort_track_count,
    )
    val artists = listOf(
        ArtistSort.NAME to R.string.sort_name,
        ArtistSort.TRACK_COUNT to R.string.sort_track_count,
        ArtistSort.ALBUM_COUNT to R.string.sort_album_count,
    )
    val folders = listOf(
        FolderSort.NAME to R.string.sort_name,
        FolderSort.DATE_MODIFIED to R.string.sort_date_modified,
        FolderSort.TRACK_COUNT to R.string.sort_track_count,
    )
}

/**
 * Píldora «⇅ Título (A-Z)» que abre una hoja con los órdenes posibles; el elegido va marcado.
 */
@Composable
fun <T> SortSelector(
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val label = options.firstOrNull { it.first == selected }?.second ?: options.first().second
    Row(
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable { open = true }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Filled.Sort, stringResource(R.string.sort_title), Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(label), style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
    if (open) {
        ActionSheet(
            onDismiss = { open = false },
            header = {
                Column {
                    Text(stringResource(R.string.sort_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
            },
        ) {
            options.forEach { (value, text) ->
                val isSelected = value == selected
                SheetAction(
                    icon = if (isSelected) Icons.Default.Check else null,
                    label = stringResource(text),
                    selected = isSelected,
                    indent = true,
                    onClick = { open = false; onSelect(value) },
                )
            }
        }
    }
}
