package com.ferlagod.musika.data.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LongTrackPositionsTest {
    private val thirtyMin = 30L * 60_000L

    @Test
    fun remembersOnlyLongTracksInMiddleRange() {
        assertFalse(LongTrackPositions.shouldRemember(60_000L, 4L * 60_000L))
        assertFalse(LongTrackPositions.shouldRemember(5_000L, thirtyMin))
        assertTrue(LongTrackPositions.shouldRemember(120_000L, thirtyMin))
        assertFalse(LongTrackPositions.shouldRemember(thirtyMin - 5_000L, thirtyMin))
    }

    @Test
    fun decodeParsesSavedMapSafely() {
        assertEquals(emptyMap<Long, Long>(), LongTrackPositions.decode(null))
        assertEquals(mapOf(42L to 90_000L), LongTrackPositions.decode("""{"42":90000}"""))
    }
}
