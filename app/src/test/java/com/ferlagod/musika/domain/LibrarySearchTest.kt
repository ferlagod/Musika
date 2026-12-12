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

class LibrarySearchExtendedTest {
    private val tracks = listOf(
        com.ferlagod.musika.testutil.testTrack(1, "Highway", path = "Music/Rock clásico/", genre = "Rock"),
        com.ferlagod.musika.testutil.testTrack(2, "Bailando", path = "Music/Latino/", genre = "Pop latino"),
    )
    private val playlists = listOf(
        com.ferlagod.musika.domain.model.Playlist(1, "Rock para conducir", tracks.take(1), 0, 0),
        com.ferlagod.musika.domain.model.Playlist(2, "Fiesta", tracks.drop(1), 0, 0),
    )

    private fun search(q: String) = LibrarySearch.search(
        q, tracks, LibraryGrouping.albums(tracks), LibraryGrouping.artists(tracks),
        playlists = playlists,
        genres = LibraryGrouping.genres(tracks),
        folders = LibraryGrouping.folderTree(tracks) { it },
    )

    @Test
    fun `finds playlists genres and folders`() {
        val r = search("rock")
        assertEquals(listOf("Rock para conducir"), r.playlists.map { it.name })
        assertEquals(listOf("Rock"), r.genres.map { it.name })
        assertEquals(listOf("Rock clásico"), r.folders.map { it.name })
    }

    @Test
    fun `folder search ignores accents and volume roots`() {
        val r = search("clasico")
        assertEquals(listOf("Music/Rock clásico"), r.folders.map { it.path })
        assertTrue(search("external_primary").folders.isEmpty())
    }

    @Test
    fun `results with only a playlist are not empty`() {
        val r = search("fiesta")
        assertTrue(r.tracks.isEmpty())
        assertEquals(false, r.isEmpty)
    }
}
