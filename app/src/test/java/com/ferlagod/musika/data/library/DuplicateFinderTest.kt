package com.ferlagod.musika.data.library

import com.ferlagod.musika.domain.model.LocalTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateFinderTest {
    private fun track(
        id: Long, title: String, artist: String, durationMs: Long,
        sizeBytes: Long = durationMs * 16, mime: String = "audio/mpeg", name: String = "$id.mp3",
    ) = LocalTrack(
        id = id, contentUri = "content://media/$id", title = title, artist = artist, album = "A", albumArtist = null,
        albumId = 1, artistId = 1, genre = null, trackNumber = null, discNumber = null, year = null,
        durationMs = durationMs, sizeBytes = sizeBytes, mimeType = mime, displayName = name,
        relativePath = "Music/", volumeName = "external_primary", dateAddedEpochSec = id, dateModifiedEpochSec = id,
    )

    @Test
    fun groupsSameSongIgnoringVersionTagsAndCase() {
        val groups = DuplicateFinder.find(
            listOf(
                track(1, "Immortalized", "Disturbed", 257_000),
                track(2, "immortalized (Remastered 2020)", "DISTURBED", 258_500),
                track(3, "Other", "Disturbed", 200_000),
            ),
        )
        assertEquals(1, groups.size)
        assertEquals(setOf(1L, 2L), groups[0].tracks.map { it.id }.toSet())
    }

    @Test
    fun differentDurationIsNotADuplicate() {
        val groups = DuplicateFinder.find(
            listOf(track(1, "Song", "Band", 240_000), track(2, "Song (Live)", "Band", 320_000)),
        )
        assertTrue(groups.isEmpty())
    }

    @Test
    fun suggestsHighestQualityCopy() {
        val groups = DuplicateFinder.find(
            listOf(
                track(1, "Song", "Band", 240_000, sizeBytes = 240_000L * 16), // 128 kbps
                track(2, "Song", "Band", 240_000, sizeBytes = 240_000L * 40), // 320 kbps
                track(3, "Song", "Band", 240_500, sizeBytes = 240_000L * 30, mime = "audio/flac", name = "3.flac"),
            ),
        )
        assertEquals(3L, groups.single().bestId)
    }

    @Test
    fun unknownArtistIsIgnored() {
        val groups = DuplicateFinder.find(
            listOf(track(1, "Intro", "<unknown>", 60_000), track(2, "Intro", "<unknown>", 60_500)),
        )
        assertTrue(groups.isEmpty())
    }
}
