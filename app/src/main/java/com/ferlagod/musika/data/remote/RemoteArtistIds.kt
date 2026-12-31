package com.ferlagod.musika.data.remote

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Identificador de cada artista en un servicio. No cambia: se guarda para no volver a preguntarlo. */
@Singleton
class RemoteArtistIds @Inject constructor(private val store: DataStore<Preferences>) {
    enum class Service { MUSICBRAINZ, DEEZER }

    /** Los que un servicio no conoce, para no insistir hasta reabrir la app. */
    private val unknown = ConcurrentHashMap.newKeySet<Pair<Service, String>>()

    /** El id de [artist] (nombre normalizado); [find] solo se llama si aún no se sabe. */
    suspend fun get(service: Service, artist: String, find: suspend () -> String?): String? {
        val key = stringPreferencesKey("discover_ids_${service.name.lowercase()}")
        decode(store.data.first()[key])[artist]?.let { return it }
        if (service to artist in unknown) return null
        val id = find()
        if (id == null) {
            unknown += service to artist
            return null
        }
        store.edit { p ->
            val all = decode(p[key]) + (artist to id)
            p[key] = Json.encodeToString(all.entries.toList().takeLast(MAX).associate { it.key to it.value })
        }
        return id
    }

    private fun decode(raw: String?): Map<String, String> =
        raw?.let { runCatching { Json.decodeFromString<Map<String, String>>(it) }.getOrNull() }.orEmpty()

    private companion object {
        const val MAX = 300
    }
}
