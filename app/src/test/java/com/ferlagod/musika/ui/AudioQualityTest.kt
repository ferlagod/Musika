package com.ferlagod.musika.ui

import com.ferlagod.musika.domain.playback.AudioFormatInfo
import com.ferlagod.musika.ui.player.AudioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioQualityTest {
    @Test
    fun losslessShowsDepthAndRateFromPlayer() {
        val f = AudioFormatInfo("audio/flac", 96_000, 24, null)
        assertEquals("FLAC · 24 bit · 96 kHz", AudioQuality.label("audio/flac", f, 0, 0))
        assertEquals("FLAC · 16 bit · 44.1 kHz", AudioQuality.label("audio/flac", f.copy(sampleRateHz = 44_100, bitDepth = 16), 0, 0))
        assertTrue(AudioQuality.isLossless("FLAC · 16 bit"))
    }

    @Test
    fun lossyUsesPlayerBitrate() {
        val f = AudioFormatInfo("audio/mpeg", 44_100, null, 320_000)
        assertEquals("MP3 · 320 kbps", AudioQuality.label("audio/mpeg", f, 0, 0))
    }

    @Test
    fun lossyEstimatesFromSizeAndSnapsToStandard() {
        // 3 min a 320 kbps = 7.2 MB, más ~150 KB de carátula
        val size = 320_000L / 8 * 180 + 150_000
        assertEquals("MP3 · 320 kbps", AudioQuality.label("audio/mpeg", null, size, 180_000))
        // VBR: no se redondea si cae lejos de una tasa estándar
        assertEquals("AAC · 245 kbps", AudioQuality.label("audio/mp4", null, 245_000L / 8 * 200, 200_000))
    }

    @Test
    fun unknownInputGivesNothing() {
        assertNull(AudioQuality.label(null, null, 1000, 1000))
        assertEquals("FLAC", AudioQuality.label("audio/flac", null, 10_000_000, 200_000))
    }
}
