package com.ferlagod.musika.domain

import com.ferlagod.musika.domain.playback.AbRepeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AbRepeatTest {

    @Test
    fun `marca A y luego B y vuelve a A al llegar a B`() {
        val a = AbRepeat.None.mark(10_000)
        assertTrue(a.awaitingEnd)
        assertFalse(a.shouldLoop(60_000))
        val ab = a.mark(25_000)
        assertTrue(ab.isActive)
        assertFalse(ab.shouldLoop(24_999))
        assertTrue(ab.shouldLoop(25_000))
    }

    @Test
    fun `B antes de A intercambia los puntos`() {
        val ab = AbRepeat.None.mark(30_000).mark(5_000)
        assertEquals(5_000L, ab.startMs)
        assertEquals(30_000L, ab.endMs)
    }

    @Test
    fun `un tramo demasiado corto se ignora y con el tramo completo empieza otro`() {
        val a = AbRepeat.None.mark(10_000)
        assertEquals(a, a.mark(10_400))
        val again = a.mark(20_000).mark(50_000)
        assertEquals(50_000L, again.startMs)
        assertNull(again.endMs)
    }

    @Test
    fun `fracciones para dibujar en la barra`() {
        val ab = AbRepeat(startMs = 30_000, endMs = 90_000)
        val f = ab.fractions(120_000)!!
        assertEquals(0.25f, f.first, 0.0001f)
        assertEquals(0.75f, f.second!!, 0.0001f)
        assertNull(AbRepeat.None.fractions(120_000))
        assertNull(ab.fractions(0))
    }
}
