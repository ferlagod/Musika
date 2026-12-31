package com.ferlagod.musika.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** API pública de Deezer, sin clave. Los errores (p. ej. ir demasiado rápido) llegan con código 200 y [DzError]. */
interface DeezerApi {
    @GET("search/artist")
    suspend fun searchArtist(@Query("q") name: String, @Query("limit") limit: Int = 10): DzList<DzArtist>

    @GET("artist/{id}/related")
    suspend fun related(@Path("id") id: String, @Query("limit") limit: Int = 30): DzList<DzArtist>

    /** No vienen ordenados por fecha: hay que pedirlos todos. */
    @GET("artist/{id}/albums")
    suspend fun albums(@Path("id") id: String, @Query("limit") limit: Int = 200): DzList<DzAlbum>

    companion object {
        const val BASE_URL = "https://api.deezer.com/"
    }
}

@Serializable
data class DzList<T>(val data: List<T> = emptyList(), val error: DzError? = null)

@Serializable
data class DzError(val code: Int = 0, val message: String = "")

@Serializable
data class DzArtist(val id: Long, val name: String, @SerialName("nb_fan") val fans: Long = 0)

@Serializable
data class DzAlbum(
    val id: Long,
    val title: String,
    @SerialName("release_date") val releaseDate: String? = null,
    /** `album`, `ep`, `single` o `compile`. */
    @SerialName("record_type") val recordType: String? = null,
    @SerialName("cover_big") val cover: String? = null,
)
