package com.ferlagod.musika.domain

import com.ferlagod.musika.domain.stats.PlayEvent
import com.ferlagod.musika.domain.stats.StatsPeriod
import com.ferlagod.musika.domain.stats.StatsReports
import com.ferlagod.musika.testutil.testTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

class StatsReportTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private fun at(y: Int, mo: Int, d: Int, h: Int = 12) = LocalDateTime.of(y, mo, d, h, 0).atZone(zone).toInstant().toEpochMilli()
    private val tracks = listOf(
        testTrack(1, title = "Uno", artist = "A"), testTrack(2, title = "Dos", artist = "A; B"), testTrack(3, title = "Tres", artist = "C"),
    ).associateBy { it.id }
    private fun ev(id: Long, time: Long, min: Int = 3) = PlayEvent(id, time, min * 60_000L)
    private fun build(events: List<PlayEvent>, period: StatsPeriod, offset: Int = 0, now: Long = at(2026, 12, 10, 18), byTime: Boolean = false) =
        StatsReports.build(events, tracks, period, offset, now, zone, byTime)

    @Test
    fun `periodos anteriores`() {
        val today = LocalDate.of(2026, 3, 31)
        assertEquals(LocalDate.of(2026, 2, 1), StatsReports.rangeOf(StatsPeriod.MONTH, today, -1)!!.start)
        assertEquals(LocalDate.of(2026, 3, 1), StatsReports.rangeOf(StatsPeriod.MONTH, today, -1)!!.end)
        assertEquals(LocalDate.of(2026, 3, 23), StatsReports.rangeOf(StatsPeriod.WEEK, today, -1)!!.start)
        assertNull(StatsReports.rangeOf(StatsPeriod.ALL, today, 0))
    }

    @Test
    fun `el mes en curso se compara con el anterior a la misma altura`() {
        val events = listOf(ev(1, at(2026, 12, 2), 10), ev(1, at(2026, 11, 5), 4), ev(1, at(2026, 11, 20), 100))
        // El historial empieza con noviembre a medias: no se compara
        assertNull(build(events, StatsPeriod.MONTH).previousListenedMs)
        val r = build(events + ev(1, at(2026, 10, 30)), StatsPeriod.MONTH)
        assertEquals(10 * 60_000L, r.summary.totalListenedMs)
        assertEquals(4 * 60_000L, r.previousListenedMs)
        // Visto entero, noviembre se compara con octubre, que no tiene nada
        val nov = build(listOf(ev(1, at(2026, 11, 5), 4), ev(1, at(2026, 11, 20), 100)), StatsPeriod.MONTH, offset = -1)
        assertEquals(104 * 60_000L, nov.summary.totalListenedMs)
        assertNull(nov.previousListenedMs)
        assertFalse(nov.hasOlder)
    }

    @Test
    fun `actividad por dias, meses y anos, tambien los vacios`() {
        val events = listOf(ev(1, at(2026, 12, 1), 5), ev(2, at(2026, 12, 1), 5), ev(1, at(2026, 2, 3), 7))
        val month = build(events, StatsPeriod.MONTH).activity
        assertEquals(31, month.size)
        assertEquals(10 * 60_000L, month[0].listenedMs)
        assertEquals(2, month[0].plays)
        assertEquals(0L, month[1].listenedMs)
        val year = build(events, StatsPeriod.YEAR).activity
        assertEquals(12, year.size)
        assertEquals(7 * 60_000L, year[1].listenedMs)
        assertEquals(11, build(events, StatsPeriod.ALL).activity.size) // febrero a diciembre
        val old = build(events + ev(1, at(2020, 5, 5)), StatsPeriod.ALL).activity
        assertEquals(7, old.size)
        assertEquals(ChronoUnit.YEARS, old[0].unit)
        assertTrue(build(emptyList(), StatsPeriod.ALL).activity.isEmpty())
    }

    @Test
    fun `horas en la zona local`() {
        val r = build(listOf(ev(1, at(2026, 12, 1, 23), 5), ev(1, at(2026, 12, 2, 23), 5)), StatsPeriod.MONTH)
        assertEquals(10 * 60_000L, r.hours[23])
        assertEquals(2, r.activeDays)
        assertEquals(5 * 60_000L, r.averagePerActiveDayMs)
    }

    @Test
    fun `rachas`() {
        fun day(d: Int) = ev(1, at(2026, 12, d))
        // Hoy (10) aún nada: la racha 8-9 sigue viva; la mejor es 1-4
        val r = build(listOf(1, 2, 3, 4, 8, 9).map(::day), StatsPeriod.WEEK)
        assertEquals(2, r.currentStreak)
        assertEquals(4, r.longestStreak)
        assertEquals(0, build(listOf(day(7)), StatsPeriod.WEEK).currentStreak)
    }

    @Test
    fun `canciones y artistas nuevos del periodo`() {
        val r = build(listOf(ev(1, at(2026, 11, 1)), ev(1, at(2026, 12, 1)), ev(2, at(2026, 12, 2)), ev(3, at(2026, 12, 3))), StatsPeriod.MONTH)
        assertEquals(2, r.newTracks)
        assertEquals(2, r.newArtists) // B y C; A ya sonó en noviembre
        assertTrue(r.hasOlder)
    }

    @Test
    fun `por tiempo gana la mas larga aunque suene menos`() {
        val events = listOf(ev(1, at(2026, 12, 1), 3), ev(1, at(2026, 12, 2), 3), ev(3, at(2026, 12, 3), 60))
        assertEquals(1L, build(events, StatsPeriod.MONTH).summary.topTracks.first().track.id)
        val byTime = build(events, StatsPeriod.MONTH, byTime = true).summary
        assertEquals(3L, byTime.topTracks.first().track.id)
        assertEquals("C", byTime.topArtists.first().name)
    }
}
