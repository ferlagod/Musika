package com.ferlagod.musika.domain

import com.ferlagod.musika.domain.usecase.PlaylistEdits
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistEditsTest {

    @Test
    fun `unique name adds a counter ignoring case`() {
        assertEquals("Rock", PlaylistEdits.uniqueName("Rock", listOf("Pop")))
        assertEquals("rock (2)", PlaylistEdits.uniqueName(" rock ", listOf("Rock")))
        assertEquals("Rock (3)", PlaylistEdits.uniqueName("Rock", listOf("Rock", "rock (2)")))
        assertEquals("Lista", PlaylistEdits.uniqueName("   ", emptyList()))
    }

    @Test
    fun `append skips tracks already in the list and repeated input`() {
        assertEquals(listOf(1L, 2L, 3L, 4L), PlaylistEdits.append(listOf(1, 2), listOf(2, 3, 3, 4)))
        assertEquals(listOf(1L), PlaylistEdits.append(listOf(1), listOf(1)))
    }

    @Test
    fun `remove all deletes every occurrence`() {
        assertEquals(listOf(2L), PlaylistEdits.removeAll(listOf(1, 2, 1, 3), listOf(1, 3)))
    }

    @Test
    fun `visible order keeps hidden tracks in place`() {
        // 9 está oculta (filtro) o ya no existe: no se ve ni se mueve
        val current = listOf(1L, 9L, 2L, 3L)
        assertEquals(listOf(3L, 9L, 1L, 2L), PlaylistEdits.applyVisibleOrder(current, listOf(3, 1, 2)))
    }

    @Test
    fun `visible order handles repeated tracks`() {
        val current = listOf(1L, 2L, 1L)
        assertEquals(listOf(2L, 1L, 1L), PlaylistEdits.applyVisibleOrder(current, listOf(2, 1, 1)))
    }

    @Test
    fun `invalid visible order changes nothing`() {
        val current = listOf(1L, 2L, 3L)
        assertEquals(current, PlaylistEdits.applyVisibleOrder(current, listOf(1, 2))) // falta una
        assertEquals(current, PlaylistEdits.applyVisibleOrder(current, listOf(1, 2, 4))) // sobra otra
    }

    @Test
    fun `move within bounds`() {
        assertEquals(listOf("b", "c", "a"), PlaylistEdits.move(listOf("a", "b", "c"), 0, 2))
        assertEquals(listOf("a", "b"), PlaylistEdits.move(listOf("a", "b"), 0, 5))
    }
}
