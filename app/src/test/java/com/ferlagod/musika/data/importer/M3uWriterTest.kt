package com.ferlagod.musika.data.importer

import com.ferlagod.musika.testutil.testTrack
import org.junit.Assert.assertEquals
import org.junit.Test

class M3uWriterTest {
    private val inMemory = testTrack(1, "Canción", artist = "Grupo", durationMs = 185_400, path = "Music/Rock/", displayName = "01 Canción.mp3")
    private val onSd = testTrack(2, "Otra", artist = "Solista", durationMs = 0, path = "Música/", volume = "1234-abcd", displayName = "otra.flac")

    @Test
    fun `writes extended m3u with absolute paths`() {
        val text = M3uWriter.write(listOf(inMemory, onSd))
        val expected = """
            #EXTM3U
            #EXTINF:185,Grupo - Canción
            /storage/emulated/0/Music/Rock/01 Canción.mp3
            #EXTINF:-1,Solista - Otra
            /storage/1234-ABCD/Música/otra.flac

        """.trimIndent()
        assertEquals(expected, text)
    }

    @Test
    fun `exported list reads back with our own parser`() {
        val entries = M3uParser.parse(M3uWriter.write(listOf(inMemory)))
        assertEquals(1, entries.size)
        assertEquals("Grupo", entries[0].artist)
        assertEquals("Canción", entries[0].title)
        assertEquals(185, entries[0].durationSec)
        assertEquals(inMemory, M3uMatcher(listOf(inMemory, onSd)).match(entries[0]))
    }

    @Test
    fun `track in volume root has no double slash`() {
        assertEquals("/storage/emulated/0/a.mp3", M3uWriter.absolutePath(testTrack(3, path = "", displayName = "a.mp3")))
    }
}
