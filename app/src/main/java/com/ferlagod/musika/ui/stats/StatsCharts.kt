package com.ferlagod.musika.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.stats.ActivityBar
import com.ferlagod.musika.domain.stats.StatsPeriod
import com.ferlagod.musika.domain.stats.StatsRange
import com.ferlagod.musika.domain.stats.StatsReport
import com.ferlagod.musika.ui.theme.tabular
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
private fun locale(): Locale = LocalConfiguration.current.locales[0]

private fun LocalDate.format(pattern: String, locale: Locale): String = format(DateTimeFormatter.ofPattern(pattern, locale))

/** `7 – 13 dic`, `diciembre 2026` o `2026`. */
@Composable
internal fun rangeTitle(period: StatsPeriod, range: StatsRange): String {
    val l = locale()
    return when (period) {
        StatsPeriod.WEEK -> {
            val last = range.end.minusDays(1)
            range.start.format(if (range.start.month == last.month) "d" else "d MMM", l) + " – " + last.format("d MMM yyyy", l)
        }
        StatsPeriod.MONTH -> range.start.format("LLLL yyyy", l).replaceFirstChar { it.titlecase(l) }
        else -> range.start.year.toString()
    }
}

/** Flechas para ver semanas, meses o años anteriores; sin acción quedan desactivadas. */
@Composable
internal fun PeriodNavigator(title: String, onPrevious: (() -> Unit)?, onNext: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onPrevious?.invoke() }, enabled = onPrevious != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.stats_previous))
        }
        Text(
            title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { onNext?.invoke() }, enabled = onNext != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.stats_next))
        }
    }
}

/** «12 % más que el mes anterior», con flecha: el sentido no depende del color. */
@Composable
internal fun Comparison(current: Long, previous: Long, selection: StatsViewModel.Selection, color: Color) {
    val percent = ((current - previous) * 100.0 / previous.coerceAtLeast(1)).roundToInt()
    val (more, less, same) = when (selection.period) {
        StatsPeriod.WEEK -> Triple(R.string.stats_more_than_week, R.string.stats_less_than_week, R.string.stats_same_as_week)
        StatsPeriod.MONTH -> Triple(R.string.stats_more_than_month, R.string.stats_less_than_month, R.string.stats_same_as_month)
        else -> Triple(R.string.stats_more_than_year, R.string.stats_less_than_year, R.string.stats_same_as_year)
    }
    val text = when {
        percent > 0 -> stringResource(more, percent)
        percent < 0 -> stringResource(less, abs(percent))
        else -> stringResource(same)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            when {
                percent > 0 -> Icons.AutoMirrored.Filled.TrendingUp
                percent < 0 -> Icons.AutoMirrored.Filled.TrendingDown
                else -> Icons.AutoMirrored.Filled.TrendingFlat
            },
            null, tint = color, modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            // El periodo en curso va a medias: se avisa de que la comparación también
            if (selection.offset == 0) text + " " + stringResource(R.string.stats_same_point) else text,
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = color,
        )
    }
}

/** Escuchas o tiempo, según por qué se ordene el ranking. */
@Composable
internal fun statDetail(plays: Int, listenedMs: Long, byTime: Boolean): String =
    if (byTime) formatListened(listenedMs) else pluralStringResource(R.plurals.stats_times, plays, plays)

@Composable
internal fun StatTiles(report: StatsReport) {
    @Composable fun days(n: Int) = pluralStringResource(R.plurals.stats_days, n, n)
    val tiles = buildList {
        add(stringResource(R.string.stats_streak) to days(report.currentStreak))
        add(stringResource(R.string.stats_longest_streak) to days(report.longestStreak))
        add(stringResource(R.string.stats_daily_average) to formatListened(report.averagePerActiveDayMs))
        add(stringResource(R.string.stats_active_days) to report.activeDays.toString())
        report.newTracks?.let { add(stringResource(R.string.stats_new_tracks) to it.toString()) }
        report.newArtists?.let { add(stringResource(R.string.stats_new_artists) to it.toString()) }
    }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (label, value) ->
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .semantics(mergeDescendants = true) {}
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Text(value, style = MaterialTheme.typography.titleLarge.tabular, fontWeight = FontWeight.Bold)
                        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ActivityChart(bars: List<ActivityBar>) {
    if (bars.isEmpty()) return
    val l = locale()
    val byDay = bars.first().unit == ChronoUnit.DAYS
    val byYear = bars.first().unit == ChronoUnit.YEARS
    BarChart(
        title = stringResource(R.string.stats_activity),
        values = bars.map { it.listenedMs },
        name = { i -> bars[i].start.format(if (byDay) "EEE d MMM" else if (byYear) "yyyy" else "LLLL yyyy", l) },
        tick = { i ->
            val d = bars[i].start
            when {
                byYear -> d.year.toString()
                !byDay -> if (bars.size <= 12 || i % 3 == 0) d.format("LLLLL", l) else null
                bars.size <= 7 -> d.format("EEEEE", l)
                else -> if (d.dayOfMonth == 1 || d.dayOfMonth % 5 == 0) d.dayOfMonth.toString() else null
            }
        },
    )
}

@Composable
internal fun HoursChart(hours: List<Long>) {
    BarChart(
        title = stringResource(R.string.stats_hours),
        values = hours,
        name = { "%d:00 – %d:59".format(it, it) },
        tick = { if (it % 6 == 0 || it == 23) it.toString() else null },
    )
}

/**
 * Barras de una sola serie. Encima se lee el valor de la barra tocada o, si no hay ninguna, el del
 * máximo. Cada barra es accesible por separado y toda su columna se puede tocar, aunque sea baja.
 */
@Composable
private fun BarChart(title: String, values: List<Long>, name: (Int) -> String, tick: (Int) -> String?) {
    var selected by remember(values) { mutableStateOf<Int?>(null) }
    val max = values.max().coerceAtLeast(1)
    val focus = selected ?: values.indexOf(values.max())
    val reading = name(focus) + " · " + formatListened(values[focus])
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            if (selected == null) stringResource(R.string.stats_peak, reading) else reading,
            style = MaterialTheme.typography.bodyMedium.tabular, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            values.forEachIndexed { i, value ->
                val description = name(i) + ", " + formatListened(value)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(remember { MutableInteractionSource() }, indication = null) { selected = if (selected == i) null else i }
                        .semantics { contentDescription = description },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    if (value > 0) {
                        Box(
                            Modifier
                                .widthIn(max = 24.dp)
                                .fillMaxWidth()
                                // Lo poco escuchado también se ve: como mínimo, un 3 % de alto
                                .fillMaxHeight((value.toFloat() / max).coerceAtLeast(0.03f))
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = if (selected == null || selected == i) 1f else 0.4f)),
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            values.indices.forEach { i ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                    tick(i)?.let {
                        Text(
                            it, style = MaterialTheme.typography.labelSmall.tabular, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, softWrap = false, modifier = Modifier.wrapContentWidth(unbounded = true),
                        )
                    }
                }
            }
        }
    }
}
