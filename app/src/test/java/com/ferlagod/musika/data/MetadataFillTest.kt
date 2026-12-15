package com.ferlagod.musika.data

import com.ferlagod.musika.data.tags.MetadataFill
import com.ferlagod.musika.domain.model.LocalTrack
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
        // Le faltan año, género y pista, pero tiene lo importante: no se busca en MusicBrainz
        val c = current(album = "Back in Black", year = null, genre = null, track = null, hasArtwork = true)
        assertFalse(c.incomplete)
        assertTrue(c.needsGenre)
        assertTrue(current(album = "Back in Black", hasArtwork = false).incomplete)
        assertTrue(current(album = null, hasArtwork = true).incomplete)
    }

    @Test
    fun `indice local hereda genero mayoritario del album y si no del artista`() {
        fun track(id: Long, artist: String, album: String, genre: String?) = LocalTrack(
            id = id, contentUri = "content://t/$id", title = "Song $id", artist = artist, album = album,
            albumArtist = null, albumId = 1, artistId = 1, genre = genre, trackNumber = null, discNumber = null,
            year = null, durationMs = 180_000, sizeBytes = 1000, mimeType = "audio/mpeg",
            displayName = "s$id.mp3", relativePath = "Music/", volumeName = "external_primary",
            dateAddedEpochSec = 0, dateModifiedEpochSec = 0,
        )
        val t1 = track(1, "Iron Maiden", "Powerslave", "Heavy Metal")
        val t2 = track(2, "Iron Maiden", "Powerslave", "Heavy Metal")
        val t3 = track(3, "Iron Maiden", "Powerslave", "Rock")
        val t4 = track(4, "Iron Maiden", "Piece of Mind", null)
        val t5 = track(5, "Lepoka", "Bibere Vivere", "<unknown>")

        val index = MetadataFill.LocalLibraryIndex(listOf(t1, t2, t3, t4, t5))
        assertEquals("Heavy Metal", index.genreFor(t1.albumKey, "Iron Maiden"))
        assertEquals("Heavy Metal", index.genreFor(t4.albumKey, "Iron Maiden"))
        assertNull(index.genreFor(t5.albumKey, "Lepoka"))
    }

    @Test
    fun `indice local hereda año del album y lista pistas compañeras`() {
        fun track(id: Long, year: Int?) = LocalTrack(
            id = id, contentUri = "content://t/$id", title = "Song $id", artist = "Iron Maiden", album = "Powerslave",
            albumArtist = null, albumId = 1, artistId = 1, genre = "Heavy Metal", trackNumber = id.toInt(), discNumber = null,
            year = year, durationMs = 180_000, sizeBytes = 1000, mimeType = "audio/mpeg",
            displayName = "s$id.mp3", relativePath = "Music/", volumeName = "external_primary",
            dateAddedEpochSec = 0, dateModifiedEpochSec = 0,
        )
        val t1 = track(1, 1984)
        val t2 = track(2, 1984)
        val t3 = track(3, null)
        val index = MetadataFill.LocalLibraryIndex(listOf(t1, t2, t3))
        assertEquals("1984", index.yearFor(t3.albumKey))
        assertEquals(listOf(1L, 2L), index.albumPeers(t3.albumKey, excludeTrackId = 3L).map { it.id })
    }

    @Test
    fun `normaliza generos respetando la biblioteca y descartando basura ID3v1`() {
        val existing = mapOf("hard rock" to "Hard Rock", "rock" to "Rock")
        assertEquals("Hard Rock", MetadataFill.GenreNormalizer.normalize("hard rock", existing))
        assertEquals("Rock", MetadataFill.GenreNormalizer.normalize("Rock y Alternativo", existing))
        assertEquals("Hip-Hop", MetadataFill.GenreNormalizer.normalize("Hip-Hop/Rap", existing))
        assertEquals("Folk Metal", MetadataFill.GenreNormalizer.normalize("folk metal", existing))
        assertNull(MetadataFill.cleanGenre("(17)"))
        assertNull(MetadataFill.cleanGenre("255"))
        assertNull(MetadataFill.cleanGenre("Other"))
        assertNull(MetadataFill.cleanGenre("None"))
    }

    @Test
    fun `plan acepta coverUrl de iTunes cuando no hay releaseId de MusicBrainz`() {
        val itunesSuggestion = suggestion().copy(
            releaseId = null,
            releaseGroupId = null,
            coverUrl = "https://cdn.example/600x600bb.jpg",
        )
        val plan = MetadataFill.plan(current(), listOf(itunesSuggestion))
        assertEquals("https://cdn.example/600x600bb.jpg", plan.coverFrom?.coverUrl)
    }

    @Test
    fun `deduce artistas de las carpetas sin la raiz ni prefijos de lista`() {
        assertEquals(listOf("Ska-P"), MetadataFill.artistsFromPath("Music/Ska-P/This Is Ska-P/"))
        assertEquals(listOf("Warcry", "Inmortal"), MetadataFill.artistsFromPath("Music/Warcry/Inmortal/"))
        assertEquals(listOf("Papa Roach"), MetadataFill.artistsFromPath("Music/Papa Roach/"))
        assertTrue(MetadataFill.artistsFromPath("Music/").isEmpty())
    }

    @Test
    fun `con artista deducido de la carpeta solo acepta una grabacion de ese artista`() {
        val probe = current(artist = "Ska-P", durationMs = 200_000)
        val others = listOf(
            suggestion(title = "Thunderstruck", artist = "Otro Grupo", durationMs = 200_000),
            suggestion(title = "Thunderstruck", artist = "Ska-P", durationMs = 201_000),
        )
        assertEquals(listOf("Ska-P"), MetadataFill.matching(probe, others).map { it.artist })
    }

    @Test
    fun `busca sin numero de pista ni anadidos entre corchetes`() {
        assertEquals("La última vez", MetadataFill.searchTitle("02. La última vez [SUPERNOVA 2015]"))
        assertEquals("Al pie del cañón", MetadataFill.searchTitle("04 - Al pie del cañón"))
        assertEquals("1979", MetadataFill.searchTitle("1979"))
        assertEquals("99 Luftballons", MetadataFill.searchTitle("99 Luftballons"))
        assertEquals("Thunderstruck", MetadataFill.searchTitle("Thunderstruck (Live)"))
    }

    @Test
    fun `saca el disco de los corchetes del titulo salvo coletillas de version`() {
        assertEquals("SUPERNOVA", MetadataFill.albumHint("02. La última vez [SUPERNOVA 2015]"))
        assertNull(MetadataFill.albumHint("Thunderstruck (Live)"))
        assertNull(MetadataFill.albumHint("Song (Remastered 2011)"))
        assertNull(MetadataFill.albumHint("Sin corchetes"))
    }

    @Test
    fun `prefiere el disco del corchete y la grabacion de duracion mas parecida`() {
        val local = current(title = "La fiebre del oro", artist = "Zenobia", durationMs = 251_472)
            .copy(albumHint = "SUPERNOVA")
        val reRecording = suggestion(title = "La Fiebre del Oro (feat. Felix Lasa & Leize)", artist = "Zenobia",
            album = "Melodías Encantadas", year = "2024", track = 4, durationMs = 246_720)
        val compilation = suggestion(title = "La Fiebre del Oro", artist = "Zenobia", album = "Forever (Rarezas)",
            year = "2014", track = 3, durationMs = 251_304)
        val original = suggestion(title = "La Fiebre del Oro", artist = "Zenobia", album = "Supernova",
            year = "2014", track = 8, durationMs = 251_327)
        val plan = MetadataFill.plan(local, listOf(reRecording, compilation, original))
        assertEquals("Supernova", plan.fields[TagField.ALBUM])
        assertEquals("8", plan.fields[TagField.TRACK])

        // Sin pista en el título: al menos no se queda con la regrabación, que dura casi 5 s menos
        val noHint = MetadataFill.plan(local.copy(albumHint = null), listOf(reRecording, compilation, original))
        assertEquals("2014", noHint.fields[TagField.YEAR])
    }
}
