package com.ferlagod.musika.data.discover

import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.RemoteTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicMatchingTest {

    @Test
    fun `normaliza acentos, signos y versiones`() {
        assertEquals("el ultimo bastion", MusicMatching.normalize("El Último Bastión!"))
        assertEquals("bohemian rhapsody", MusicMatching.baseTitle("Bohemian Rhapsody - Remastered 2011"))
        assertEquals("39", MusicMatching.baseTitle("'39 (2011 Remaster)"))
        assertEquals("tu y yo", MusicMatching.baseTitle("Tú y Yo (feat. Alguien)"))
    }

    @Test
    fun `reconoce canciones que ya estan en la biblioteca`() {
        val index = MusicMatching.LibraryIndex(
            listOf(
                track(1, "Somebody to Love - Remastered 2011", "Queen"),
                track(2, "Barco de Papel", "Zenobia/Ramón Lage"),
            ),
        )
        assertEquals(1L, index.find("Somebody To Love", "Queen"))
        assertEquals(2L, index.find("Barco de papel", "Ramon Lage"))
        assertNull(index.find("Radio Ga Ga", "Queen"))
        assertTrue(index.ownsArtist("ZENOBIA"))
        assertFalse(index.ownsArtist("Mägo de Oz"))
    }

    @Test
    fun `elige la version original frente a directos y covers`() {
        val candidates = listOf(
            remote("Bohemian Rhapsody (Live Aid 1985)", "Queen", 380_000, "a"),
            remote("Bohemian Rhapsody - Piano Cover", "Pianist", 355_000, "b"),
            remote("Bohemian Rhapsody", "Queen", 355_000, "c"),
        )
        val best = MusicMatching.bestSource(candidates, "Bohemian Rhapsody", "Queen", 354_000)
        assertEquals("c", best?.sourceUrl)
    }

    @Test
    fun `descarta resultados que no se parecen`() {
        val candidates = listOf(remote("Otra canción distinta", "Otro artista", 200_000, "x"))
        assertNull(MusicMatching.bestSource(candidates, "Barco de Papel", "Zenobia", 258_000))
    }

    @Test
    fun `combina similares de varias semillas`() {
        val merged = LibraryAnalyzer.mergeSimilar(
            perSeed = listOf(
                com.ferlagod.musika.domain.model.WeightedName("Queen", 1f) to listOf("David Bowie" to 1f, "Zenobia" to 0.9f),
                com.ferlagod.musika.domain.model.WeightedName("Elton John", 0.5f) to listOf("David Bowie" to 0.8f, "Billy Joel" to 1f),
            ),
            isOwned = { it == "Zenobia" },
        )
        assertEquals(listOf("David Bowie", "Billy Joel"), merged.map { it.name })
        assertEquals("Queen", merged.first().seed)
        assertEquals(1f, merged.first().score)
    }

    @Test
    fun `la foto solo se toma de un canal que es el artista`() {
        assertNull(MusicMatching.matchingArtistChannel("Rhapsody", listOf("Rapsody", "Rhapsody of Fire")))
        assertEquals(1, MusicMatching.matchingArtistChannel("Rhapsody", listOf("Rapsody", "Rhapsody")))
        assertEquals(0, MusicMatching.matchingArtistChannel("Saratoga", listOf("SaratogaVEVO")))
        assertEquals(0, MusicMatching.matchingArtistChannel("Fito & Fitipaldis", listOf("Fito y Fitipaldis - Topic")))
        assertEquals(0, MusicMatching.matchingArtistChannel("Barón Rojo", listOf("Baron Rojo")))
        assertNull(MusicMatching.matchingArtistChannel("Queen", listOf("Queen Naija")))
    }

    private fun remote(title: String, artist: String, ms: Long, url: String) =
        RemoteTrack(title = title, artist = artist, durationMs = ms, sourceUrl = url)

    private fun track(id: Long, title: String, artist: String) = LocalTrack(
        id = id, contentUri = "content://media/$id", title = title, artist = artist, album = "A", albumArtist = null,
        albumId = 1, artistId = 1, genre = null, trackNumber = null, discNumber = null, year = null, durationMs = 1,
        sizeBytes = 1, mimeType = "audio/mpeg", displayName = "$title.mp3", relativePath = "Music/", volumeName = "external_primary",
        dateAddedEpochSec = 0, dateModifiedEpochSec = 0,
    )
}
