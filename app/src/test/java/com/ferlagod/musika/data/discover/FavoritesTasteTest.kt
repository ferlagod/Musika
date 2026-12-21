package com.ferlagod.musika.data.discover

import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.RemoteTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoritesTasteTest {

    private fun local(id: Long, artist: String, title: String) = LocalTrack(
        id = id, contentUri = "", title = title, artist = artist, album = "", albumArtist = null, albumId = 0,
        artistId = 0, genre = null, trackNumber = null, discNumber = null, year = null, durationMs = 1,
        sizeBytes = 1, mimeType = "", displayName = "$title.mp3", relativePath = "Music/", volumeName = "",
        dateAddedEpochSec = 0, dateModifiedEpochSec = 0,
    )

    private val library = listOf(
        local(1, "Saratoga", "Vientos de Guerra"),
        local(2, "Barón Rojo", "Hijos de Caín"),
        local(3, "Led Zeppelin", "Immigrant Song"),
        local(4, "Saratoga", "Si amaneciera"),
        local(5, "Time", "Algo"),   // artista con nombre de palabra corriente
        local(6, "Fito y Fitipaldis", "Soldadito marinero"),
        local(7, "Mägo de Oz", "Fiesta pagana"),
        local(8, "Survivor", "Eye of the Tiger"),
    )
    private val index = MusicMatching.LibraryIndex(library)

    @Test
    fun `new tracks skip owned songs and owned artists`() {
        val radioA = listOf(
            RemoteTrack("Vientos de Guerra", "Saratoga"),          // la semilla, ya la tienes
            RemoteTrack("Otra de Saratoga", "Saratoga"),          // artista que ya tienes
            RemoteTrack("Breaking the Law", "Judas Priest"),
            RemoteTrack("Ace of Spades", "Motörhead"),
            RemoteTrack("SARATOGA \"Alma Perdida\"", "Maldito"),      // vídeo de un canal: el grupo va en el título
            RemoteTrack("Barón Rojo - Concierto 1984", "Fan Channel"),
            RemoteTrack("Reina de la oscuridad-Saratoga", "Otro Canal"),      // grupo al final, guion sin espacios
            RemoteTrack("Por la boca vive el pez", "Fito & Fitipaldis"),      // «&» frente a «y»
            RemoteTrack("Mägo de oz LETRA", "Canal de letras"),                // título sin separador
            RemoteTrack("Burning Heart", "Survivor Band"),                      // coletilla de canal
            RemoteTrack("Under Pressure", "Led Zeppelin and David Bowie"),  // colaboración con un artista tuyo
        )
        val radioB = listOf(
            RemoteTrack("Ace of Spades", "Motörhead"),
            RemoteTrack("Time After Time", "Cyndi Lauper"),  // contiene «Time», pero no es un vídeo de canal
            RemoteTrack("Immigrant Song", "Led Zeppelin"),
            RemoteTrack("Paranoid", "Black Sabbath feat. Saratoga"),  // colaboración con un artista tuyo
        )
        val result = FavoritesTaste.newTracks(listOf("Vientos de Guerra" to radioA, "Hijos de Caín" to radioB), index)
        assertEquals(setOf("Ace of Spades", "Time After Time", "Breaking the Law"), result.map { it.track.title }.toSet())
        assertEquals("Ace of Spades", result[0].track.title)  // sale en las dos radios
        assertEquals("Hijos de Caín", result[0].seed)
        assertTrue(result[0].score >= result[1].score)
        assertEquals(listOf("Judas Priest", "Motörhead"), FavoritesTaste.newArtists(radioA, index))
        assertEquals(true, index.ownsArtist("Fito & Fitipaldis"))
        assertEquals(false, index.ownsArtist("Fitipaldis Tribute"))
    }

    @Test
    fun `reconoce a un artista tuyo tras el guion aunque lleve coletilla`() {
        val lib = MusicMatching.LibraryIndex(listOf(local(20, "Extremoduro", "So payaso")))
        assertTrue(!FavoritesTaste.isNew(RemoteTrack("Locura Transitoria-Extremoduro con letra", "Ana SR"), lib))
        assertTrue(!FavoritesTaste.isNew(RemoteTrack("Salir - Extremoduro (Lyrics) HD", "Canal"), lib))
        assertTrue(FavoritesTaste.isNew(RemoteTrack("Locura Transitoria - Otro Grupo con letra", "Ana SR"), lib))
    }
}

class CreditsTest {
    @Test
    fun `splits shared credits but keeps the whole name`() {
        assertEquals(listOf("Queen and David Bowie", "Queen", "David Bowie"), FavoritesTaste.credits("Queen and David Bowie"))
        assertEquals(listOf("Simon & Garfunkel", "Simon", "Garfunkel"), FavoritesTaste.credits("Simon & Garfunkel"))
        assertEquals(listOf("AC/DC"), FavoritesTaste.credits("AC/DC"))
        assertEquals("Extremoduro", FavoritesTaste.credits("Extremoduro (Oficial)")[1])
        assertEquals("Saratoga", FavoritesTaste.credits("SaratogaVEVO")[1])
        assertEquals("Barón Rojo", FavoritesTaste.credits("Barón Rojo Official")[1])
    }
}
