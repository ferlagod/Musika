package com.ferlagod.musika.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

/** Búsqueda de artistas en MusicBrainz para obtener su MBID. Límite: 1 petición por segundo. */
interface MusicBrainzApi {
    @GET("ws/2/artist/?fmt=json")
    suspend fun searchArtist(@Query("query") query: String, @Query("limit") limit: Int = 5): MbArtistSearch

    companion object {
        const val BASE_URL = "https://musicbrainz.org/"
    }
}

@Serializable
data class MbArtistSearch(val artists: List<MbArtist> = emptyList())

@Serializable
data class MbArtist(val id: String, val name: String, val score: Int = 0)

/** Artistas similares calculados por ListenBrainz a partir de sesiones de escucha. Sin clave. */
interface ListenBrainzLabsApi {
    @GET("similar-artists/json")
    suspend fun similarArtists(
        @Query("artist_mbids") mbid: String,
        @Query("algorithm") algorithm: String = ALGORITHM,
    ): List<LbSimilarArtist>

    companion object {
        const val BASE_URL = "https://labs.api.listenbrainz.org/"
        const val ALGORITHM = "session_based_days_7500_session_300_contribution_5_threshold_10_limit_100_filter_True_skip_30"
    }
}

@Serializable
data class LbSimilarArtist(
    @SerialName("artist_mbid") val mbid: String? = null,
    val name: String,
    val score: Double = 0.0,
)
