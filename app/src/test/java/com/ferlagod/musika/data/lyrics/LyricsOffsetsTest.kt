package com.ferlagod.musika.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsOffsetsTest {
    @Test
    fun clampEnforcesBounds() {
        assertEquals(LyricsOffsets.MAX_OFFSET_MS, LyricsOffsets.clamp(999_000L))
        assertEquals(-LyricsOffsets.MAX_OFFSET_MS, LyricsOffsets.clamp(-999_000L))
        assertEquals(1500L, LyricsOffsets.clamp(1500L))
    }

    @Test
    fun decodeHandlesInvalidOrEmptyJson() {
        assertEquals(emptyMap<String, Long>(), LyricsOffsets.decode(null))
        assertEquals(emptyMap<String, Long>(), LyricsOffsets.decode(""))
        assertEquals(emptyMap<String, Long>(), LyricsOffsets.decode("not json"))
        assertEquals(mapOf("a.mp3" to -500L), LyricsOffsets.decode("""{"a.mp3":-500}"""))
    }
}
