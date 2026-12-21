package com.ferlagod.musika.data.discover

import com.ferlagod.musika.data.local.db.entity.DiscoverImpressionEntity
import com.ferlagod.musika.data.local.db.entity.DiscoveredItemEntity
import com.ferlagod.musika.data.local.db.entity.DiscoveredItemType
import com.ferlagod.musika.data.local.db.entity.ReasonType
import com.ferlagod.musika.domain.model.DiscoverySource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreshnessTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 100 * day

    private fun row(key: String, type: DiscoveredItemType = DiscoveredItemType.ARTIST, score: Float = 1f) = DiscoveredItemEntity(
        key = key, type = type, source = DiscoverySource.LASTFM, reasonType = ReasonType.SIMILAR_TO_ARTIST, reasonSeed = "x",
        title = key, subtitle = null, album = null, year = null, trackCount = null, durationMs = null, artworkUrl = null,
        externalId = null, isrc = null, url = null, tags = null, localTrackId = null, score = score, fetchedAtEpochMs = now,
    )

    private fun seen(key: String, times: Int, last: Long = now - 2 * day, engaged: Boolean = false) =
        DiscoverImpressionEntity(key, times, 0, last, engaged)

    @Test
    fun `lo nuevo entra con una aparicion y su puntuacion intacta`() {
        val r = Freshness.apply(listOf(row("a")), emptyMap(), now)
        assertEquals(1f, r.rows.single().score)
        assertEquals(1, r.impressions.single().timesShown)
    }

    @Test
    fun `lo repetido sin interes baja y acaba retirandose`() {
        val r = Freshness.apply(
            listOf(row("a"), row("b"), row("c")),
            mapOf("b" to seen("b", 2), "c" to seen("c", Freshness.MAX_SHOWN)),
            now,
        )
        assertEquals(listOf("a", "b"), r.rows.map { it.key })
        assertEquals(Freshness.DECAY * Freshness.DECAY, r.rows[1].score, 1e-4f)
        assertEquals(3, r.impressions.single { it.key == "b" }.timesShown)
    }

    @Test
    fun `lo que te intereso no se penaliza ni se retira`() {
        val r = Freshness.apply(listOf(row("a")), mapOf("a" to seen("a", 9, engaged = true)), now)
        assertEquals(1f, r.rows.single().score)
    }

    @Test
    fun `las listas de genero se reordenan pero no desaparecen`() {
        val r = Freshness.apply(listOf(row("p", DiscoveredItemType.PLAYLIST)), mapOf("p" to seen("p", 20)), now)
        assertTrue(r.rows.single().score < 0.1f)
    }

    @Test
    fun `varias recargas el mismo dia cuentan como una aparicion`() {
        val r = Freshness.apply(listOf(row("a")), mapOf("a" to seen("a", 2, last = now - 60_000)), now)
        assertEquals(2, r.impressions.single().timesShown)
    }
}
