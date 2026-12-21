package com.ferlagod.musika.data.discover

import com.ferlagod.musika.domain.model.DiscoveredItem
import com.ferlagod.musika.domain.model.DiscoverySource
import com.ferlagod.musika.domain.model.RecommendationReason
import org.junit.Assert.assertEquals
import org.junit.Test

class HiddenFilterTest {
    private fun artist(name: String) = DiscoveredItem.Artist("a:$name", DiscoverySource.LASTFM, RecommendationReason.SimilarToArtist("x"), null, 1f, name, null, emptyList())
    private fun track(title: String, artist: String) = DiscoveredItem.Track("t:$title", DiscoverySource.YOUTUBE_MUSIC, RecommendationReason.SimilarToArtist("x"), null, 1f, title, artist, null, null, null, null)
    private fun mix(seed: String, genre: Boolean = false) = DiscoveredItem.Playlist(
        "m:$seed", DiscoverySource.YOUTUBE_MUSIC,
        if (genre) RecommendationReason.PopularInGenre(seed) else RecommendationReason.SimilarToLiked(seed), null, 1f, seed, null, "u", null,
    )

    @Test
    fun `ocultar un artista quita sus canciones aunque sean colaboraciones y sus mixes`() {
        val filter = HiddenFilter(listOf("Bad Bunny"), emptySet())
        val items = listOf(
            artist("Bad Bunny"), artist("Rosalía"),
            track("Uno", "Bad Bunny feat. Rosalía"), track("Dos", "Rosalía"),
            mix("Bad Bunny"), mix("Bad Bunny", genre = true),
        )
        assertEquals(listOf("a:Rosalía", "t:Dos", "m:Bad Bunny"), items.filter(filter::keep).map { it.key })
    }

    @Test
    fun `ocultar un elemento solo quita ese`() {
        val filter = HiddenFilter(emptySet(), setOf("t:Uno"))
        assertEquals(listOf("t:Dos"), listOf(track("Uno", "A"), track("Dos", "A")).filter(filter::keep).map { it.key })
    }
}
