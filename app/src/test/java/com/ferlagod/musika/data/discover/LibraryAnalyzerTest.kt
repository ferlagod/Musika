package com.ferlagod.musika.data.discover

import com.ferlagod.musika.domain.model.LocalTrack
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryAnalyzerTest {

    private fun track(id: Long, artist: String, genre: String?) = LocalTrack(
        id = id, contentUri = "content://t/$id", title = "Song $id", artist = artist, album = "Album",
        albumArtist = null, albumId = 1, artistId = 1, genre = genre, trackNumber = 1, discNumber = null,
        year = 2020, durationMs = 200_000, sizeBytes = 1000, mimeType = "audio/mpeg",
        displayName = "s$id.mp3", relativePath = "Music/", volumeName = "external_primary",
        dateAddedEpochSec = 0, dateModifiedEpochSec = 0,
    )

    @Test
    fun `prioriza generos mas escuchados y descarta marcadores basura`() {
        val tracks = listOf(
            track(1, "Iron Maiden", "Heavy Metal"),
            track(2, "Lepoka", "Folk Metal"),
            track(3, "Queen", "Rock"),
            track(4, "Queen", "Rock"),
            track(5, "Old Rip", "(17)"),
            track(6, "Misc Band", "Other"),
            track(7, "Unknown Band", "<unknown>"),
        )
        // Aunque Rock tiene 2 pistas y Folk Metal solo 1, Folk Metal tiene 3 escuchas (1 + 3*3 = 10 vs 2)
        val profile = LibraryAnalyzer.profile(tracks, playCounts = mapOf(2L to 3), now = 1_000L)
        assertEquals(listOf("Folk Metal", "Rock", "Heavy Metal"), profile.topGenres.map { it.name })
    }
}
