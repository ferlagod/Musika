package com.ferlagod.musika.data.playback

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Recuerda la posición individual de pistas largas (sesiones DJ, conciertos, audiolibros de ≥ 20 min)
 * independientemente de la cola en la que se reproduzcan.
 */
@Singleton
class LongTrackPositions @Inject constructor(
    private val store: DataStore<Preferences>,
) {
    suspend fun get(trackId: Long): Long? = decode(store.data.first()[KEY])[trackId]

    suspend fun save(trackId: Long, positionMs: Long, durationMs: Long) {
        if (!isLongTrack(durationMs)) return
        val keep = shouldRemember(positionMs, durationMs)
        store.edit { p ->
            val map = decode(p[KEY]).toMutableMap()
            if (keep) {
                map.remove(trackId)
                map[trackId] = positionMs
                while (map.size > MAX_ENTRIES) {
                    map.keys.firstOrNull()?.let(map::remove)
                }
            } else {
                map.remove(trackId)
            }
            p[KEY] = Json.encodeToString(map)
        }
    }

    /** Cambia los ids de las pistas que se han vuelto a enlazar (ver `TrackIdentity`). */
    suspend fun relink(changes: Map<Long, Long>) {
        store.edit { p ->
            val map = decode(p[KEY])
            if (map.keys.any { it in changes }) p[KEY] = Json.encodeToString(map.mapKeys { (id, _) -> changes[id] ?: id })
        }
    }

    companion object {
        /** A partir de 20 minutos una pista se trata como sesión larga / audiolibro. */
        const val MIN_DURATION_MS = 20L * 60_000L
        const val JUMP_MS = 15_000L
        private const val START_MARGIN_MS = 10_000L
        private const val END_MARGIN_MS = 15_000L
        private const val MAX_ENTRIES = 100
        private val KEY = stringPreferencesKey("long_track_positions_json")

        fun isLongTrack(durationMs: Long): Boolean = durationMs >= MIN_DURATION_MS

        fun shouldRemember(positionMs: Long, durationMs: Long): Boolean =
            isLongTrack(durationMs) && positionMs >= START_MARGIN_MS && positionMs <= durationMs - END_MARGIN_MS

        internal fun decode(raw: String?): Map<Long, Long> =
            if (raw.isNullOrBlank()) emptyMap()
            else runCatching { Json.decodeFromString<Map<Long, Long>>(raw) }.getOrDefault(emptyMap())
    }
}
