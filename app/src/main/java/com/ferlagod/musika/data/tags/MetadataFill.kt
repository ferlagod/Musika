package com.ferlagod.musika.data.tags

import com.ferlagod.musika.data.discover.MusicMatching
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.MetadataSuggestion
import com.ferlagod.musika.domain.model.TagField
import com.ferlagod.musika.domain.model.TrackTags
import kotlin.math.abs

/**
 * Decide qué etiquetas vacías de una canción se pueden rellenar con lo encontrado en MusicBrainz,
 * sin intervención del usuario. Es conservador a propósito:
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
         * Le falta algo importante: el álbum o la carátula. Solo entonces se busca en MusicBrainz
         * (1 req/s); si se busca, se aprovecha para rellenar también año, género y nº de pista.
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
                    genre = v(TagField.GENRE),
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

    /** Valor útil o null si está vacío o es un marcador tipo «<unknown>». */
    fun clean(value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() && it.lowercase() !in placeholders }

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

    fun plan(current: Current, suggestions: List<MetadataSuggestion>): Plan {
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
            if (current.genre == null) candidates.firstNotNullOfOrNull { it.genre }?.let { put(TagField.GENRE, it) }
        }.filterValues { it.isNotBlank() }

        val cover = release?.takeIf { !current.hasArtwork && (it.releaseId != null || it.releaseGroupId != null) }
        return Plan(fields, cover)
    }

    /**
     * Índice local de géneros ya presentes en la biblioteca: permite heredar al instante (0 ms,
     * 0 peticiones de red) el género mayoritario del mismo álbum o del mismo artista.
     */
    class LocalGenreIndex(tracks: List<LocalTrack>) {
        private val byAlbum: Map<Long, String>
        private val byArtist: Map<String, String>

        init {
            val albumCounts = HashMap<Long, MutableMap<String, Int>>()
            val artistCounts = HashMap<String, MutableMap<String, Int>>()
            for (t in tracks) {
                val g = clean(t.genre) ?: continue
                if (clean(t.album) != null) {
                    val map = albumCounts.getOrPut(t.albumKey) { HashMap() }
                    map[g] = (map[g] ?: 0) + 1
                }
                val aKey = MusicMatching.artistKey(t.groupingArtist)
                if (aKey.isNotEmpty()) {
                    val map = artistCounts.getOrPut(aKey) { HashMap() }
                    map[g] = (map[g] ?: 0) + 1
                }
            }
            byAlbum = albumCounts.mapValues { (_, counts) -> counts.maxBy { it.value }.key }
            byArtist = artistCounts.mapValues { (_, counts) -> counts.maxBy { it.value }.key }
        }

        fun genreFor(albumKey: Long, artist: String): String? =
            byAlbum[albumKey] ?: MusicMatching.artistKey(artist).takeIf { it.isNotEmpty() }?.let { byArtist[it] }
    }

    private fun sameArtist(a: String, b: String): Boolean =
        a == b || (a.length >= 4 && b.length >= 4 && (a in b || b in a))

    private fun durationOk(local: Long?, remote: Long?): Boolean =
        local == null || remote == null || abs(local - remote) <= MAX_DURATION_DIFF_MS
}
