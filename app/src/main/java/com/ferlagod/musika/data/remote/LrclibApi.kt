package com.ferlagod.musika.data.remote

import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * LRCLIB (https://lrclib.net): base de datos abierta de letras, sincronizadas y planas. Sin clave;
 * solo pide un User-Agent que identifique la app (lo pone el cliente de metadatos).
 */
interface LrclibApi {
    /** Coincidencia exacta por firma (título, artista, álbum y duración en segundos). 404 si no existe. */
    @GET("api/get")
    suspend fun get(
        @Query("track_name") track: String,
        @Query("artist_name") artist: String,
        @Query("album_name") album: String?,
        @Query("duration") durationSec: Long?,
    ): LrclibTrack

    /** Búsqueda libre: por texto ([query]) o por campos. Devuelve como mucho 20 resultados. */
    @GET("api/search")
    suspend fun search(
        @Query("q") query: String? = null,
        @Query("track_name") track: String? = null,
        @Query("artist_name") artist: String? = null,
    ): List<LrclibTrack>

    companion object {
        const val BASE_URL = "https://lrclib.net/"
    }
}

@Serializable
data class LrclibTrack(
    val id: Long = 0,
    val trackName: String = "",
    val artistName: String = "",
    val albumName: String? = null,
    /** Segundos (puede traer decimales). */
    val duration: Double? = null,
    val instrumental: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
)

fun LrclibTrack.toCandidate() = com.ferlagod.musika.domain.lyrics.LyricsCandidate(
    id = id,
    title = trackName,
    artist = artistName,
    album = albumName?.takeIf { it.isNotBlank() },
    durationMs = duration?.takeIf { it > 0 }?.let { (it * 1000).toLong() },
    synced = syncedLyrics?.takeIf { it.isNotBlank() },
    plain = plainLyrics?.takeIf { it.isNotBlank() },
    instrumental = instrumental,
)
