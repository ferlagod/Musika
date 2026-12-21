package com.ferlagod.musika.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

/** Búsqueda de artistas en MusicBrainz para obtener su MBID. Límite: 1 petición por segundo. */
interface MusicBrainzApi {
    @GET("ws/2/artist/?fmt=json")
    suspend fun searchArtist(@Query("query") query: String, @Query("limit") limit: Int = 5): MbArtistSearch

    /** Discos (grupos de ediciones) en sintaxis Lucene: `(artist:"A" OR artist:"B") AND firstreleasedate:[...]`. */
    @GET("ws/2/release-group/?fmt=json")
    suspend fun searchReleaseGroups(@Query("query") query: String, @Query("limit") limit: Int = 100): MbReleaseGroupSearch

    companion object {
        const val BASE_URL = "https://musicbrainz.org/"
    }
}

@Serializable
data class MbArtistSearch(val artists: List<MbArtist> = emptyList())

@Serializable
data class MbArtist(val id: String, val name: String, val score: Int = 0)

@Serializable
data class MbReleaseGroupSearch(@SerialName("release-groups") val releaseGroups: List<MbReleaseGroupHit> = emptyList())

@Serializable
data class MbReleaseGroupHit(
    val id: String,
    val title: String,
    @SerialName("primary-type") val primaryType: String? = null,
    @SerialName("secondary-types") val secondaryTypes: List<String> = emptyList(),
    /** `AAAA`, `AAAA-MM` o `AAAA-MM-DD`. */
    @SerialName("first-release-date") val firstReleaseDate: String? = null,
    @SerialName("artist-credit") val artistCredit: List<MbArtistCredit> = emptyList(),
)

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

/** Búsqueda de grabaciones (canciones) en MusicBrainz para completar etiquetas. */
interface MusicBrainzRecordingsApi {
    /** [query] en sintaxis Lucene: `recording:"Título" AND artist:"Artista"`. */
    @GET("ws/2/recording/?fmt=json")
    suspend fun searchRecordings(@Query("query") query: String, @Query("limit") limit: Int = 15): MbRecordingSearch
}

@Serializable
data class MbRecordingSearch(val recordings: List<MbRecording> = emptyList())

@Serializable
data class MbRecording(
    val id: String,
    val title: String,
    val score: Int = 0,
    /** Milisegundos. */
    val length: Long? = null,
    @SerialName("artist-credit") val artistCredit: List<MbArtistCredit> = emptyList(),
    val releases: List<MbRelease> = emptyList(),
    @SerialName("first-release-date") val firstReleaseDate: String? = null,
    val tags: List<MbTag> = emptyList(),
)

@Serializable
data class MbArtistCredit(val name: String, val joinphrase: String = "", val artist: MbArtistRef? = null)

@Serializable
data class MbArtistRef(val id: String = "", val name: String = "")

@Serializable
data class MbRelease(
    val id: String,
    val title: String,
    val date: String? = null,
    val status: String? = null,
    @SerialName("artist-credit") val artistCredit: List<MbArtistCredit> = emptyList(),
    @SerialName("release-group") val releaseGroup: MbReleaseGroup? = null,
    val media: List<MbMedium> = emptyList(),
    @SerialName("track-count") val trackCount: Int? = null,
)

@Serializable
data class MbReleaseGroup(
    val id: String = "",
    @SerialName("primary-type") val primaryType: String? = null,
    @SerialName("secondary-types") val secondaryTypes: List<String> = emptyList(),
)

@Serializable
data class MbMedium(
    val position: Int? = null,
    val track: List<MbMediumTrack> = emptyList(),
    @SerialName("track-count") val trackCount: Int? = null,
)

@Serializable
data class MbMediumTrack(val number: String? = null, val position: Int? = null)

@Serializable
data class MbTag(val name: String, val count: Int = 0)
