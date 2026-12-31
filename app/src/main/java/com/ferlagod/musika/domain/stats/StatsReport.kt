package com.ferlagod.musika.domain.stats

import com.ferlagod.musika.domain.model.LocalTrack
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Fechas de un periodo concreto; [end] es el primer día que ya no entra. */
data class StatsRange(val start: LocalDate, val end: LocalDate)

/** Tiempo escuchado en un día, mes o año ([unit]) que empieza en [start]. */
data class ActivityBar(val start: LocalDate, val unit: ChronoUnit, val listenedMs: Long, val plays: Int)

/** Todo lo que muestra «Tu resumen» para un periodo. */
data class StatsReport(
    val summary: ListeningSummary,
    /** null con «Siempre». */
    val range: StatsRange?,
    /** Tiempo del periodo anterior (si el actual está a medias, hasta la misma altura). Null si el historial no lo cubre entero. */
    val previousListenedMs: Long?,
    val activity: List<ActivityBar>,
    /** Milisegundos escuchados en cada hora del día (0..23). */
    val hours: List<Long>,
    /** Días del periodo en los que se escuchó algo. */
    val activeDays: Int,
    /** Canciones y artistas que sonaron por primera vez en este periodo; null con «Siempre». */
    val newTracks: Int?,
    val newArtists: Int?,
    /** Días seguidos escuchando música hasta hoy, y la mejor racha de siempre. */
    val currentStreak: Int,
    val longestStreak: Int,
    /** Hay escuchas anteriores a este periodo: se puede retroceder. */
    val hasOlder: Boolean,
) {
    val averagePerActiveDayMs: Long get() = if (activeDays == 0) 0 else summary.totalListenedMs / activeDays
}

object StatsReports {
    /** Con «Siempre», hasta dos años se ven por meses; a partir de ahí, por años. */
    private const val MAX_MONTH_BARS = 24

    /** El periodo de [today] desplazado [offset] veces (-1 = el anterior); null con «Siempre». */
    fun rangeOf(period: StatsPeriod, today: LocalDate, offset: Int): StatsRange? {
        val o = offset.toLong()
        return when (period) {
            StatsPeriod.WEEK -> today.minusDays(today.dayOfWeek.value - 1L).plusWeeks(o).let { StatsRange(it, it.plusWeeks(1)) }
            StatsPeriod.MONTH -> today.withDayOfMonth(1).plusMonths(o).let { StatsRange(it, it.plusMonths(1)) }
            StatsPeriod.YEAR -> today.withDayOfYear(1).plusYears(o).let { StatsRange(it, it.plusYears(1)) }
            StatsPeriod.ALL -> null
        }
    }

    /** @param events todo el historial: las rachas y las novedades necesitan lo anterior al periodo. */
    fun build(
        events: List<PlayEvent>,
        tracksById: Map<Long, LocalTrack>,
        period: StatsPeriod,
        offset: Int,
        nowEpochMs: Long,
        zone: ZoneId,
        byTime: Boolean = false,
        topCount: Int = 5,
    ): StatsReport {
        val now = Instant.ofEpochMilli(nowEpochMs).atZone(zone).toLocalDateTime()
        val today = now.toLocalDate()
        val range = rangeOf(period, today, offset)
        val dated = events.map { it to Instant.ofEpochMilli(it.playedAtEpochMs).atZone(zone).toLocalDateTime() }
        val inRange = if (range == null) dated else dated.filter { (_, at) -> at.isIn(range.start, range.end) }

        val hours = LongArray(24)
        inRange.forEach { (e, at) -> hours[at.hour] += e.listenedMs }
        val days = dated.mapTo(HashSet()) { (_, at) -> at.toLocalDate() }

        return StatsReport(
            summary = ListeningStats.compute(inRange.map { it.first }, tracksById, topCount, byTime = byTime),
            range = range,
            previousListenedMs = range?.let { previousListened(dated, period, today, offset, it, now) },
            activity = activity(inRange, period, range, today),
            hours = hours.toList(),
            activeDays = inRange.mapTo(HashSet()) { (_, at) -> at.toLocalDate() }.size,
            newTracks = range?.let { r -> firstTimes(dated) { listOf(it.trackId) }.count { it.isIn(r.start, r.end) } },
            newArtists = range?.let { r ->
                firstTimes(dated) { e -> tracksById[e.trackId]?.artistNames?.map { it.lowercase() }.orEmpty() }.count { it.isIn(r.start, r.end) }
            },
            currentStreak = currentStreak(days, today),
            longestStreak = longestStreak(days),
            hasOlder = range != null && dated.any { (_, at) -> at.toLocalDate() < range.start },
        )
    }

    private fun LocalDateTime.isIn(start: LocalDate, end: LocalDate) = toLocalDate().let { it >= start && it < end }

    private fun previousListened(
        dated: List<Pair<PlayEvent, LocalDateTime>>,
        period: StatsPeriod,
        today: LocalDate,
        offset: Int,
        range: StatsRange,
        now: LocalDateTime,
    ): Long? {
        val previous = rangeOf(period, today, offset - 1) ?: return null
        val start = previous.start.atStartOfDay()
        // Si el historial empezó con ese periodo ya en marcha, compararlo exageraría la subida
        if (dated.none { (_, at) -> at.toLocalDate() <= previous.start }) return null
        // El periodo en curso va a medias: se compara con los mismos días y horas del anterior
        val elapsed = ChronoUnit.SECONDS.between(range.start.atStartOfDay(), now)
        val end = minOf(previous.end.atStartOfDay(), start.plusSeconds(elapsed))
        val events = dated.filter { (_, at) -> at >= start && at < end }
        return if (events.isEmpty()) null else events.sumOf { it.first.listenedMs }
    }

    private fun activity(
        inRange: List<Pair<PlayEvent, LocalDateTime>>,
        period: StatsPeriod,
        range: StatsRange?,
        today: LocalDate,
    ): List<ActivityBar> {
        val first = range?.start ?: inRange.minOfOrNull { it.second }?.toLocalDate() ?: return emptyList()
        val unit = when (period) {
            StatsPeriod.WEEK, StatsPeriod.MONTH -> ChronoUnit.DAYS
            StatsPeriod.YEAR -> ChronoUnit.MONTHS
            StatsPeriod.ALL ->
                if (ChronoUnit.MONTHS.between(first.withDayOfMonth(1), today) < MAX_MONTH_BARS) ChronoUnit.MONTHS else ChronoUnit.YEARS
        }
        fun startOf(d: LocalDate) = when (unit) {
            ChronoUnit.MONTHS -> d.withDayOfMonth(1)
            ChronoUnit.YEARS -> d.withDayOfYear(1)
            else -> d
        }
        val byStart = inRange.groupBy({ startOf(it.second.toLocalDate()) }, { it.first })
        // Con el reloj del móvil atrasado puede haber escuchas «futuras»: también se pintan
        val end = range?.end ?: maxOf(today, inRange.maxOf { it.second }.toLocalDate()).plusDays(1)
        return generateSequence(startOf(first)) { it.plus(1, unit) }.takeWhile { it < end }.map { start ->
            val list = byStart[start].orEmpty()
            ActivityBar(start, unit, list.sumOf { it.listenedMs }, list.size)
        }.toList()
    }

    /** Primer instante de cada clave (canción o artista) en todo el historial. */
    private fun <K> firstTimes(dated: List<Pair<PlayEvent, LocalDateTime>>, keys: (PlayEvent) -> List<K>): Collection<LocalDateTime> {
        val first = HashMap<K, LocalDateTime>()
        for ((e, at) in dated) for (k in keys(e)) first.merge(k, at) { a, b -> minOf(a, b) }
        return first.values
    }

    /** Si hoy aún no se ha escuchado nada, la racha que llegaba hasta ayer sigue viva. */
    private fun currentStreak(days: Set<LocalDate>, today: LocalDate): Int {
        val last = if (today in days) today else today.minusDays(1)
        return generateSequence(last) { it.minusDays(1) }.takeWhile { it in days }.count()
    }

    private fun longestStreak(days: Set<LocalDate>): Int =
        days.filter { it.minusDays(1) !in days }
            .maxOfOrNull { start -> generateSequence(start) { it.plusDays(1) }.takeWhile { it in days }.count() } ?: 0
}
