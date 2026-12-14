package com.ferlagod.musika.data.remote

import com.ferlagod.musika.data.discover.MusicMatching
import com.ferlagod.musika.domain.model.MetadataSuggestion
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Búsqueda ligera en la API pública de iTunes Search (sin clave).
 * - `searchArtist`: género musical principal por artista (1 petición por artista).
 * - `searchSongs`: respaldo rápido para carátulas HD (600×600), álbum, año y pistas cuando
 *   MusicBrainz o Cover Art Archive no encuentran coincidencia.
 */
interface ItunesApi {
    @GET("search")
    suspend fun searchArtist(
        @Query("term") term: String,
        @Query("entity") entity: String = "musicArtist",
        @Query("limit") limit: Int = 5,
    ): ItunesSearchResponse

    @GET("search")
    suspend fun searchSongs(
        @Query("term") term: String,
        @Query("entity") entity: String = "song",
        @Query("limit") limit: Int = 10,
    ): ItunesSongSearchResponse

    companion object {
        const val BASE_URL = "https://itunes.apple.com/"
    }
}

@Serializable
data class ItunesSearchResponse(
    val results: List<ItunesArtist> = emptyList(),
)

@Serializable
data class ItunesArtist(
    val artistName: String = "",
    val primaryGenreName: String? = null,
)

@Serializable
data class ItunesSongSearchResponse(
    val results: List<ItunesSong> = emptyList(),
)

@Serializable
data class ItunesSong(
    val trackId: Long = 0L,
    val trackName: String = "",
    val artistName: String = "",
    val collectionName: String? = null,
    val releaseDate: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val discCount: Int? = null,
    val primaryGenreName: String? = null,
    val trackTimeMillis: Long? = null,
    val artworkUrl100: String? = null,
)

/** Extrae un género musical fiable para [artist] a partir de los resultados de iTunes. */
object ItunesGenreMapper {
    private val ignoredGenres = setOf(
        "music", "música", "musica", "unknown", "other", "misc", "desconocido", "otros", "none", "genre",
    )

    fun pickGenre(artist: String, results: List<ItunesArtist>): String? {
        val exactKey = MusicMatching.artistKey(artist)
        if (exactKey.isEmpty()) return null
        val looseKey = MusicMatching.looseArtistKey(artist)

        val exact = results.firstNotNullOfOrNull { item ->
            if (MusicMatching.artistKey(item.artistName) == exactKey) cleanGenre(item.primaryGenreName) else null
        }
        if (exact != null) return exact

        if (looseKey.length < 3) return null
        return results.firstNotNullOfOrNull { item ->
            if (MusicMatching.looseArtistKey(item.artistName) == looseKey) cleanGenre(item.primaryGenreName) else null
        }
    }

    fun cleanGenre(raw: String?): String? = raw
        ?.trim()
        ?.takeIf { it.isNotEmpty() && it.lowercase() !in ignoredGenres }
}

/** Convierte canciones de iTunes Search en propuestas compatibles con [MetadataSuggestion]. */
object ItunesSongMapper {
    private val artworkSizeRegex = Regex("""/\d+x\d+bb\.""")

    fun hiResArtwork(url: String?): String? {
        val clean = url?.trim()?.takeIf { it.startsWith("http") } ?: return null
        return artworkSizeRegex.replace(clean, "/600x600bb.")
    }

    fun suggestions(results: List<ItunesSong>, limit: Int = 10): List<MetadataSuggestion> =
        results
            .filter { it.trackName.isNotBlank() && it.artistName.isNotBlank() }
            .map { s ->
                MetadataSuggestion(
                    recordingId = "itunes-${s.trackId}",
                    releaseId = null,
                    releaseGroupId = null,
                    title = s.trackName.trim(),
                    artist = s.artistName.trim(),
                    album = s.collectionName?.trim()?.takeIf { it.isNotEmpty() },
                    albumArtist = s.artistName.trim(),
                    year = MusicBrainzMapping.year(s.releaseDate),
                    trackNumber = s.trackNumber?.takeIf { it > 0 },
                    discNumber = s.discNumber?.takeIf { (s.discCount ?: 1) > 1 || it > 1 },
                    genre = ItunesGenreMapper.cleanGenre(s.primaryGenreName),
                    durationMs = s.trackTimeMillis?.takeIf { it > 0 },
                    score = 95,
                    coverUrl = hiResArtwork(s.artworkUrl100),
                )
            }
            .distinctBy { listOf(it.title, it.artist, it.album, it.year, it.trackNumber) }
            .take(limit)

    /** URL de portada HD 600×600 para un álbum concreto del artista dado. */
    fun albumCoverUrl(artist: String, album: String, results: List<ItunesSong>): String? {
        val wantedAlbum = MusicMatching.baseTitle(album)
        val wantedArtist = MusicMatching.artistKey(artist)
        val wantedLoose = MusicMatching.looseArtistKey(artist)
        if (wantedAlbum.isEmpty() || wantedArtist.isEmpty()) return null
        return results.firstNotNullOfOrNull { s ->
            val albumMatch = s.collectionName?.let { MusicMatching.baseTitle(it) == wantedAlbum } == true
            val artistKey = MusicMatching.artistKey(s.artistName)
            val artistMatch = artistKey == wantedArtist ||
                (wantedLoose.length >= 3 && MusicMatching.looseArtistKey(s.artistName) == wantedLoose) ||
                (wantedArtist.length >= 4 && artistKey.length >= 4 && (wantedArtist in artistKey || artistKey in wantedArtist))
            if (albumMatch && artistMatch) hiResArtwork(s.artworkUrl100) else null
        }
    }
}

/** Señal de límite temporal de iTunes (403/429): evita marcar artistas como sin género ni abortar como sin red. */
class ItunesRateLimitedException : Exception("iTunes Search rate limited")
