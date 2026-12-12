package com.ferlagod.musika.domain

import com.ferlagod.musika.domain.lyrics.BulkLyricsProgress
import com.ferlagod.musika.domain.lyrics.BulkLyricsProgress.Outcome
import org.junit.Assert.assertEquals
import org.junit.Test

class BulkLyricsProgressTest {

    @Test
    fun `cuenta cada resultado y el porcentaje`() {
        val p = listOf(Outcome.FOUND, Outcome.ALREADY, Outcome.NOT_FOUND, Outcome.FOUND, Outcome.ERROR, Outcome.ALREADY)
            .fold(BulkLyricsProgress(total = 8)) { acc, o -> acc.record(o) }
        assertEquals(BulkLyricsProgress(total = 8, done = 6, found = 2, already = 2, notFound = 1, errors = 1), p)
        assertEquals(75, p.percent)
        assertEquals(4, p.searched)
    }

    @Test
    fun `una biblioteca vacia no divide por cero`() {
        assertEquals(0, BulkLyricsProgress().percent)
    }
}
