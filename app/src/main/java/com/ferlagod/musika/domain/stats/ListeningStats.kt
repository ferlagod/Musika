package com.ferlagod.musika.domain.stats

import com.ferlagod.musika.domain.model.LocalTrack
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Una escucha registrada en el historial. */
data class PlayEvent(val trackId: Long, val playedAtEpochMs: Long, val listenedMs: Long)

/** Escuchas de siempre de una pista y cuándo sonó por última vez. */
data class TrackPlayStats(val plays: Int, val lastPlayedAtEpochMs: Long)

/** Una canción saltada a los pocos segundos de empezar. */
data class SkipEvent(val trackId: Long, val skippedAtEpochMs: Long)

/** Periodo del resumen. Las semanas empiezan en lunes, como en el calendario español. */
enum class StatsPeriod {
    WEEK, MONTH, YEAR, ALL;

    /** Primer milisegundo del periodo que contiene [nowEpochMs] en la zona [zone] (0 = desde siempre). */
    fun startEpochMs(nowEpochMs: Long, zone: ZoneId): Long {
        val today = Instant.ofEpochMilli(nowEpochMs).atZone(zone).toLocalDate()
        val start: LocalDate = when (this) {
            WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            MONTH -> today.withDayOfMonth(1)
            YEAR -> today.withDayOfYear(1)
            ALL -> return 0L
        }
        return start.atStartOfDay(zone).toInstant().toEpochMilli()
    }
}

data class TrackStat(val track: LocalTrack, val plays: Int, val listenedMs: Long)
data class ArtistStat(val name: String, val plays: Int, val listenedMs: Long)
/** Canciones de un artista marcadas con «Me gusta». */
data class LikedArtistStat(val name: String, val likedTracks: Int)
data class AlbumStat(val albumKey: Long, val album: String, val artist: String, val coverTrack: LocalTrack, val plays: Int, val listenedMs: Long = 0)
/** Parte de las escuchas (0..1) de un género. [name] null = sin género en las etiquetas. */
data class GenreStat(val name: String?, val plays: Int, val share: Float)

data class ListeningSummary(
    val totalListenedMs: Long,
    val plays: Int,
    val distinctTracks: Int,
    val topTracks: List<TrackStat>,
    val topArtists: List<ArtistStat>,
    val topAlbums: List<AlbumStat>,
    val genres: List<GenreStat>,
    /** Artistas con más canciones en Favoritas. No depende del periodo: cuenta las favoritas actuales. */
    val topLikedArtists: List<LikedArtistStat> = emptyList(),
) {
    val isEmpty: Boolean get() = plays == 0

    companion object {
        val Empty = ListeningSummary(0, 0, 0, emptyList(), emptyList(), emptyList(), emptyList())
    }
}

/**
 * Calcula el resumen de escucha a partir del historial. Las escuchas de pistas que ya no están en
 * el teléfono cuentan en el tiempo total y en el número de reproducciones, pero no en los rankings
 * (no hay título ni carátula que mostrar).
 */
object ListeningStats {
    fun compute(
        events: List<PlayEvent>,
        tracksById: Map<Long, LocalTrack>,
        topCount: Int = 5,
        maxGenres: Int = 6,
        /** Ordena por tiempo escuchado en vez de por número de escuchas. */
        byTime: Boolean = false,
    ): ListeningSummary {
        if (events.isEmpty()) return ListeningSummary.Empty
        val known = events.filter { it.trackId in tracksById }
        fun <T> ranking(plays: (T) -> Int, time: (T) -> Long): Comparator<T> =
            if (byTime) compareByDescending<T> { time(it) }.thenByDescending { plays(it) }
            else compareByDescending<T> { plays(it) }.thenByDescending { time(it) }

        // Empates: más tiempo escuchado y después el nombre, para un orden estable
        val perTrack = known.groupBy { it.trackId }.map { (id, list) ->
            TrackStat(tracksById.getValue(id), list.size, list.sumOf { it.listenedMs })
        }
        val topTracks = perTrack
            .sortedWith(ranking<TrackStat>({ it.plays }, { it.listenedMs }).thenBy { it.track.title.lowercase() })
            .take(topCount)

        // Una colaboración cuenta para cada artista; se agrupan sin distinguir mayúsculas
        val artistPlays = HashMap<String, Pair<String, LongArray>>()
        for (e in known) {
            for (name in tracksById.getValue(e.trackId).artistNames) {
                val entry = artistPlays.getOrPut(name.lowercase()) { name to LongArray(2) }
                entry.second[0]++
                entry.second[1] += e.listenedMs
            }
        }
        val topArtists = artistPlays.values
            .map { (name, acc) -> ArtistStat(name, acc[0].toInt(), acc[1]) }
            .sortedWith(ranking<ArtistStat>({ it.plays }, { it.listenedMs }).thenBy { it.name.lowercase() })
            .take(topCount)

        val topAlbums = known.groupBy { tracksById.getValue(it.trackId).albumKey }
            .map { (key, list) ->
                val first = tracksById.getValue(list.first().trackId)
                AlbumStat(key, first.album, first.groupingArtist, first, list.size, list.sumOf { it.listenedMs })
            }
            .sortedWith(ranking<AlbumStat>({ it.plays }, { it.listenedMs }).thenBy { it.album.lowercase() })
            .take(topCount)

        val byGenre = known.groupingBy { tracksById.getValue(it.trackId).genre?.trim()?.takeIf { g -> g.isNotEmpty() } }.eachCount()
        val genreTotal = byGenre.values.sum().coerceAtLeast(1)
        val sortedGenres = byGenre.entries.sortedWith(compareByDescending<Map.Entry<String?, Int>> { it.value }.thenBy { it.key ?: "￿" })
        val genres = sortedGenres.take(maxGenres).map { GenreStat(it.key, it.value, it.value.toFloat() / genreTotal) }

        return ListeningSummary(
            totalListenedMs = events.sumOf { it.listenedMs },
            plays = events.size,
            distinctTracks = events.map { it.trackId }.distinct().size,
            topTracks = topTracks,
            topArtists = topArtists,
            topAlbums = topAlbums,
            genres = genres,
        )
    }

    /** Artistas con más canciones en [favorites]. Como en las escuchas, una colaboración cuenta para cada artista. */
    fun topLikedArtists(favorites: List<LocalTrack>, topCount: Int = 5): List<LikedArtistStat> =
        favorites
            .flatMap { t -> t.artistNames.distinctBy { it.lowercase() } }
            .groupBy { it.lowercase() }
            .map { (_, names) -> LikedArtistStat(names.first(), names.size) }
            .sortedWith(compareByDescending<LikedArtistStat> { it.likedTracks }.thenBy { it.name.lowercase() })
            .take(topCount)
}
