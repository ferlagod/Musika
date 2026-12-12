package com.ferlagod.musika.domain

import com.ferlagod.musika.data.local.mediastore.LibraryGrouping
import com.ferlagod.musika.domain.model.AlbumSort
import com.ferlagod.musika.domain.model.ArtistSort
import com.ferlagod.musika.domain.model.FolderSort
import com.ferlagod.musika.domain.model.TrackSort
import com.ferlagod.musika.domain.usecase.LibrarySorting
import com.ferlagod.musika.testutil.testTrack
import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySortingTest {
    private val tracks = listOf(
        testTrack(1, "Bravo", artist = "Zeta", album = "Uno", year = 1999, durationMs = 200_000, added = 30),
        testTrack(2, "Álamo", artist = "Alfa", album = "Tres", year = null, durationMs = 300_000, added = 10),
        testTrack(3, "charlie", artist = "Beta", album = "Dos", year = 2020, durationMs = 100_000, added = 20),
    )

    private fun ids(sort: TrackSort) = LibrarySorting.tracks(tracks, sort).map { it.id }

    @Test
    fun `tracks by title both ways, accents with their letter`() {
        assertEquals(listOf(2L, 1L, 3L), ids(TrackSort.TITLE_ASC))
        assertEquals(listOf(3L, 1L, 2L), ids(TrackSort.TITLE_DESC))
    }

    @Test
    fun `tracks by artist and album`() {
        assertEquals(listOf(2L, 3L, 1L), ids(TrackSort.ARTIST))
        assertEquals(listOf(3L, 2L, 1L), ids(TrackSort.ALBUM))
    }

    @Test
    fun `numeric sorts go from biggest and newest`() {
        assertEquals(listOf(1L, 3L, 2L), ids(TrackSort.DATE_ADDED))
        assertEquals(listOf(2L, 1L, 3L), ids(TrackSort.DURATION))
        // Sin año, al final
        assertEquals(listOf(3L, 1L, 2L), ids(TrackSort.YEAR))
    }

    @Test
    fun `album sorts`() {
        val more = tracks + testTrack(4, "Delta", artist = "Zeta", album = "Uno", year = 1999)
        val albums = LibraryGrouping.albums(more)
        assertEquals(listOf("Dos", "Tres", "Uno"), LibrarySorting.albums(albums, AlbumSort.TITLE).map { it.title })
        assertEquals(listOf("Tres", "Dos", "Uno"), LibrarySorting.albums(albums, AlbumSort.ARTIST).map { it.title })
        assertEquals(listOf("Dos", "Uno", "Tres"), LibrarySorting.albums(albums, AlbumSort.YEAR).map { it.title })
        assertEquals("Uno", LibrarySorting.albums(albums, AlbumSort.TRACK_COUNT).first().title)
    }

    @Test
    fun `artist sorts with ties by name`() {
        val more = tracks + testTrack(4, "X", artist = "Beta", album = "Otro") + testTrack(5, "Y", artist = "Beta", album = "Dos")
        val artists = LibraryGrouping.artists(more)
        assertEquals(listOf("Alfa", "Beta", "Zeta"), LibrarySorting.artists(artists, ArtistSort.NAME).map { it.name })
        assertEquals("Beta", LibrarySorting.artists(artists, ArtistSort.TRACK_COUNT).first().name)
        val byAlbums = LibrarySorting.artists(artists, ArtistSort.ALBUM_COUNT).map { it.name }
        assertEquals(listOf("Beta", "Alfa", "Zeta"), byAlbums)
    }

    @Test
    fun `folder sorts by name naturally, date and size`() {
        val folderTracks = listOf(
            testTrack(1, path = "Music/Disco 10/", modified = 100),
            testTrack(2, path = "Music/Disco 2/", modified = 300),
            testTrack(3, path = "Music/Disco 2/", modified = 50),
            testTrack(4, path = "Music/Disco 2/Bonus/", modified = 10),
            testTrack(5, path = "Music/Antiguo/", modified = 500),
        )
        val music = LibraryGrouping.folderTree(folderTracks) { it }.single().subfolders.single()
        assertEquals(listOf("Antiguo", "Disco 2", "Disco 10"), LibrarySorting.folders(music.subfolders, FolderSort.NAME).map { it.name })
        assertEquals(listOf("Antiguo", "Disco 2", "Disco 10"), LibrarySorting.folders(music.subfolders, FolderSort.DATE_MODIFIED).map { it.name })
        assertEquals("Disco 2", LibrarySorting.folders(music.subfolders, FolderSort.TRACK_COUNT).first().name)
        assertEquals(300L, music.subfolders.first { it.name == "Disco 2" }.lastModifiedEpochSec)
    }
}
