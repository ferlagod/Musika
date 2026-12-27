package com.ferlagod.musika.domain

import com.ferlagod.musika.domain.stats.ListeningStats
import com.ferlagod.musika.domain.stats.PlayEvent
import com.ferlagod.musika.domain.stats.StatsPeriod
import com.ferlagod.musika.testutil.testTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ListeningStatsTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private fun epoch(y: Int, mo: Int, d: Int, h: Int = 12) = LocalDateTime.of(y, mo, d, h, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `inicio de cada periodo en la zona local con semanas en lunes`() {
        val now = epoch(2026, 12, 10, 18) // jueves
        assertEquals(epoch(2026, 12, 7, 0), StatsPeriod.WEEK.startEpochMs(now, zone))
        assertEquals(epoch(2026, 12, 1, 0), StatsPeriod.MONTH.startEpochMs(now, zone))
        assertEquals(epoch(2026, 1, 1, 0), StatsPeriod.YEAR.startEpochMs(now, zone))
        assertEquals(0L, StatsPeriod.ALL.startEpochMs(now, zone))
        // Un lunes, la semana empieza ese mismo día
        assertEquals(epoch(2026, 12, 7, 0), StatsPeriod.WEEK.startEpochMs(epoch(2026, 12, 7, 9), zone))
    }

    private val a = testTrack(1, title = "Uno", artist = "Rosalía", album = "Motomami", genre = "Pop")
    private val b = testTrack(2, title = "Dos", artist = "Rosalía; Bad Bunny", album = "Motomami", genre = "Pop")
    private val c = testTrack(3, title = "Tres", artist = "Extremoduro", album = "Agila", genre = "Rock")
    private val d = testTrack(4, title = "Cuatro", artist = "Extremoduro", album = "Agila", genre = null)
    private val byId = listOf(a, b, c, d).associateBy { it.id }

    private fun ev(id: Long, ms: Long = 180_000) = PlayEvent(id, 0, ms)

    @Test
    fun `totales, rankings y generos`() {
        val events = listOf(ev(1), ev(1), ev(1), ev(2), ev(3), ev(3), ev(4), ev(99, 60_000))
        val s = ListeningStats.compute(events, byId)
        assertEquals(8, s.plays)
        assertEquals(7 * 180_000L + 60_000, s.totalListenedMs) // la pista borrada cuenta en el total
        assertEquals(5, s.distinctTracks)
        // Empate entre 2 y 4 (una escucha, mismo tiempo): por título, «Cuatro» antes que «Dos»
        assertEquals(listOf(1L, 3L, 4L, 2L), s.topTracks.map { it.track.id })
        assertEquals(3, s.topTracks.first().plays)
        // La colaboración suma para Rosalía y para Bad Bunny
        assertEquals(listOf("Rosalía" to 4, "Extremoduro" to 3, "Bad Bunny" to 1), s.topArtists.map { it.name to it.plays })
        assertEquals(listOf("Motomami", "Agila"), s.topAlbums.map { it.album })
        assertEquals(listOf("Pop", "Rock", null), s.genres.map { it.name })
        assertEquals(4f / 7f, s.genres.first().share, 0.0001f)
    }

    @Test
    fun `el top se limita y los empates se resuelven por tiempo escuchado`() {
        val events = listOf(ev(3, 100_000), ev(4, 200_000))
        val s = ListeningStats.compute(events, byId, topCount = 1)
        assertEquals(1, s.topTracks.size)
        assertEquals(4L, s.topTracks.single().track.id)
    }

    @Test
    fun `artistas con mas favoritas`() {
        val e = testTrack(5, title = "Cinco", artist = "ROSALÍA")
        val top = ListeningStats.topLikedArtists(listOf(a, b, c, e))
        // Sin distinguir mayúsculas; la colaboración suma para ambos y los empates van por nombre
        assertEquals(listOf("Rosalía" to 3, "Bad Bunny" to 1, "Extremoduro" to 1), top.map { it.name to it.likedTracks })
        assertEquals(1, ListeningStats.topLikedArtists(listOf(a, c), topCount = 1).size)
        assertTrue(ListeningStats.topLikedArtists(emptyList()).isEmpty())
    }

    @Test
    fun `sin escuchas el resumen esta vacio`() {
        val s = ListeningStats.compute(emptyList(), byId)
        assertTrue(s.isEmpty)
        assertNull(s.topTracks.firstOrNull())
    }
}
