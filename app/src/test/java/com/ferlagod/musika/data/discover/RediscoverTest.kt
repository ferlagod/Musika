package com.ferlagod.musika.data.discover

import com.ferlagod.musika.domain.stats.TrackPlayStats
import com.ferlagod.musika.testutil.testTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RediscoverTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day

    @Test
    fun `prioriza lo que escuchabas mucho y lleva meses sin sonar`() {
        val tracks = (1L..40L).map { testTrack(it) }
        val stats = mapOf(
            1L to TrackPlayStats(10, now - 90 * day),  // olvidada
            2L to TrackPlayStats(8, now - 120 * day),  // olvidada
            3L to TrackPlayStats(10, now - 5 * day),   // suena aún: no es olvidada
            4L to TrackPlayStats(1, now - 300 * day),  // apenas escuchada: puede salir como sorpresa
        )
        repeat(10) { seed ->
            val picked = Rediscover.pick(tracks, stats, likedIds = setOf(5L), recentIds = setOf(6L), now = now, random = Random(seed), n = 8)
            val ids = picked.map { it.id }.toSet()
            assertEquals(8, picked.size)
            assertTrue(ids.containsAll(listOf(1L, 2L, 5L)))
            assertTrue(3L !in ids && 6L !in ids)
        }
    }

    @Test
    fun `sin historial sigue mostrando canciones`() {
        val tracks = (1L..5L).map { testTrack(it) }
        assertEquals(3, Rediscover.pick(tracks, emptyMap(), emptySet(), emptySet(), now, Random(1), 3).size)
    }
}
