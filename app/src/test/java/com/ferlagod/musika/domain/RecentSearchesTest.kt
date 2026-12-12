package com.ferlagod.musika.domain

import com.ferlagod.musika.domain.usecase.RecentSearches
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentSearchesTest {
    @Test
    fun `newest first without duplicates`() {
        assertEquals(listOf("Queen", "rock"), RecentSearches.push(listOf("rock", "queen"), " Queen "))
    }

    @Test
    fun `keeps at most ten`() {
        val history = (1..10).map { "q$it" }
        val next = RecentSearches.push(history, "nueva")
        assertEquals(10, next.size)
        assertEquals("nueva", next.first())
        assertEquals("q9", next.last())
    }

    @Test
    fun `blank queries are ignored`() {
        assertEquals(listOf("a"), RecentSearches.push(listOf("a"), "   "))
    }
}
