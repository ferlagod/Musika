package com.ferlagod.musika.data.remote

import com.ferlagod.musika.data.discover.MusicMatching
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Búsqueda ligera de artistas en la API pública de iTunes Search (sin clave).
 * Se usa únicamente para obtener el género musical principal por artista (1 petición por artista),
 * evitando sobrecargar MusicBrainz y acelerando el completado masivo.
 */
interface ItunesApi {
    @GET("search")
    suspend fun searchArtist(
        @Query("term") term: String,
        @Query("entity") entity: String = "musicArtist",
        @Query("limit") limit: Int = 5,
    ): ItunesSearchResponse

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

/** Extrae un género musical fiable para [artist] a partir de los resultados de iTunes. */
object ItunesGenreMapper {
    private val ignoredGenres = setOf(
        "music", "música", "musica", "unknown", "other", "misc", "desconocido", "otros",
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

/** Señal de límite temporal de iTunes (403/429): evita marcar artistas como sin género ni abortar como sin red. */
class ItunesRateLimitedException : Exception("iTunes Search rate limited")
