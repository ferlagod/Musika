package com.ferlagod.musika.ui.stats

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.repository.FavoritesRepository
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.PlayHistoryRepository
import com.ferlagod.musika.domain.stats.AlbumStat
import com.ferlagod.musika.domain.stats.GenreStat
import com.ferlagod.musika.domain.stats.ListeningStats
import com.ferlagod.musika.domain.stats.StatsReport
import com.ferlagod.musika.domain.stats.StatsReports
import com.ferlagod.musika.domain.stats.StatsPeriod
import com.ferlagod.musika.domain.stats.TrackStat
import com.ferlagod.musika.ui.common.ArtistAvatar
import com.ferlagod.musika.ui.common.Artwork
import com.ferlagod.musika.ui.common.EmptyState
import com.ferlagod.musika.ui.common.PillChip
import com.ferlagod.musika.ui.common.ShimmerTrackList
import com.ferlagod.musika.ui.common.TrackActions
import com.ferlagod.musika.ui.common.TrackListViewModel
import com.ferlagod.musika.ui.library.BackTopBar
import com.ferlagod.musika.ui.library.genreColor
import com.ferlagod.musika.ui.theme.tabular
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.ZoneId
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class StatsViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    history: PlayHistoryRepository,
    library: LibraryRepository,
    favorites: FavoritesRepository,
    actions: TrackActions,
) : TrackListViewModel(actions) {

    /** Qué se mira: el periodo, cuántos hacia atrás (0 = el actual) y cómo se ordenan los rankings. */
    data class Selection(val period: StatsPeriod, val offset: Int, val byTime: Boolean)

    val selection: StateFlow<Selection> = combine(
        savedState.getStateFlow(KEY_PERIOD, StatsPeriod.MONTH),
        savedState.getStateFlow(KEY_OFFSET, 0),
        savedState.getStateFlow(KEY_BY_TIME, false),
        ::Selection,
    ).stateIn(viewModelScope, SharingStarted.Eagerly, Selection(StatsPeriod.MONTH, 0, false))

    /** null mientras se calcula el primero. Se actualiza con cada nueva escucha o cambio en Favoritas. */
    val report: StateFlow<Pair<Selection, StatsReport>?> = combine(
        selection,
        history.observeEventsSince(0),
        library.observeAllTracks().map { list -> list.associateBy { it.id } },
        favorites.observeFavorites().map { ListeningStats.topLikedArtists(it, TOP_COUNT) },
    ) { sel, events, byId, likedArtists ->
        val report = StatsReports.build(
            events, byId, sel.period, sel.offset, System.currentTimeMillis(), ZoneId.systemDefault(), sel.byTime, TOP_COUNT,
        )
        sel to report.copy(summary = report.summary.copy(topLikedArtists = likedArtists))
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setPeriod(p: StatsPeriod) {
        savedState[KEY_OFFSET] = 0
        savedState[KEY_PERIOD] = p
    }

    fun move(by: Int) {
        savedState[KEY_OFFSET] = (selection.value.offset + by).coerceAtMost(0)
    }

    fun setByTime(byTime: Boolean) {
        savedState[KEY_BY_TIME] = byTime
    }

    private companion object {
        const val KEY_PERIOD = "period"
        const val KEY_OFFSET = "offset"
        const val KEY_BY_TIME = "by_time"
        const val TOP_COUNT = 25
    }
}

@Composable
fun StatsScreen(
    onBack: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    vm: StatsViewModel = hiltViewModel(),
) {
    val selection by vm.selection.collectAsStateWithLifecycle()
    val loaded by vm.report.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        BackTopBar(stringResource(R.string.stats_title), onBack)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(StatsPeriod.entries) { p ->
                PillChip(stringResource(p.label), selected = p == selection.period, onClick = { vm.setPeriod(p) })
            }
        }
        val current = loaded
        if (current == null) {
            ShimmerTrackList(Modifier.fillMaxSize())
        } else {
            current.second.range?.let { range ->
                PeriodNavigator(
                    title = rangeTitle(current.first.period, range),
                    onPrevious = if (current.second.hasOlder) ({ vm.move(-1) }) else null,
                    onNext = if (current.first.offset < 0) ({ vm.move(1) }) else null,
                )
            }
            AnimatedContent(
                current, transitionSpec = { fadeIn() togetherWith fadeOut() },
                contentKey = { it.first.copy(byTime = false) }, label = "stats",
            ) { (sel, report) ->
                StatsContent(
                    report = report,
                    selection = sel,
                    onByTime = vm::setByTime,
                    onPlayTopTracks = { index -> vm.play(report.summary.topTracks.map { it.track }, index) },
                    onOpenAlbum = onOpenAlbum,
                    onOpenArtist = onOpenArtist,
                    onOpenGenre = onOpenGenre,
                )
            }
        }
    }
}

private val StatsPeriod.label: Int
    get() = when (this) {
        StatsPeriod.WEEK -> R.string.stats_week
        StatsPeriod.MONTH -> R.string.stats_month
        StatsPeriod.YEAR -> R.string.stats_year
        StatsPeriod.ALL -> R.string.stats_all
    }

/** Canciones a la vista antes de pulsar «Ver más». */
private const val TOP_VISIBLE = 5

@Composable
private fun StatsContent(
    report: StatsReport,
    selection: StatsViewModel.Selection,
    onByTime: (Boolean) -> Unit,
    onPlayTopTracks: (Int) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
) {
    val s = report.summary
    var showAll by rememberSaveable { mutableStateOf(false) }
    val visibleTracks = if (showAll) s.topTracks else s.topTracks.take(TOP_VISIBLE)
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            // Sin escuchas en el periodo, las favoritas se siguen mostrando debajo del aviso
            if (s.isEmpty) {
                EmptyState(stringResource(R.string.stats_empty), Modifier.fillMaxWidth(), icon = Icons.Default.Insights)
            } else {
                HeroCard(report, selection)
            }
        }
        if (!s.isEmpty) {
            item { StatTiles(report) }
            item { ActivityChart(report.activity) }
            item { HoursChart(report.hours) }
            item {
                Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillChip(stringResource(R.string.stats_order_plays), selected = !selection.byTime, onClick = { onByTime(false) })
                    PillChip(stringResource(R.string.stats_order_time), selected = selection.byTime, onClick = { onByTime(true) })
                }
            }
        }
        if (s.topTracks.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.stats_top_tracks),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { onPlayTopTracks(0) }) {
                        Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_play))
                    }
                }
            }
            itemsIndexed(visibleTracks, key = { _, t -> "t" + t.track.id }) { i, t ->
                TopTrackRow(i + 1, t, statDetail(t.plays, t.listenedMs, selection.byTime)) { onPlayTopTracks(i) }
            }
            if (s.topTracks.size > TOP_VISIBLE) {
                item {
                    TextButton(onClick = { showAll = !showAll }, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(stringResource(if (showAll) R.string.stats_show_less else R.string.stats_show_more))
                    }
                }
            }
        }
        if (s.topArtists.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.stats_top_artists)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(s.topArtists, key = { it.name }) { a -> ArtistItem(a.name, statDetail(a.plays, a.listenedMs, selection.byTime)) { onOpenArtist(a.name) } }
                }
            }
        }
        if (s.topLikedArtists.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.stats_top_liked_artists)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(s.topLikedArtists, key = { it.name }) { a ->
                        ArtistItem(a.name, pluralStringResource(R.plurals.songs_count, a.likedTracks, a.likedTracks)) { onOpenArtist(a.name) }
                    }
                }
            }
        }
        if (s.topAlbums.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.stats_top_albums)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(s.topAlbums, key = { it.albumKey }) { a -> AlbumItem(a) { onOpenAlbum(a.albumKey) } }
                }
            }
        }
        if (s.genres.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.stats_genres)) }
            itemsIndexed(s.genres, key = { _, g -> "g" + (g.name ?: "") }) { i, g ->
                GenreBar(g, maxShare = s.genres.first().share, delayMs = i * 70) { g.name?.let(onOpenGenre) }
            }
        }
    }
}

/** `12 h 34 min` o `34 min`. */
@Composable
internal fun formatListened(ms: Long): String {
    val totalMin = (ms / 60_000).toInt()
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) stringResource(R.string.stats_hours_minutes, h, m) else stringResource(R.string.stats_minutes, m)
}

@Composable
private fun HeroCard(report: StatsReport, selection: StatsViewModel.Selection) {
    val s = report.summary
    val scheme = MaterialTheme.colorScheme
    val endColor = androidx.compose.ui.graphics.lerp(scheme.primaryContainer, scheme.surfaceContainerHigh, 0.45f)
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(scheme.primaryContainer, endColor)))
            .padding(24.dp),
    ) {
        Text(stringResource(R.string.stats_listened).uppercase(), style = MaterialTheme.typography.labelMedium, color = scheme.onPrimaryContainer.copy(alpha = 0.75f))
        Spacer(Modifier.height(4.dp))
        Text(
            formatListened(s.totalListenedMs),
            style = MaterialTheme.typography.displaySmall.tabular,
            fontWeight = FontWeight.Bold,
            color = scheme.onPrimaryContainer,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            pluralStringResource(R.plurals.stats_plays, s.plays, s.plays) + " · " +
                pluralStringResource(R.plurals.stats_distinct_tracks, s.distinctTracks, s.distinctTracks),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onPrimaryContainer.copy(alpha = 0.85f),
        )
        report.previousListenedMs?.let { previous ->
            Spacer(Modifier.height(12.dp))
            Comparison(s.totalListenedMs, previous, selection, scheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun TopTrackRow(rank: Int, t: TrackStat, detail: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            rank.toString(), style = MaterialTheme.typography.titleLarge.tabular, fontWeight = FontWeight.Bold,
            color = if (rank == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(32.dp),
        )
        Artwork(t.track.contentUri, Modifier.size(52.dp), MaterialTheme.shapes.small)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.track.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.track.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            detail,
            style = MaterialTheme.typography.labelLarge.tabular, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ArtistItem(name: String, detail: String, onClick: () -> Unit) {
    Column(
        Modifier.width(96.dp).clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ArtistAvatar(name, 88.dp)
        Spacer(Modifier.height(8.dp))
        Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            detail,
            style = MaterialTheme.typography.labelSmall.tabular, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AlbumItem(a: AlbumStat, onClick: () -> Unit) {
    Column(Modifier.width(132.dp).clip(MaterialTheme.shapes.medium).clickable(onClick = onClick)) {
        Artwork(a.coverTrack.contentUri, Modifier.size(132.dp), MaterialTheme.shapes.medium, iconSize = 40.dp)
        Spacer(Modifier.height(6.dp))
        Text(a.album, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(a.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Barra horizontal que crece al aparecer, escalonada para que se lea como un gráfico. */
@Composable
private fun GenreBar(g: GenreStat, maxShare: Float, delayMs: Int, onClick: () -> Unit) {
    val name = g.name ?: stringResource(R.string.stats_unknown_genre)
    val progress = remember(g.name, g.share) { Animatable(0f) }
    LaunchedEffect(g.name, g.share) {
        progress.animateTo(1f, tween(durationMillis = 700, delayMillis = delayMs, easing = FastOutSlowInEasing))
    }
    val color = if (g.name != null) genreColor(g.name) else MaterialTheme.colorScheme.outline
    Column(
        Modifier.fillMaxWidth().clickable(enabled = g.name != null, onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${(g.share * 100).roundToInt()} %", style = MaterialTheme.typography.labelLarge.tabular, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            val fraction = (g.share / maxShare.coerceAtLeast(0.0001f)).coerceIn(0f, 1f) * progress.value
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).clip(RoundedCornerShape(5.dp)).background(color))
        }
    }
}
