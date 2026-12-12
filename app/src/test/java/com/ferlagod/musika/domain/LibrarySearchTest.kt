package com.ferlagod.musika.domain

import com.ferlagod.musika.data.local.mediastore.LibraryGrouping
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.usecase.LibrarySearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySearchTest {
    private fun track(id: Long, title: String, artist: String = "Artista", album: String = "Disco") = LocalTrack(
        id = id, contentUri = "content://x/$id", title = title, artist = artist, album = album,
        albumArtist = null, albumId = 1, artistId = artist.hashCode().toLong(), genre = null,
        trackNumber = id.toInt(), discNumber = 1, year = null, durationMs = 1000, sizeBytes = 1,
        mimeType = "audio/mpeg", displayName = "$title.mp3", relativePath = "Music/", volumeName = "external_primary",
        dateAddedEpochSec = 0, dateModifiedEpochSec = 0,
    )

    private val tracks = listOf(
        track(1, "Una canción triste"),
        track(2, "Canción de amor"),
        track(3, "Otra", artist = "Canciones Unidas"),
        track(4, "Nada que ver"),
    )

    @Test
    fun `ignores accents and case`() {
        val r = LibrarySearch.search("CANCION", tracks, LibraryGrouping.albums(tracks), LibraryGrouping.artists(tracks))
        assertEquals(listOf(2L, 1L, 3L), r.tracks.map { it.id })
    }

    @Test
    fun `title matches rank before artist matches`() {
        val ranked = LibrarySearch.rankTracks(LibrarySearch.normalize("canci"), tracks)
        assertEquals(3L, ranked.last().id) // solo coincide por artista
    }

    @Test
    fun `blank query returns nothing`() {
        assertTrue(LibrarySearch.search("  ", tracks, emptyList(), emptyList()).isEmpty)
    }

    @Test
    fun `accented titles sort with their letter`() {
        val sorted = LibraryGrouping.byTitle(listOf(track(1, "Zeta"), track(2, "Ámbar"), track(3, "beta")))
        assertEquals(listOf("Ámbar", "beta", "Zeta"), sorted.map { it.title })
    }
}
