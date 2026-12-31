package com.ferlagod.musika.domain.model

import com.ferlagod.musika.domain.lyrics.LyricsMatcher
import com.ferlagod.musika.domain.stats.TrackPlayStats
import kotlinx.serialization.Serializable

/**
 * Reglas de una lista inteligente creada por el usuario. Se cumplen todas a la vez; las que quedan
 * sin rellenar no filtran. Se guardan en JSON: añadir campos con valor por defecto es compatible.
 */
@Serializable
data class SmartRules(
    /** Cualquiera de estos géneros. */
    val genres: List<String> = emptyList(),
    /** El artista contiene este texto (sin distinguir tildes ni mayúsculas). */
    val artist: String = "",
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val addedWithinDays: Int? = null,
    val minPlays: Int? = null,
    val maxPlays: Int? = null,
    /** Sin sonar en estos días (o nunca). */
    val notPlayedForDays: Int? = null,
    val onlyFavorites: Boolean = false,
    val onlyLossless: Boolean = false,
    val sort: SmartSort = SmartSort.TITLE,
    val limit: Int? = null,
) {
    fun apply(
        tracks: List<LocalTrack>,
        stats: Map<Long, TrackPlayStats>,
        likedIds: Set<Long>,
        nowEpochMs: Long,
    ): List<LocalTrack> {
        val wantedGenres = genres.mapTo(HashSet()) { it.trim().lowercase() }
        val wantedArtist = LyricsMatcher.normalize(artist)
        val addedSince = addedWithinDays?.let { nowEpochMs / 1000 - it * DAY_SEC }
        val silentSince = notPlayedForDays?.let { nowEpochMs - it * DAY_SEC * 1000 }
        val matching = tracks.filter { t ->
            val plays = stats[t.id]?.plays ?: 0
            (wantedGenres.isEmpty() || t.genre?.trim()?.lowercase() in wantedGenres) &&
                (yearFrom == null || (t.year ?: Int.MIN_VALUE) >= yearFrom) &&
                (yearTo == null || (t.year ?: Int.MAX_VALUE) <= yearTo) &&
                (addedSince == null || t.dateAddedEpochSec >= addedSince) &&
                (minPlays == null || plays >= minPlays) &&
                (maxPlays == null || plays <= maxPlays) &&
                (silentSince == null || (stats[t.id]?.lastPlayedAtEpochMs ?: 0L) < silentSince) &&
                (!onlyFavorites || t.id in likedIds) &&
                (!onlyLossless || SmartPlaylists.isLossless(t)) &&
                (wantedArtist.isEmpty() || wantedArtist in LyricsMatcher.normalize(t.artist))
        }
        val byTitle = compareBy<LocalTrack, String>(String.CASE_INSENSITIVE_ORDER) { it.title }
        val sorted = when (sort) {
            SmartSort.TITLE -> matching.sortedWith(byTitle)
            SmartSort.ARTIST -> matching.sortedWith(compareBy<LocalTrack, String>(String.CASE_INSENSITIVE_ORDER) { it.artist }.then(byTitle))
            SmartSort.NEWEST -> matching.sortedByDescending { it.dateAddedEpochSec }
            SmartSort.MOST_PLAYED -> matching.sortedWith(compareByDescending<LocalTrack> { stats[it.id]?.plays ?: 0 }.then(byTitle))
            SmartSort.LEAST_RECENT -> matching.sortedWith(compareBy<LocalTrack> { stats[it.id]?.lastPlayedAtEpochMs ?: 0L }.then(byTitle))
        }
        return if (limit == null) sorted else sorted.take(limit)
    }

    companion object {
        const val DAY_SEC = 24L * 60 * 60
    }
}

enum class SmartSort { TITLE, ARTIST, NEWEST, MOST_PLAYED, LEAST_RECENT }

/** Lista inteligente del usuario: se recalcula sola con la biblioteca y el historial. */
data class CustomSmartPlaylist(val id: Long, val name: String, val rules: SmartRules)
