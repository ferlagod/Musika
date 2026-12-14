package com.ferlagod.musika.domain

import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.SmartPlaylistKind
import com.ferlagod.musika.domain.model.SmartPlaylists
import org.junit.Assert.assertEquals
import org.junit.Test

class SmartPlaylistsTest {
    private val now = 1_700_000_000L
    private val day = 86_400L

    private fun track(
        id: Long,
        title: String = "Track $id",
        addedSec: Long = now - 60 * day,
        name: String = "song$id.mp3",
        mime: String = "audio/mpeg",
    ) = LocalTrack(
        id = id,
        contentUri = "content://media/$id",
        title = title,
        artist = "Artist",
        album = "Album",
        albumArtist = null,
        albumId = 1L,
        artistId = 1L,
        genre = null,
        trackNumber = null,
        discNumber = null,
        year = null,
        durationMs = 180_000L,
        sizeBytes = 4_000_000L,
        mimeType = mime,
        displayName = name,
        relativePath = "Music/",
        volumeName = "external_primary",
        dateAddedEpochSec = addedSec,
        dateModifiedEpochSec = addedSec,
    )

    @Test
    fun recentlyAddedReturnsLast30DaysNewestFirst() {
        val old = track(1, addedSec = now - 45 * day)
        val recent1 = track(2, addedSec = now - 10 * day)
        val recent2 = track(3, addedSec = now - 2 * day)
        val res = SmartPlaylists.tracksFor(SmartPlaylistKind.RECENTLY_ADDED, listOf(old, recent1, recent2), emptyMap(), now)
        assertEquals(listOf(3L, 2L), res.map { it.id })
    }

    @Test
    fun mostPlayedOrdersByPlayCountDesc() {
        val tracks = listOf(track(1, "B"), track(2, "A"), track(3, "C"))
        val counts = mapOf(1L to 5, 2L to 5, 3L to 12)
        val res = SmartPlaylists.tracksFor(SmartPlaylistKind.MOST_PLAYED, tracks, counts, now)
        assertEquals(listOf(3L, 2L, 1L), res.map { it.id })
    }

    @Test
    fun neverPlayedExcludesPlayedTracks() {
        val tracks = listOf(track(1, addedSec = 200), track(2, addedSec = 100), track(3, addedSec = 300))
        val res = SmartPlaylists.tracksFor(SmartPlaylistKind.NEVER_PLAYED, tracks, mapOf(1L to 2), now)
        assertEquals(listOf(2L, 3L), res.map { it.id })
    }

    @Test
    fun losslessDetectsFlacAndWav() {
        val tracks = listOf(
            track(1, "Mp3", name = "a.mp3", mime = "audio/mpeg"),
            track(2, "Flac", name = "b.flac", mime = "audio/flac"),
            track(3, "Wav", name = "c.wav", mime = "audio/wav"),
        )
        val res = SmartPlaylists.tracksFor(SmartPlaylistKind.LOSSLESS, tracks, emptyMap(), now)
        assertEquals(listOf(2L, 3L), res.map { it.id })
    }
}
