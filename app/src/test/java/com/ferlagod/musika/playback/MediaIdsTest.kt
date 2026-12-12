package com.ferlagod.musika.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaIdsTest {
    @Test
    fun `track ids parse with and without context`() {
        assertEquals(42L, MediaIds.trackIdOf(MediaIds.track(42)))
        val inAlbum = MediaIds.trackInContext(MediaIds.album(7), 42)
        assertEquals(42L, MediaIds.trackIdOf(inAlbum))
        assertEquals("album:7", MediaIds.contextOf(inAlbum))
        assertEquals(7L, MediaIds.albumIdOf(MediaIds.contextOf(inAlbum)!!))
        assertNull(MediaIds.contextOf(MediaIds.track(42)))
    }

    @Test
    fun `non track ids are not tracks`() {
        assertNull(MediaIds.trackIdOf(MediaIds.queue(3)))
        assertNull(MediaIds.trackIdOf(MediaIds.ALBUMS))
        assertEquals(3L, MediaIds.queueIdOf(MediaIds.queue(3)))
        assertNull(MediaIds.queueIdOf(MediaIds.track(3)))
    }

    @Test
    fun `folder ids survive separators and accents in the path`() {
        val id = MediaIds.folder("external_primary", "Music/AC|DC: Live/Canción ñ")
        assertEquals("external_primary" to "Music/AC|DC: Live/Canción ñ", MediaIds.folderOf(id))
        // Una pista dentro de esa carpeta conserva su contexto y su id
        val inFolder = MediaIds.trackInContext(id, 9)
        assertEquals(id, MediaIds.contextOf(inFolder))
        assertEquals(9L, MediaIds.trackIdOf(inFolder))
    }

    @Test
    fun `volume root folder has empty path`() {
        assertEquals("1234-ABCD" to "", MediaIds.folderOf(MediaIds.folder("1234-ABCD", "")))
        assertNull(MediaIds.folderOf(MediaIds.album(1)))
    }

    @Test
    fun `playlist and search ids round trip`() {
        assertEquals(5L, MediaIds.playlistIdOf(MediaIds.playlist(5)))
        assertEquals("korn | word up", MediaIds.searchQueryOf(MediaIds.search("korn | word up")))
        val inSearch = MediaIds.trackInContext(MediaIds.search("a|b"), 3)
        assertEquals(3L, MediaIds.trackIdOf(inSearch))
        assertEquals("a|b", MediaIds.searchQueryOf(MediaIds.contextOf(inSearch)!!))
    }
}
