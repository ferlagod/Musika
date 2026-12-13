package com.ferlagod.musika.data

import com.ferlagod.musika.data.download.ArtistFolders
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistFoldersTest {

    @Test
    fun `quita tildes y dieresis del nombre de la carpeta`() {
        assertEquals("Maneskin", ArtistFolders.folderName("Måneskin"))
        assertEquals("Maneskin", ArtistFolders.folderName("Máneskin"))
        assertEquals("Maneskin", ArtistFolders.folderName("Mäneskin"))
        assertEquals("Motorhead", ArtistFolders.folderName("Motörhead"))
        assertEquals("Sigur Ros", ArtistFolders.folderName("Sigur Rós"))
        assertEquals("Mo", ArtistFolders.folderName("Mø"))
        assertEquals("Beyonce", ArtistFolders.folderName("Beyoncé"))
    }

    @Test
    fun `quita caracteres prohibidos y usa un nombre por defecto si queda vacio`() {
        assertEquals("AC DC", ArtistFolders.folderName("AC/DC"))
        assertEquals(ArtistFolders.UNKNOWN, ArtistFolders.folderName("  "))
        assertEquals(ArtistFolders.UNKNOWN, ArtistFolders.folderName("..."))
    }

    @Test
    fun `reutiliza la carpeta existente equivalente sin importar tildes ni mayusculas`() {
        val existing = listOf("Queen", "maneskin", "Rosalía")
        assertEquals("maneskin", ArtistFolders.resolve("Måneskin", existing))
        assertEquals("Rosalía", ArtistFolders.resolve("Rosalia", existing))
        assertEquals("Queen", ArtistFolders.resolve("QUEEN", existing))
    }

    @Test
    fun `ignora espacios y signos al buscar la carpeta existente`() {
        val existing = listOf("AC_DC", "Guns N' Roses", "Ska-P", "Mägo de Oz", "Heroes Del Silencio")
        assertEquals("AC_DC", ArtistFolders.resolve("AC/DC", existing))
        assertEquals("Guns N' Roses", ArtistFolders.resolve("Guns N Roses", existing))
        assertEquals("Ska-P", ArtistFolders.resolve("Ska P", existing))
        assertEquals("Mägo de Oz", ArtistFolders.resolve("Mago de Oz", existing))
        assertEquals("Heroes Del Silencio", ArtistFolders.resolve("Héroes del Silencio", existing))
    }

    @Test
    fun `crea un nombre nuevo sin acentos si no existe`() {
        assertEquals("Maneskin", ArtistFolders.resolve("Máneskin", listOf("Queen")))
    }

    @Test
    fun `usa el artista del album y quita los invitados`() {
        assertEquals("Bad Bunny", ArtistFolders.artistFor("Bad Bunny feat. Rosalía", null))
        assertEquals("Bad Bunny", ArtistFolders.artistFor("Bad Bunny (ft. Drake)", null))
        assertEquals("Måneskin", ArtistFolders.artistFor("Måneskin & Iggy Pop", "Måneskin"))
        assertEquals("Queen", ArtistFolders.artistFor("Queen", "  "))
    }
}
