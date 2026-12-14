package com.ferlagod.musika.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
