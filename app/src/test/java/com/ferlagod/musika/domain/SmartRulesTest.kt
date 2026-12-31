package com.ferlagod.musika.domain

import com.ferlagod.musika.domain.model.SmartRules
import com.ferlagod.musika.domain.model.SmartSort
import com.ferlagod.musika.domain.stats.TrackPlayStats
import com.ferlagod.musika.testutil.testTrack
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class SmartRulesTest {
    private val day = 24L * 60 * 60
    private val now = 1_000 * day * 1000
    private val tracks = listOf(
        testTrack(1, title = "Uno", artist = "Rosalía", genre = "Pop", year = 2022, added = 999 * day),
        testTrack(2, title = "Dos", artist = "Extremoduro", genre = "Rock", year = 1996, added = 500 * day, displayName = "Dos.flac"),
        testTrack(3, title = "Tres", artist = "Marea", genre = "rock ", year = null, added = 990 * day),
    )
    private val stats = mapOf(1L to TrackPlayStats(10, now - day * 1000), 2L to TrackPlayStats(2, now - 100 * day * 1000))

    private fun ids(rules: SmartRules) = rules.apply(tracks, stats, setOf(2L), now).map { it.id }

    @Test
    fun `sin reglas salen todas por titulo`() = assertEquals(listOf(2L, 3L, 1L), ids(SmartRules()))

    @Test
    fun `cada regla filtra`() {
        assertEquals(listOf(2L, 3L), ids(SmartRules(genres = listOf("Rock"))))
        assertEquals(listOf(1L), ids(SmartRules(artist = "rosalia")))
        assertEquals(listOf(2L), ids(SmartRules(yearFrom = 1990, yearTo = 1999)))
        assertEquals(listOf(3L, 1L), ids(SmartRules(addedWithinDays = 30)))
        assertEquals(listOf(1L), ids(SmartRules(minPlays = 5)))
        assertEquals(listOf(3L), ids(SmartRules(maxPlays = 0)))
        assertEquals(listOf(2L, 3L), ids(SmartRules(notPlayedForDays = 90)))
        assertEquals(listOf(2L), ids(SmartRules(onlyFavorites = true)))
        assertEquals(listOf(2L), ids(SmartRules(onlyLossless = true)))
    }

    @Test
    fun `se cumplen todas a la vez, con orden y limite`() {
        assertEquals(listOf(3L), ids(SmartRules(genres = listOf("Rock", "Pop"), maxPlays = 0)))
        assertEquals(listOf(1L, 2L), ids(SmartRules(sort = SmartSort.MOST_PLAYED, limit = 2)))
        assertEquals(listOf(3L, 2L, 1L), ids(SmartRules(sort = SmartSort.LEAST_RECENT)))
    }

    @Test
    fun `reglas de una version anterior se leen con los campos nuevos por defecto`() {
        assertEquals(SmartRules(genres = listOf("Rock")), Json.decodeFromString(SmartRules.serializer(), """{"genres":["Rock"]}"""))
    }
}
