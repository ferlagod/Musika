package com.ferlagod.musika.data.library

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pistas marcadas con «No me gusta» cuyo archivo aún no se ha podido borrar (no es de esta app y
 * hace falta que el usuario lo confirme con la app abierta). Mientras tanto la biblioteca las oculta.
 */
@Singleton
class PendingDeletions @Inject constructor(
    private val store: DataStore<Preferences>,
) {
    val ids: Flow<Set<Long>> = store.data
        .map { p -> p[KEY].orEmpty().mapNotNull(String::toLongOrNull).toSet() }
        .distinctUntilChanged()

    suspend fun add(id: Long) {
        store.edit { it[KEY] = it[KEY].orEmpty() + id.toString() }
    }

    suspend fun remove(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        val drop = ids.map(Long::toString).toSet()
        store.edit { it[KEY] = it[KEY].orEmpty() - drop }
    }

    suspend fun clear() {
        store.edit { it.remove(KEY) }
    }

    private companion object {
        val KEY = stringSetPreferencesKey("pending_deletions")
    }
}
