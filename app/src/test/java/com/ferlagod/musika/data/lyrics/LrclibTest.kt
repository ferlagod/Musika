package com.ferlagod.musika.data.lyrics

import com.ferlagod.musika.data.remote.LrclibTrack
import com.ferlagod.musika.data.remote.toCandidate
import com.ferlagod.musika.domain.lyrics.LyricsCandidate
import com.ferlagod.musika.domain.lyrics.LyricsMatcher
import com.ferlagod.musika.domain.lyrics.LyricsQuery
import com.ferlagod.musika.domain.model.Lyrics
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrclibTest {
    /** La misma configuración que NetworkModule. */
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    private val searchResponse = """
        [
          {"id": 3396226, "name": "I Want to Live", "trackName": "I Want to Live", "artistName": "Borislav Slavov",
           "albumName": "Baldur's Gate 3 (Original Game Soundtrack)", "duration": 233.0, "instrumental": false,
           "plainLyrics": "I feel your breath upon my neck\nA soft caress as cold as death",
           "syncedLyrics": "[00:17.12] I feel your breath upon my neck\n[03:20.31] A soft caress as cold as death\n"},
          {"id": 42, "trackName": "Intro", "artistName": "X", "albumName": null, "duration": null,
           "instrumental": true, "plainLyrics": null, "syncedLyrics": null, "extraField": 1}
        ]
    """.trimIndent()

    @Test
    fun `parsea la respuesta de LRCLIB y la convierte en candidatos`() {
        val tracks = json.decodeFromString(ListSerializer(LrclibTrack.serializer()), searchResponse)
        assertEquals(2, tracks.size)
        val c = tracks[0].toCandidate()
        assertEquals(3396226L, c.id)
        assertEquals("Borislav Slavov", c.artist)
        assertEquals(233_000L, c.durationMs)
        assertTrue(c.hasSynced)
        assertEquals(c.synced, c.content)

        val instrumental = tracks[1].toCandidate()
        assertTrue(instrumental.instrumental)
        assertNull(instrumental.durationMs)
        assertFalse(instrumental.hasLyrics)
    }

    @Test
    fun `la letra sincronizada descargada se interpreta con el parser de lrc`() {
        val c = json.decodeFromString(ListSerializer(LrclibTrack.serializer()), searchResponse)[0].toCandidate()
        val lyrics = LrcParser.parse(c.content!!) as Lyrics.Synced
        assertEquals(2, lyrics.lines.size)
        assertEquals(17_120L, lyrics.lines[0].timeMs)
        assertEquals("I feel your breath upon my neck", lyrics.lines[0].text)
    }

    private fun candidate(
        id: Long, title: String, artist: String, durationMs: Long?, synced: Boolean = true, album: String? = null,
    ) = LyricsCandidate(
        id = id, title = title, artist = artist, album = album, durationMs = durationMs,
        synced = if (synced) "[00:01.00]la" else null, plain = "la",
    )

    @Test
    fun `normaliza acentos, mayusculas y anadidos de version`() {
        assertEquals("cancion de la manana", LyricsMatcher.normalize("Canción de la Mañana (Remastered 2011)"))
        assertEquals("beatles", LyricsMatcher.normalize("The Beatles"))
        assertEquals("rosalia", LyricsMatcher.normalize("ROSALÍA feat. Bad Bunny", isArtist = true))
        assertEquals(1.0, LyricsMatcher.similarity("Hey Jude - Remastered 2009", "Hey Jude"), 0.0)
    }

    @Test
    fun `elige la de titulo y duracion correctos y prefiere la sincronizada`() {
        val q = LyricsQuery("Hey Jude", "The Beatles", "1", durationMs = 431_000)
        val live = candidate(1, "Hey Jude (Live)", "The Beatles", 500_000) // otra versión: 69 s más
        val plain = candidate(2, "Hey Jude", "The Beatles", 431_500, synced = false)
        val synced = candidate(3, "Hey Jude", "Beatles", 430_000)
        val other = candidate(4, "Let It Be", "The Beatles", 431_000)
        assertNull(LyricsMatcher.score(q, live))
        assertEquals(3L, LyricsMatcher.best(q, listOf(live, plain, other, synced))?.id)
        assertEquals(listOf(3L, 2L, 4L), LyricsMatcher.rank(q, listOf(live, plain, other, synced)).map { it.id })
    }

    @Test
    fun `sin un candidato fiable no se descarga nada`() {
        val q = LyricsQuery("Entre dos aguas", "Paco de Lucía", null, 360_000)
        val wrong = candidate(1, "Bulerías", "Camarón", 360_000)
        assertNull(LyricsMatcher.best(q, listOf(wrong)))
        // Sin duración conocida se puede aceptar si título y artista coinciden
        assertNotNull(LyricsMatcher.best(q, listOf(candidate(2, "Entre Dos Aguas", "Paco de Lucia", null))))
    }

    @Test
    fun `otra cancion del mismo artista y duracion no se acepta sola`() {
        val q = LyricsQuery("Hey Jude", "The Beatles", null, 431_000)
        assertNull(LyricsMatcher.best(q, listOf(candidate(9, "Let It Be", "The Beatles", 431_000))))
    }
}
