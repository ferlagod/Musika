package com.ferlagod.musika.data.local.file

import org.junit.Assert.assertEquals
import org.junit.Test

class Id3GenresTest {
    @Test
    fun `traduce codigos estandar y de la ampliacion de Winamp`() {
        assertEquals("Rock", Id3Genres.decode("(17)"))
        assertEquals("Heavy Metal", Id3Genres.decode("137"))
        assertEquals("Heavy Metal", Id3Genres.decode("(137)"))
    }

    @Test
    fun `deja intactos los textos y los codigos desconocidos`() {
        assertEquals("Folk Metal", Id3Genres.decode("Folk Metal"))
        assertEquals("999", Id3Genres.decode("999"))
    }
}
