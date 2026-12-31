package com.ferlagod.musika.domain

import com.ferlagod.musika.domain.usecase.QueueGaps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueGapsTest {
    private val gaps = QueueGaps(original = listOf(9, 1, 2, 8, 7, 3), missing = setOf(9, 8, 7))

    @Test
    fun `sin tocar la cola se recupera tal cual`() {
        val m = gaps.merge(listOf(1, 2, 3))
        assertEquals(gaps.original, m.ids)
        assertEquals(listOf(1, 2, 5), m.positions.toList())
    }

    @Test
    fun `las que faltan siguen a su vecina al reordenar y anadir`() {
        assertEquals(listOf<Long>(9, 3, 2, 8, 7, 5, 1), gaps.merge(listOf(3, 2, 5, 1)).ids)
    }

    @Test
    fun `si se quita la vecina van tras la anterior que siga`() {
        assertEquals(listOf<Long>(9, 1, 8, 7, 3), gaps.merge(listOf(1, 3)).ids)
    }

    @Test
    fun `cola vaciada a mano no resucita las que faltan`() {
        assertEquals(emptyList<Long>(), gaps.merge(emptyList()).ids)
    }

    @Test
    fun `las repetidas se distinguen por aparicion`() {
        val g = QueueGaps(listOf(1, 1, 8, 2), setOf(8))
        assertEquals(listOf<Long>(1, 1, 8, 2), g.merge(listOf(1, 1, 2)).ids)
    }

    @Test
    fun `el orden aleatorio se lleva a la lista completa sin perder ninguna`() {
        val m = gaps.merge(listOf(1, 2, 3))
        val order = m.shuffleOrder(listOf(2, 0, 1))
        assertEquals(listOf(5, 1, 2), order.take(3))
        assertEquals(m.ids.indices.toList(), order.sorted())
    }

    @Test
    fun `si no falta nada no hay huecos`() {
        assertNull(QueueGaps.of(listOf(1, 2), setOf(1, 2, 3)))
        assertEquals(setOf(2L), QueueGaps.of(listOf(1, 2), setOf(1))?.missing)
    }
}
