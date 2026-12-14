package com.ferlagod.musika.data.tags

import com.ferlagod.musika.data.discover.MusicMatching
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.MetadataSuggestion
import com.ferlagod.musika.domain.model.TagField
import com.ferlagod.musika.domain.model.TrackTags
import kotlin.math.abs

/**
 * Decide qué etiquetas vacías de una canción se pueden rellenar con lo encontrado en internet o en
 * la propia biblioteca local, sin intervención del usuario. Es conservador a propósito:
 * - Nunca cambia un campo que ya tiene valor: solo rellena huecos.
 * - Solo usa propuestas del mismo título, del mismo artista y de duración parecida.
 * - Los datos de un disco concreto (álbum, año, nº de pista, carátula) solo se toman de una edición
 *   cuyo nombre coincide con el álbum que ya tiene la canción, o de cualquiera si no tiene álbum.
 */
object MetadataFill {

    /** Campos que se intentan completar. */
    val FILLABLE = listOf(TagField.ALBUM, TagField.ALBUM_ARTIST, TagField.YEAR, TagField.GENRE, TagField.TRACK, TagField.DISC)

    /** Lo que se sabe de la canción antes de buscar. */
    data class Current(
        val title: String,
        val artist: String,
        val album: String?,
        val albumArtist: String?,
        val year: String?,
        val genre: String?,
        val track: String?,
        val disc: String?,
        val hasArtwork: Boolean,
        val durationMs: Long?,
    ) {
        /**
         * Le falta algo importante: el álbum o la carátula. Solo entonces se busca en internet por
         * disco/canción; si se busca, se aprovecha para rellenar también año, género y nº de pista.
         */
        val incomplete: Boolean
            get() = album == null || !hasArtwork

        /** Le falta el género musical (se puede completar rápido por artista sin pasar por MusicBrainz). */
        val needsGenre: Boolean
            get() = genre == null

        /** Sin título ni artista no hay forma fiable de identificarla. */
        val searchable: Boolean get() = title.isNotBlank() && artist.isNotBlank()

        /** Al menos tiene artista válido para buscar su género. */
        val artistSearchable: Boolean get() = artist.isNotBlank()

        companion object {
            fun of(tags: TrackTags, durationMs: Long?): Current {
                fun v(field: TagField) = tags.values[field]?.let(::clean)
                return Current(
                    title = v(TagField.TITLE).orEmpty(),
                    artist = v(TagField.ARTIST).orEmpty(),
                    album = v(TagField.ALBUM),
                    albumArtist = v(TagField.ALBUM_ARTIST),
                    year = v(TagField.YEAR)?.takeIf { y -> y.trim('0').isNotEmpty() },
                    genre = cleanGenre(tags.values[TagField.GENRE]),
                    track = v(TagField.TRACK)?.takeIf { t -> t.trim('0', '/').isNotEmpty() },
                    disc = v(TagField.DISC),
                    hasArtwork = tags.hasArtwork,
                    durationMs = durationMs?.takeIf { it > 0 },
                )
            }
        }
    }

    /** Qué escribir: campos a rellenar y la edición de la que bajar la carátula (si falta). */
    data class Plan(val fields: Map<TagField, String>, val coverFrom: MetadataSuggestion?) {
        val isEmpty: Boolean get() = fields.isEmpty() && coverFrom == null
    }

    private const val MIN_SCORE = 85
    private const val MAX_DURATION_DIFF_MS = 10_000L
    private val placeholders = setOf("<unknown>", "unknown", "desconocido", "artista desconocido", "álbum desconocido", "album desconocido")
    private val genrePlaceholders = placeholders + setOf(
        "other", "otros", "none", "ninguno", "genre", "género", "genero", "music", "música", "musica",
        "misc", "sin género", "sin genero", "n/a", "-",
    )
    private val id3NumericGenre = Regex("""^\(?\d{1,3}\)?$""")

    /** Valor útil o null si está vacío o es un marcador tipo «<unknown>». */
    fun clean(value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() && it.lowercase() !in placeholders }

    /** Género útil o null si es vacío, genérico («Other», «Music», «None») o un código ID3v1 «(17)». */
    fun cleanGenre(value: String?): String? {
        val trimmed = value?.trim() ?: return null
        if (trimmed.isEmpty()) return null
        if (trimmed.lowercase() in genrePlaceholders) return null
        if (id3NumericGenre.matches(trimmed)) return null
        return trimmed
    }

    /** Propuestas que son, con bastante seguridad, la misma grabación. */
    fun matching(current: Current, suggestions: List<MetadataSuggestion>): List<MetadataSuggestion> {
        val title = MusicMatching.baseTitle(current.title)
        val artist = MusicMatching.artistKey(current.artist)
        if (title.isEmpty() || artist.isEmpty()) return emptyList()
        return suggestions.filter { s ->
            s.score >= MIN_SCORE &&
                MusicMatching.baseTitle(s.title) == title &&
                sameArtist(artist, MusicMatching.artistKey(s.artist)) &&
                durationOk(current.durationMs, s.durationMs)
        }
    }

    fun plan(
        current: Current,
        suggestions: List<MetadataSuggestion>,
        existingGenres: Map<String, String> = emptyMap(),
    ): Plan {
        val candidates = matching(current, suggestions)
        if (candidates.isEmpty()) return Plan(emptyMap(), null)

        // Edición de la que tomar los datos de disco
        val release = if (current.album != null) {
            val wanted = MusicMatching.baseTitle(current.album)
            candidates.firstOrNull { s -> s.album != null && MusicMatching.baseTitle(s.album) == wanted }
        } else {
            candidates.firstOrNull { it.album != null }
        }

        val fields = buildMap {
            if (release != null) {
                if (current.album == null) {
                    release.album?.let { put(TagField.ALBUM, it) }
                    if (current.albumArtist == null) release.albumArtist?.let { put(TagField.ALBUM_ARTIST, it) }
                }
                if (current.year == null) release.year?.let { put(TagField.YEAR, it) }
                if (current.track == null) release.trackNumber?.let { put(TagField.TRACK, it.toString()) }
                if (current.disc == null) release.discNumber?.let { put(TagField.DISC, it.toString()) }
            }
            // El género es de la grabación, no de una edición concreta
            if (current.genre == null) {
                candidates.firstNotNullOfOrNull { it.genre }
                    ?.let { GenreNormalizer.normalize(it, existingGenres) }
                    ?.let { put(TagField.GENRE, it) }
            }
        }.filterValues { it.isNotBlank() }

        val cover = release?.takeIf { !current.hasArtwork && it.hasCoverSource }
        return Plan(fields, cover)
    }

    /**
     * Normaliza nombres de género para evitar fragmentar la pestaña Géneros con variantes
     * («Hard Rock» vs «Hard rock», «Rock y Alternativo» → «Rock»). Si coincide con un género que
     * ya existe en la biblioteca del usuario, respeta exactamente su grafía.
     */
    object GenreNormalizer {
        private val aliases = mapOf(
            "rock y alternativo" to "Rock",
            "alternative and rock" to "Rock",
            "alternativa" to "Alternative",
            "hip hop rap" to "Hip-Hop",
            "hip hop" to "Hip-Hop",
            "rap" to "Hip-Hop",
            "r and b soul" to "R&B",
            "r and b" to "R&B",
            "rnb" to "R&B",
            "electronica" to "Electronic",
            "clasica" to "Classical",
            "pop latino" to "Latin Pop",
            "urbano latino" to "Latin Urban",
            "musica latina" to "Latin",
            "banda sonora" to "Soundtrack",
            "cantautor" to "Singer-Songwriter",
            "singer songwriter" to "Singer-Songwriter",
            "k pop" to "K-Pop",
            "j pop" to "J-Pop",
            "j rock" to "J-Rock",
            "lo fi" to "Lo-Fi",
            "edm" to "EDM",
            "dnb" to "Drum & Bass",
            "drum and bass" to "Drum & Bass",
        )

        private val preservedWords = mapOf(
            "r&b" to "R&B",
            "edm" to "EDM",
            "k-pop" to "K-Pop",
            "j-pop" to "J-Pop",
            "j-rock" to "J-Rock",
            "lo-fi" to "Lo-Fi",
            "hip-hop" to "Hip-Hop",
            "post-rock" to "Post-Rock",
            "post-punk" to "Post-Punk",
            "synth-pop" to "Synth-Pop",
            "nu-metal" to "Nu-Metal",
            "alt-rock" to "Alt-Rock",
            "bso" to "BSO",
            "ost" to "OST",
        )

        fun normalize(raw: String?, existingGenres: Map<String, String> = emptyMap()): String? {
            val cleaned = cleanGenre(raw) ?: return null
            val rawKey = MusicMatching.normalize(cleaned)
            // 1. Si coincide tal cual con un género ya presente en la biblioteca del usuario, usamos el suyo
            existingGenres[rawKey]?.let { return it }
            // 2. Simplificamos alias conocidos (p. ej. "Rock y Alternativo" → "Rock") y volvemos a comprobar la biblioteca
            val aliased = aliases[rawKey] ?: cleaned
            val aliasedKey = MusicMatching.normalize(aliased)
            existingGenres[aliasedKey]?.let { return it }
            if (aliased != cleaned) return aliased
            // 3. Si es nuevo y viene todo en minúsculas (típico de MusicBrainz: "hard rock"), capitalizamos limpiamente
            return if (cleaned == cleaned.lowercase()) titleCase(cleaned) else cleaned
        }

        private fun titleCase(text: String): String =
            text.split(' ').filter { it.isNotEmpty() }.joinToString(" ") { word ->
                preservedWords[word.lowercase()] ?: word.replaceFirstChar { it.uppercase() }
            }
    }

    /**
     * Índice local de metadatos ya presentes en la biblioteca: permite heredar en 0 ms (sin red)
     * género mayoritario por álbum/artista, año del álbum, grafías de géneros existentes y pistas
     * compañeras de disco de las que copiar carátula.
     */
    class LocalLibraryIndex(tracks: List<LocalTrack>) {
        private val genreByAlbum: Map<Long, String>
        private val genreByArtist: Map<String, String>
        private val yearByAlbum: Map<Long, String>
        private val tracksByAlbum: Map<Long, List<LocalTrack>>
        /** Clave normalizada → grafía más frecuente en la biblioteca (para evitar duplicados de mayúsculas). */
        val existingGenres: Map<String, String>

        init {
            val albumGenres = HashMap<Long, MutableMap<String, Int>>()
            val artistGenres = HashMap<String, MutableMap<String, Int>>()
            val albumYears = HashMap<Long, MutableMap<String, Int>>()
            val genreSpellings = HashMap<String, MutableMap<String, Int>>()
            val byAlbum = HashMap<Long, MutableList<LocalTrack>>()

            for (t in tracks) {
                val hasAlbum = clean(t.album) != null
                if (hasAlbum) {
                    byAlbum.getOrPut(t.albumKey) { ArrayList() }.add(t)
                    val y = t.year?.takeIf { it in 1900..2100 }?.toString()
                    if (y != null) {
                        val map = albumYears.getOrPut(t.albumKey) { HashMap() }
                        map[y] = (map[y] ?: 0) + 1
                    }
                }
                val g = cleanGenre(t.genre) ?: continue
                val gKey = MusicMatching.normalize(g)
                if (gKey.isNotEmpty()) {
                    val spellings = genreSpellings.getOrPut(gKey) { HashMap() }
                    spellings[g] = (spellings[g] ?: 0) + 1
                }
                if (hasAlbum) {
                    val map = albumGenres.getOrPut(t.albumKey) { HashMap() }
                    map[g] = (map[g] ?: 0) + 1
                }
                val aKey = MusicMatching.artistKey(t.groupingArtist)
                if (aKey.isNotEmpty()) {
                    val map = artistGenres.getOrPut(aKey) { HashMap() }
                    map[g] = (map[g] ?: 0) + 1
                }
            }

            existingGenres = genreSpellings.mapValues { (_, counts) -> counts.maxBy { it.value }.key }
            genreByAlbum = albumGenres.mapValues { (_, counts) ->
                val winner = counts.maxBy { it.value }.key
                existingGenres[MusicMatching.normalize(winner)] ?: winner
            }
            genreByArtist = artistGenres.mapValues { (_, counts) ->
                val winner = counts.maxBy { it.value }.key
                existingGenres[MusicMatching.normalize(winner)] ?: winner
            }
            yearByAlbum = albumYears.mapValues { (_, counts) -> counts.maxBy { it.value }.key }
            tracksByAlbum = byAlbum
        }

        fun genreFor(albumKey: Long, artist: String): String? =
            genreByAlbum[albumKey] ?: MusicMatching.artistKey(artist).takeIf { it.isNotEmpty() }?.let { genreByArtist[it] }

        fun yearFor(albumKey: Long): String? = yearByAlbum[albumKey]

        /** Hasta [limit] pistas compañeras del mismo álbum para intentar copiar su carátula local. */
        fun albumPeers(albumKey: Long, excludeTrackId: Long, limit: Int = 3): List<LocalTrack> =
            tracksByAlbum[albumKey].orEmpty().asSequence().filter { it.id != excludeTrackId }.take(limit).toList()
    }

    private fun sameArtist(a: String, b: String): Boolean =
        a == b || (a.length >= 4 && b.length >= 4 && (a in b || b in a))

    private fun durationOk(local: Long?, remote: Long?): Boolean =
        local == null || remote == null || abs(local - remote) <= MAX_DURATION_DIFF_MS
}
