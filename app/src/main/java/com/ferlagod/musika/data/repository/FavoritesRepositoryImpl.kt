package com.ferlagod.musika.data.repository

import com.ferlagod.musika.data.local.db.dao.LikedTrackDao
import com.ferlagod.musika.data.local.db.entity.LikedTrackEntity
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.repository.FavoritesRepository
import com.ferlagod.musika.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FavoritesRepositoryImpl @Inject constructor(
    private val dao: LikedTrackDao,
    private val library: LibraryRepository,
) : FavoritesRepository {

    override fun observeLikedIds(): Flow<Set<Long>> =
        dao.observeIds().map { it.toSet() }.distinctUntilChanged()

    override fun observeFavorites(): Flow<List<LocalTrack>> =
        combine(dao.observeIds(), library.observeTracks()) { ids, tracks ->
            val byId = tracks.associateBy { it.id }
            ids.mapNotNull { byId[it] }
        }.distinctUntilChanged()

    override suspend fun toggle(trackId: Long): Boolean {
        val liked = !dao.isLiked(trackId)
        setLiked(listOf(trackId), liked)
        return liked
    }

    override suspend fun setLiked(trackIds: List<Long>, liked: Boolean) {
        if (trackIds.isEmpty()) return
        if (liked) {
            // Mismo instante para todas, pero en orden: la primera queda como la más reciente.
            val now = System.currentTimeMillis()
            dao.insertAll(trackIds.mapIndexed { i, id -> LikedTrackEntity(id, now - i) })
        } else {
            dao.deleteAll(trackIds)
        }
    }
}
