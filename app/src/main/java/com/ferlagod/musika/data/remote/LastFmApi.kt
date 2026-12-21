package com.ferlagod.musika.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

/** API pública de Last.fm (https://www.last.fm/api). Requiere una clave personal gratuita. */
interface LastFmApi {
    @GET("2.0/?method=artist.getsimilar&format=json&autocorrect=1")
    suspend fun similarArtists(
        @Query("artist") artist: String,
        @Query("api_key") apiKey: String,
        @Query("limit") limit: Int = 30,
    ): LfSimilarResponse

    @GET("2.0/?method=artist.gettoptracks&format=json&autocorrect=1")
    suspend fun topTracks(
        @Query("artist") artist: String,
        @Query("api_key") apiKey: String,
        @Query("limit") limit: Int = 25,
    ): LfTopTracksResponse

    /** Artistas más escuchados con una etiqueta (género) en Last.fm. */
    @GET("2.0/?method=tag.gettopartists&format=json")
    suspend fun tagTopArtists(
        @Query("tag") tag: String,
        @Query("api_key") apiKey: String,
        @Query("limit") limit: Int = 50,
    ): LfTagTopArtistsResponse

    companion object {
        const val BASE_URL = "https://ws.audioscrobbler.com/"
    }
}

@Serializable
data class LfTagTopArtistsResponse(
    @SerialName("topartists") val topArtists: LfArtistList? = null,
    val error: Int? = null,
    val message: String? = null,
)

@Serializable
data class LfSimilarResponse(
    @SerialName("similarartists") val similar: LfArtistList? = null,
    val error: Int? = null,
    val message: String? = null,
)

@Serializable
data class LfArtistList(val artist: List<LfArtist> = emptyList())

@Serializable
data class LfArtist(val name: String, val mbid: String? = null, val match: String? = null)

@Serializable
data class LfTopTracksResponse(
    @SerialName("toptracks") val topTracks: LfTrackList? = null,
    val error: Int? = null,
    val message: String? = null,
)

@Serializable
data class LfTrackList(val track: List<LfTrack> = emptyList())

@Serializable
data class LfTrack(val name: String, val artist: LfTrackArtist? = null, val playcount: String? = null)

@Serializable
data class LfTrackArtist(val name: String)

/** Error devuelto por Last.fm dentro de una respuesta 200 o 4xx. */
class LastFmException(val code: Int, message: String?) : Exception(message ?: "Last.fm error $code") {
    val isInvalidKey: Boolean get() = code == 10 || code == 26
}
