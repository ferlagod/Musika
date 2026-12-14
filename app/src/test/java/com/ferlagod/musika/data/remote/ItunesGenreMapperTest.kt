package com.ferlagod.musika.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItunesGenreMapperTest {

    @Test
    fun `empareja artista tolerando tildes y mayusculas`() {
        val results = listOf(
            ItunesArtist(artistName = "Lèpoka", primaryGenreName = "Metal"),
        )
        assertEquals("Metal", ItunesGenreMapper.pickGenre("Lepoka", results))
    }

    @Test
    fun `empareja conectores flexibles como ampersand e y`() {
        val results = listOf(
            ItunesArtist(artistName = "Fito & Fitipaldis", primaryGenreName = "Rock"),
        )
        assertEquals("Rock", ItunesGenreMapper.pickGenre("Fito y Fitipaldis", results))
    }

    @Test
    fun `descarta generos genericos como Music o Unknown`() {
        val results = listOf(
            ItunesArtist(artistName = "Dire Straits", primaryGenreName = "Music"),
            ItunesArtist(artistName = "Dire Straits", primaryGenreName = "Rock"),
        )
        assertEquals("Rock", ItunesGenreMapper.pickGenre("Dire Straits", results))
        assertNull(ItunesGenreMapper.cleanGenre("Música"))
        assertNull(ItunesGenreMapper.cleanGenre("Unknown"))
    }

    @Test
    fun `descarta resultados de otro artista`() {
        val results = listOf(
            ItunesArtist(artistName = "Metallica Tribute Band", primaryGenreName = "Metal"),
        )
        assertNull(ItunesGenreMapper.pickGenre("Metallica", results))
    }

    @Test
    fun `convierte canciones de iTunes en propuestas con portada HD 600x600`() {
        val songs = listOf(
            ItunesSong(
                trackId = 42,
                trackName = "El Caldero de los Sueños",
                artistName = "Lèpoka",
                collectionName = "Bibere Vivere",
                releaseDate = "2018-01-27T08:00:00Z",
                trackNumber = 3,
                discNumber = 1,
                discCount = 1,
                primaryGenreName = "Metal",
                trackTimeMillis = 270_000,
                artworkUrl100 = "https://is1-ssl.mzstatic.com/image/thumb/Music/100x100bb.jpg",
            ),
        )
        val list = ItunesSongMapper.suggestions(songs)
        assertEquals(1, list.size)
        val first = list.first()
        assertEquals("Bibere Vivere", first.album)
        assertEquals("2018", first.year)
        assertEquals(3, first.trackNumber)
        assertEquals("Metal", first.genre)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/Music/600x600bb.jpg", first.coverUrl)
        assertTrue(first.hasCoverSource)
    }

    @Test
    fun `encuentra portada de album en iTunes tolerando tildes y remasters`() {
        val songs = listOf(
            ItunesSong(
                trackId = 1,
                trackName = "Song",
                artistName = "Lèpoka",
                collectionName = "Bibere Vivere (Remastered)",
                artworkUrl100 = "https://cdn.example/art/100x100bb.jpg",
            ),
        )
        assertEquals(
            "https://cdn.example/art/600x600bb.jpg",
            ItunesSongMapper.albumCoverUrl("Lepoka", "Bibere Vivere", songs),
        )
        assertNull(ItunesSongMapper.albumCoverUrl("Otro Artista", "Bibere Vivere", songs))
    }
}
