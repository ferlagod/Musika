package com.ferlagod.musika.data.lyrics

import com.ferlagod.musika.domain.model.LyricLine
import com.ferlagod.musika.domain.model.Lyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    @Test
    fun `parses timestamps, repeats and fractions`() {
        val lrc = """
            [ar:Artista]
            [ti:Título]
            [00:01.50]Primera
            [00:10][01:20.123]Estribillo
            [1:02.5]Tercera
        """.trimIndent()
        val synced = LrcParser.parse(lrc) as Lyrics.Synced
        assertEquals(
            listOf(
                LyricLine(1_500, "Primera"),
                LyricLine(10_000, "Estribillo"),
                LyricLine(62_500, "Tercera"),
                LyricLine(80_123, "Estribillo"),
            ),
            synced.lines,
        )
    }

    @Test
    fun `applies offset and strips word timestamps`() {
        val synced = LrcParser.parse("[offset:+500]\n[00:02.00]<00:02.00>Hola <00:02.50>mundo") as Lyrics.Synced
        assertEquals(listOf(LyricLine(1_500, "Hola mundo")), synced.lines)
    }

    @Test
    fun `plain text without timestamps is plain lyrics`() {
        val plain = LrcParser.parse("﻿[ar:X]\nLínea uno\nLínea dos") as Lyrics.Plain
        assertEquals("Línea uno\nLínea dos", plain.text)
        assertNull(LrcParser.parse("[ar:X]\n\n"))
    }

    @Test
    fun `indexAt finds the active line`() {
        val synced = Lyrics.Synced(listOf(LyricLine(1_000, "a"), LyricLine(5_000, "b"), LyricLine(9_000, "c")))
        assertEquals(-1, synced.indexAt(500))
        assertEquals(0, synced.indexAt(1_000))
        assertEquals(1, synced.indexAt(8_999))
        assertEquals(2, synced.indexAt(60_000))
        assertTrue(Lyrics.Synced(emptyList()).indexAt(100) == -1)
    }
}
