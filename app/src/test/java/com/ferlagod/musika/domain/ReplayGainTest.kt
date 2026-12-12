package com.ferlagod.musika.domain

import com.ferlagod.musika.domain.audio.ReplayGain
import com.ferlagod.musika.domain.audio.ReplayGainInfo
import com.ferlagod.musika.domain.model.ReplayGainMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayGainTest {

    @Test
    fun `lee etiquetas Vorbis, TXXX de ID3 y MP4 sin distinguir mayusculas`() {
        val vorbis = ReplayGain.fromTags(
            mapOf("REPLAYGAIN_TRACK_GAIN" to "-6.54 dB", "REPLAYGAIN_TRACK_PEAK" to "0.988525", "REPLAYGAIN_ALBUM_GAIN" to "-7.10 dB"),
        )
        assertEquals(-6.54f, vorbis.trackGainDb!!, 0.001f)
        assertEquals(0.988525f, vorbis.trackPeak!!, 0.000001f)
        assertEquals(-7.10f, vorbis.albumGainDb!!, 0.001f)
        assertNull(vorbis.albumPeak)

        val mp4 = ReplayGain.fromTags(mapOf("----:com.apple.iTunes:replaygain_track_gain" to "+1,5 dB"))
        assertEquals(1.5f, mp4.trackGainDb!!, 0.001f)

        val id3 = ReplayGain.fromTags(mapOf("replaygain_album_gain" to "-3"))
        assertEquals(-3f, id3.albumGainDb!!, 0.001f)
    }

    @Test
    fun `R128 de Opus se convierte a la referencia de ReplayGain`() {
        // -2560 / 256 = -10 dB respecto a -23 LUFS → -5 dB respecto a -18 LUFS
        val info = ReplayGain.fromTags(mapOf("R128_TRACK_GAIN" to "-2560"))
        assertEquals(-5f, info.trackGainDb!!, 0.001f)
    }

    @Test
    fun `valores corruptos o absurdos se ignoran`() {
        assertNull(ReplayGain.parseGain("abc"))
        assertNull(ReplayGain.parseGain("-300 dB"))
        assertNull(ReplayGain.parsePeak("0"))
        assertTrue(ReplayGain.fromTags(mapOf("REPLAYGAIN_TRACK_GAIN" to "n/a")).isEmpty)
    }

    @Test
    fun `modo album usa la de pista si falta y al reves`() {
        val onlyTrack = ReplayGainInfo(trackGainDb = -4f)
        val onlyAlbum = ReplayGainInfo(albumGainDb = -2f)
        assertEquals(-4f, ReplayGain.gainDb(onlyTrack, ReplayGainMode.ALBUM)!!, 0.001f)
        assertEquals(-2f, ReplayGain.gainDb(onlyAlbum, ReplayGainMode.TRACK)!!, 0.001f)
        assertNull(ReplayGain.gainDb(onlyTrack, ReplayGainMode.OFF))
        assertNull(ReplayGain.gainDb(ReplayGainInfo(), ReplayGainMode.TRACK))
    }

    @Test
    fun `el factor nunca sube el volumen y respeta el pico`() {
        // -6 dB ≈ 0.501
        assertEquals(0.501f, ReplayGain.volumeFactor(ReplayGainInfo(trackGainDb = -6f), ReplayGainMode.TRACK), 0.001f)
        // Ganancia positiva: segura, se queda en 1
        assertEquals(1f, ReplayGain.volumeFactor(ReplayGainInfo(trackGainDb = 4f), ReplayGainMode.TRACK), 0f)
        // Pico a 0 dBFS (1.0) y ganancia +3: limitada a 0 dB → 1
        assertEquals(1f, ReplayGain.volumeFactor(ReplayGainInfo(trackGainDb = 3f, trackPeak = 1f), ReplayGainMode.TRACK), 0.0001f)
        // Pico por encima de 0 dBFS (1.26 ≈ +2 dB): la ganancia baja aún más para no recortar
        val db = ReplayGain.gainDb(ReplayGainInfo(trackGainDb = -1f, trackPeak = 1.2589f), ReplayGainMode.TRACK)!!
        assertEquals(-2f, db, 0.01f)
        // Sin datos o desactivado: sin cambios
        assertEquals(1f, ReplayGain.volumeFactor(null, ReplayGainMode.TRACK), 0f)
        assertEquals(1f, ReplayGain.volumeFactor(ReplayGainInfo(trackGainDb = -9f), ReplayGainMode.OFF), 0f)
    }

    @Test
    fun `el factor tiene un minimo para que una etiqueta rota no silencie la pista`() {
        assertEquals(0.01f, ReplayGain.volumeFactor(ReplayGainInfo(trackGainDb = -60f), ReplayGainMode.TRACK), 0f)
    }
}
