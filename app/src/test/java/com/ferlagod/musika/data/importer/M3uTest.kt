package com.ferlagod.musika.data.importer

import com.ferlagod.musika.domain.model.LocalTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uTest {

    private fun track(id: Long, path: String, name: String, title: String = name.substringBeforeLast('.'), artist: String = "Artista", durationMs: Long = 200_000) =
        LocalTrack(
            id = id, contentUri = "content://media/$id", title = title, artist = artist, album = "Álbum",
            albumArtist = null, albumId = 1, artistId = 1, genre = null, trackNumber = null, discNumber = null,
            year = null, durationMs = durationMs, sizeBytes = 1, mimeType = "audio/mpeg", displayName = name,
            relativePath = path, volumeName = "external_primary", dateAddedEpochSec = 0, dateModifiedEpochSec = 0,
        )

    private val library = listOf(
        track(1, "Music/Saratoga/", "Vientos de Guerra.mp3", artist = "Saratoga"),
        track(2, "Music/Otros/", "Intro.mp3", durationMs = 60_000),
        track(3, "Download/", "Intro.mp3", durationMs = 180_000),
        track(4, "Music/Barón Rojo/", "03 - Los rockeros van al infierno.flac", title = "Los rockeros van al infierno", artist = "Barón Rojo"),
    )
    private val matcher = M3uMatcher(library)

    @Test
    fun `parses extinf and paths`() {
        val text = "\uFEFF#EXTM3U\n#EXTINF:227,Saratoga - Vientos de Guerra\n/storage/emulated/0/Music/Saratoga/Vientos de Guerra.mp3\n\nC:\\Music\\a.mp3\n"
        val entries = M3uParser.parse(M3uParser.decode(text.toByteArray()))
        assertEquals(2, entries.size)
        assertEquals(M3uEntry("/storage/emulated/0/Music/Saratoga/Vientos de Guerra.mp3", "Saratoga", "Vientos de Guerra", 227), entries[0])
        assertEquals("C:/Music/a.mp3", entries[1].path)
        assertNull(entries[1].title)
    }

    @Test
    fun `falls back to windows-1252`() {
        val bytes = "/sdcard/Music/Barón.mp3".toByteArray(charset("windows-1252"))
        assertEquals("/sdcard/Music/Barón.mp3", M3uParser.decode(bytes))
    }

    @Test
    fun `decodes file urls`() {
        val e = M3uParser.parse("file:///storage/emulated/0/Music/Bar%C3%B3n%20Rojo/x.mp3").single()
        assertEquals("/storage/emulated/0/Music/Barón Rojo/x.mp3", e.path)
    }

    @Test
    fun `matches absolute, sd card and relative paths`() {
        assertEquals(1L, matcher.match(M3uEntry("/storage/emulated/0/Music/Saratoga/Vientos de Guerra.mp3"))?.id)
        assertEquals(1L, matcher.match(M3uEntry("/storage/1234-ABCD/Music/Saratoga/vientos de guerra.MP3"))?.id)
        assertEquals(1L, matcher.match(M3uEntry("../Music/Saratoga/Vientos de Guerra.mp3"))?.id)
    }

    @Test
    fun `same file name picks closest duration`() {
        assertEquals(3L, matcher.match(M3uEntry("/elsewhere/Intro.mp3", durationSec = 179))?.id)
        assertEquals(2L, matcher.match(M3uEntry("/elsewhere/Intro.mp3", durationSec = 61))?.id)
    }

    @Test
    fun `falls back to artist and title`() {
        assertEquals(4L, matcher.match(M3uEntry("/gone/file.mp3", "Baron Rojo", "Los Rockeros Van Al Infierno"))?.id)
        assertNull(matcher.match(M3uEntry("/gone/file.mp3", "Nadie", "Nada")))
    }
}

class ImportTargetTest {
    @Test
    fun `guesses target from file name`() {
        assertEquals(ImportTarget.LIKES, M3uImporter.guessTarget("Favoritos"))
        assertEquals(ImportTarget.LIKES, M3uImporter.guessTarget("Favourites"))
        assertEquals(ImportTarget.QUEUE, M3uImporter.guessTarget("Cola 2"))
        assertEquals(ImportTarget.PLAYLIST, M3uImporter.guessTarget("Rock español"))
    }
}
