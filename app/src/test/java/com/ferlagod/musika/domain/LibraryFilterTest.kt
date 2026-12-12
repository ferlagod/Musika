package com.ferlagod.musika.domain

import com.ferlagod.musika.domain.model.AppSettings
import com.ferlagod.musika.domain.model.FolderKey
import com.ferlagod.musika.domain.model.LibraryFilter
import com.ferlagod.musika.testutil.testTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryFilterTest {

    @Test
    fun `empty filter keeps the same list`() {
        val list = listOf(testTrack(1))
        assertSame(list, LibraryFilter().apply(list))
    }

    @Test
    fun `hides short audios but keeps unknown duration`() {
        val filter = LibraryFilter(minDurationMs = 30_000)
        assertFalse(filter.accepts(testTrack(1, durationMs = 8_000))) // nota de voz
        assertTrue(filter.accepts(testTrack(2, durationMs = 30_000)))
        assertTrue(filter.accepts(testTrack(3, durationMs = 0))) // duración desconocida
    }

    @Test
    fun `excluded folder hides its subfolders but not similar names`() {
        val filter = LibraryFilter(excludedFolders = setOf(FolderKey.of("external_primary", "Music/Rock")))
        assertFalse(filter.accepts(testTrack(1, path = "Music/Rock/")))
        assertFalse(filter.accepts(testTrack(2, path = "Music/Rock/Directos/")))
        assertTrue(filter.accepts(testTrack(3, path = "Music/Rockabilly/")))
        assertTrue(filter.accepts(testTrack(4, path = "Music/")))
    }

    @Test
    fun `excluded folder only applies to its volume`() {
        val filter = LibraryFilter(excludedFolders = setOf(FolderKey.of("1234-abcd", "WhatsApp")))
        assertFalse(filter.accepts(testTrack(1, path = "WhatsApp/Media/", volume = "1234-abcd")))
        assertTrue(filter.accepts(testTrack(2, path = "WhatsApp/Media/", volume = "external_primary")))
    }

    @Test
    fun `both rules combine`() {
        val filter = AppSettings(minTrackDurationSec = 15, excludedFolders = setOf("external_primary:Notifications")).libraryFilter
        val kept = filter.apply(
            listOf(
                testTrack(1, durationMs = 5_000),
                testTrack(2, path = "Notifications/"),
                testTrack(3, path = "Music/"),
            ),
        )
        assertEquals(listOf(3L), kept.map { it.id })
    }

    @Test
    fun `folder key round trip`() {
        val key = FolderKey.of("external_primary", "/Music/Rock/")
        assertEquals("external_primary:Music/Rock", key)
        assertEquals("external_primary", FolderKey.volumeOf(key))
        assertEquals("Music/Rock", FolderKey.pathOf(key))
    }
}
