package com.ferlagod.musika.data.repository

import com.ferlagod.musika.core.di.DefaultDispatcher
import com.ferlagod.musika.data.local.db.dao.SmartPlaylistDao
import com.ferlagod.musika.data.local.db.entity.SmartPlaylistEntity
import com.ferlagod.musika.domain.model.CustomSmartPlaylist
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.SmartRules
import com.ferlagod.musika.domain.repository.FavoritesRepository
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.PlayHistoryRepository
import com.ferlagod.musika.domain.repository.SmartPlaylistRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SmartPlaylistRepositoryImpl @Inject constructor(
    private val dao: SmartPlaylistDao,
    private val library: LibraryRepository,
    private val history: PlayHistoryRepository,
    private val favorites: FavoritesRepository,
    private val json: Json,
    @DefaultDispatcher private val cpu: CoroutineDispatcher,
) : SmartPlaylistRepository {

    override fun observeAll(): Flow<List<CustomSmartPlaylist>> = dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeTracks(rules: Flow<List<SmartRules>>): Flow<List<List<LocalTrack>>> = combine(
        rules,
        library.observeTracks(),
        // El historial completo solo se relee al escuchar algo nuevo
        history.observeRecentTrackIds(1).mapLatest { history.trackStats() },
        favorites.observeLikedIds(),
    ) { all, tracks, stats, liked ->
        val now = System.currentTimeMillis()
        all.map { it.apply(tracks, stats, liked, now) }
    }.flowOn(cpu)

    override suspend fun save(id: Long?, name: String, rules: SmartRules): Long {
        val encoded = json.encodeToString(SmartRules.serializer(), rules)
        if (id != null && dao.update(id, name, encoded) > 0) return id
        return dao.insert(SmartPlaylistEntity(name = name, rules = encoded, createdAtEpochMs = System.currentTimeMillis()))
    }

    override suspend fun addMissing(playlists: List<Pair<String, SmartRules>>): Int {
        val existing = dao.observeAll().first().mapTo(HashSet()) { it.name.lowercase() }
        return playlists.count { (name, rules) ->
            (name.isNotBlank() && existing.add(name.lowercase())).also { if (it) save(null, name, rules) }
        }
    }

    override suspend fun delete(id: Long) = dao.delete(id)

    private fun SmartPlaylistEntity.toDomain() = CustomSmartPlaylist(
        id, name, runCatching { json.decodeFromString(SmartRules.serializer(), rules) }.getOrDefault(SmartRules()),
    )
}
