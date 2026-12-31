package com.ferlagod.musika.data.lyrics

import kotlinx.coroutines.flow.first
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Desfase manual de letras sincronizadas por pista (en ms). Positivo adelanta la letra;
 * negativo la retrasa. Se guarda en DataStore para recordar el ajuste fino en canciones con
 * letras descargadas de LRCLIB que no coinciden al milisegundo con el archivo local.
 */
@Singleton
class LyricsOffsets @Inject constructor(
    private val store: DataStore<Preferences>,
) {
    private val allOffsets: Flow<Map<String, Long>> = store.data
        .map { p -> decode(p[KEY]) }
        .distinctUntilChanged()

    fun observe(trackKey: String): Flow<Long> = allOffsets
        .map { it[trackKey] ?: 0L }
        .distinctUntilChanged()

    suspend fun adjust(trackKey: String, deltaMs: Long) {
        store.edit { p ->
            val map = decode(p[KEY]).toMutableMap()
            val next = clamp((map[trackKey] ?: 0L) + deltaMs)
            if (next == 0L) map.remove(trackKey) else map[trackKey] = next
            p[KEY] = Json.encodeToString(map)
        }
    }

    suspend fun reset(trackKey: String) {
        store.edit { p ->
            val map = decode(p[KEY]).toMutableMap()
            if (map.remove(trackKey) != null) p[KEY] = Json.encodeToString(map)
        }
    }

    /** Todos los desfases guardados (copia de seguridad). */
    suspend fun all(): Map<String, Long> = allOffsets.first()

    /** Añade los de una copia; los que ya se ajustaron en este móvil se conservan. */
    suspend fun addMissing(offsets: Map<String, Long>) {
        if (offsets.isEmpty()) return
        store.edit { p -> p[KEY] = Json.encodeToString(offsets.mapValues { clamp(it.value) } + decode(p[KEY])) }
    }

    companion object {
        const val STEP_MS = 500L
        const val MAX_OFFSET_MS = 30_000L
        private val KEY = stringPreferencesKey("lyrics_offsets_json")

        fun clamp(ms: Long): Long = ms.coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS)

        internal fun decode(raw: String?): Map<String, Long> =
            if (raw.isNullOrBlank()) emptyMap()
            else runCatching { Json.decodeFromString<Map<String, Long>>(raw) }.getOrDefault(emptyMap())
    }
}
