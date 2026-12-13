package com.ferlagod.musika.data

import com.ferlagod.musika.data.tags.MetadataFill
import com.ferlagod.musika.domain.model.MetadataSuggestion
import com.ferlagod.musika.domain.model.TagField
import com.ferlagod.musika.domain.model.TrackTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataFillTest {

    private fun current(
        title: String = "Thunderstruck",
        artist: String = "AC/DC",
        album: String? = null,
        year: String? = null,
        genre: String? = null,
        track: String? = null,
        hasArtwork: Boolean = false,
        durationMs: Long? = 292_000,
    ) = MetadataFill.Current(title, artist, album, null, year, genre, track, null, hasArtwork, durationMs)

    private fun suggestion(
        title: String = "Thunderstruck",
        artist: String = "AC/DC",
        album: String? = "The Razors Edge",
        year: String? = "1990",
        track: Int? = 1,
        genre: String? = "Hard rock",
        score: Int = 100,
        durationMs: Long? = 292_500,
    ) = MetadataSuggestion(
        recordingId = "rec", releaseId = "rel-$album", releaseGroupId = "rg", title = title, artist = artist,
        album = album, albumArtist = artist, year = year, trackNumber = track, discNumber = null, genre = genre,
        durationMs = durationMs, score = score,
    )

    @Test
    fun `rellena los campos vacios y pide la caratula de la edicion`() {
        val plan = MetadataFill.plan(current(), listOf(suggestion()))
        assertEquals("The Razors Edge", plan.fields[TagField.ALBUM])
        assertEquals("AC/DC", plan.fields[TagField.ALBUM_ARTIST])
        assertEquals("1990", plan.fields[TagField.YEAR])
        assertEquals("1", plan.fields[TagField.TRACK])
        assertEquals("Hard rock", plan.fields[TagField.GENRE])
        assertEquals("rel-The Razors Edge", plan.coverFrom?.releaseId)
    }

    @Test
    fun `nunca cambia lo que ya tiene valor`() {
        val plan = MetadataFill.plan(
            current(album = "The Razors Edge", year = "1991", genre = "Rock", track = "1", hasArtwork = true),
            listOf(suggestion()),
        )
        assertTrue(plan.isEmpty)
    }

    @Test
    fun `con album propio solo usa una edicion de ese mismo album`() {
        val compilation = suggestion(album = "Greatest Hits", year = "2005", track = 7)
        val plan = MetadataFill.plan(current(album = "The Razors Edge"), listOf(compilation))
        // Ni año, ni pista, ni carátula de un recopilatorio; el género sí, que es de la canción
        assertNull(plan.fields[TagField.YEAR])
        assertNull(plan.fields[TagField.TRACK])
        assertNull(plan.fields[TagField.ALBUM])
        assertNull(plan.coverFrom)
        assertEquals("Hard rock", plan.fields[TagField.GENRE])
    }

    @Test
    fun `descarta otra cancion, otro artista, poca puntuacion o duracion distinta`() {
        val others = listOf(
            suggestion(title = "Highway to Hell"),
            suggestion(artist = "Metallica"),
            suggestion(score = 60),
            suggestion(durationMs = 400_000),
        )
        assertTrue(MetadataFill.plan(current(), others).isEmpty)
    }

    @Test
    fun `tolera versiones remasterizadas, tildes y mayusculas`() {
        val plan = MetadataFill.plan(
            current(title = "Entre dos tierras - Remastered 2007", artist = "Héroes del Silencio", durationMs = null),
            listOf(suggestion(title = "Entre dos tierras", artist = "Heroes Del Silencio", album = "Senderos de traición")),
        )
        assertEquals("Senderos de traición", plan.fields[TagField.ALBUM])
    }

    @Test
    fun `los marcadores de desconocido cuentan como vacios`() {
        val tags = TrackTags(
            trackId = 1,
            values = mapOf(TagField.TITLE to "Song", TagField.ARTIST to "Band", TagField.ALBUM to "<unknown>", TagField.YEAR to "0"),
            hasArtwork = true,
        )
        val c = MetadataFill.Current.of(tags, 1000)
        assertNull(c.album)
        assertNull(c.year)
        assertTrue(c.incomplete)
        assertTrue(c.searchable)
        assertFalse(MetadataFill.Current.of(tags.copy(values = mapOf(TagField.TITLE to "Song")), null).searchable)
    }

    @Test
    fun `solo cuenta como incompleta si falta el album o la caratula`() {
        // Le faltan año, género y pista, pero tiene lo importante: no se busca
        assertFalse(current(album = "Back in Black", year = null, genre = null, track = null, hasArtwork = true).incomplete)
        assertTrue(current(album = "Back in Black", hasArtwork = false).incomplete)
        assertTrue(current(album = null, hasArtwork = true).incomplete)
    }
}
