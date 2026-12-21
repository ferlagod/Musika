package com.ferlagod.musika.data.discover

import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.stats.TrackPlayStats
import kotlin.math.ln
import kotlin.math.pow
import kotlin.random.Random

/**
 * «Redescubre»: primero las canciones que escuchabas mucho (o que marcaste con «Me gusta») y llevan
 * meses sin sonar; el resto, canciones de la biblioteca que apenas han sonado. El orden cambia cada
 * día ([random] con semilla del día) pero no en cada recomposición.
 */
object Rediscover {

    const val FORGOTTEN_AFTER_MS = 60L * 24 * 60 * 60 * 1000
    private const val MIN_PLAYS = 3
    /** Hasta tres cuartas partes de la sección son «olvidadas»; el resto, sorpresa. */
    private const val FORGOTTEN_SHARE = 0.75

    fun pick(
        tracks: List<LocalTrack>,
        stats: Map<Long, TrackPlayStats>,
        likedIds: Set<Long>,
        recentIds: Set<Long>,
        now: Long,
        random: Random,
        n: Int,
    ): List<LocalTrack> {
        val candidates = tracks.filter { it.id !in recentIds }
        val forgotten = candidates.mapNotNull { t ->
            val s = stats[t.id]
            val plays = s?.plays ?: 0
            val last = s?.lastPlayedAtEpochMs
            val stale = last == null || now - last >= FORGOTTEN_AFTER_MS
            val loved = plays >= MIN_PLAYS || t.id in likedIds
            // Una favorita sin escuchas registradas también cuenta: puede venir de antes del historial
            if (!stale || !loved) return@mapNotNull null
            t to (ln(1.0 + plays) + if (t.id in likedIds) 1.0 else 0.0)
        }
        // Sorteo ponderado sin reemplazo: más papeletas cuanto más la escuchabas
        val chosen = forgotten
            .map { (t, w) -> t to random.nextDouble().pow(1.0 / w.coerceAtLeast(0.01)) }
            .sortedByDescending { it.second }
            .take((n * FORGOTTEN_SHARE).toInt().coerceAtLeast(1))
            .map { it.first }
        val taken = chosen.mapTo(HashSet()) { it.id }
        val rest = candidates.filter { it.id !in taken && (stats[it.id]?.plays ?: 0) <= 1 }
            .ifEmpty { candidates.filter { it.id !in taken } }
            .shuffled(random)
            .take(n - chosen.size)
        return (chosen + rest).shuffled(random)
    }
}
