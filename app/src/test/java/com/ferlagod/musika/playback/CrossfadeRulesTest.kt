package com.ferlagod.musika.playback

import androidx.media3.common.MediaMetadata
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossfadeRulesTest {
    private fun meta(album: String?, track: Int?, disc: Int? = null, albumArtist: String? = "Zenobia") =
        MediaMetadata.Builder()
            .setAlbumTitle(album)
            .setAlbumArtist(albumArtist)
            .setArtist("Zenobia")
            .setTrackNumber(track)
            .setDiscNumber(disc)
            .build()

    @Test
    fun `la pista siguiente del mismo album no lleva fundido`() {
        assertTrue(CrossfadeController.isAlbumContinuation(meta("VI", 3), meta("VI", 4)))
        assertTrue(CrossfadeController.isAlbumContinuation(meta("VI", 12, disc = 1), meta("VI", 1, disc = 2)))
    }

    @Test
    fun `otro album, salto de pistas o datos incompletos si llevan fundido`() {
        assertFalse(CrossfadeController.isAlbumContinuation(meta("VI", 3), meta("Supervivientes", 4)))
        assertFalse(CrossfadeController.isAlbumContinuation(meta("VI", 3), meta("VI", 7)))
        assertFalse(CrossfadeController.isAlbumContinuation(meta("VI", null), meta("VI", 4)))
        assertFalse(CrossfadeController.isAlbumContinuation(meta(null, 3), meta(null, 4)))
        assertFalse(CrossfadeController.isAlbumContinuation(meta("Greatest Hits", 3), meta("Greatest Hits", 4, albumArtist = "Queen")))
    }
}
