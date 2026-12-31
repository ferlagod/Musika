package com.ferlagod.musika.domain

import com.ferlagod.musika.domain.usecase.TrackRelinker
import com.ferlagod.musika.domain.usecase.toKnown
import com.ferlagod.musika.testutil.testTrack
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackRelinkerTest {
    private val uno = testTrack(1, title = "Uno", artist = "A")
    private val dos = testTrack(2, title = "Dos", artist = "B")
    private val tres = testTrack(3, title = "Tres", artist = "C", volume = "1234-abcd")
    private val known = listOf(uno, dos, tres).associate { it.id to it.toKnown() }

    private fun plan(library: List<com.ferlagod.musika.domain.model.LocalTrack>, valid: Boolean, k: Map<Long, com.ferlagod.musika.domain.usecase.KnownTrack> = known) =
        TrackRelinker.plan(k, k.keys, library, valid)

    @Test
    fun `en el mismo movil no se toca nada`() {
        assertEquals(emptyMap<Long, Long>(), plan(listOf(uno, dos, tres), valid = true))
    }

    @Test
    fun `en otro movil los ids intercambiados siguen a su cancion`() {
        assertEquals(mapOf(1L to 2L, 2L to 1L), plan(listOf(uno.copy(id = 2), dos.copy(id = 1), tres), valid = false))
    }

    @Test
    fun `en otro movil lo que no esta queda marcado y nunca apunta a otra cancion`() {
        val otra = testTrack(1, title = "Otra", artist = "Z")
        val changes = plan(listOf(otra), valid = false)
        assertEquals(setOf(1L, 2L, 3L), changes.keys)
        assertEquals(3, changes.values.filter { it < 0 }.toSet().size)
    }

    @Test
    fun `lo marcado se enlaza cuando aparece aunque este en otra carpeta`() {
        val pending = mapOf(-1L to uno.toKnown())
        assertEquals(mapOf(-1L to 50L), plan(listOf(uno.copy(id = 50, relativePath = "Music/Nueva/")), valid = true, k = pending))
        assertEquals(emptyMap<Long, Long>(), plan(listOf(dos), valid = true, k = pending))
    }

    @Test
    fun `una tarjeta sin montar no se cambia por una copia parecida`() {
        val copia = tres.copy(id = 30, volumeName = "external_primary", relativePath = "Music/Copia/")
        assertEquals(emptyMap<Long, Long>(), plan(listOf(uno, dos, copia), valid = true))
        // El mismo archivo reescaneado con otro id, sí
        assertEquals(mapOf(3L to 31L), plan(listOf(uno, dos, tres.copy(id = 31)), valid = true))
    }
}
