package com.ferlagod.musika.data.repository

import androidx.room.withTransaction
import com.ferlagod.musika.data.local.db.MusikaDatabase
import com.ferlagod.musika.data.local.db.dao.PlaylistDao
import com.ferlagod.musika.data.local.db.entity.PlaylistEntity
import com.ferlagod.musika.domain.model.Playlist
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.PlaylistRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaylistRepositoryImpl @Inject constructor(
    private val db: MusikaDatabase,
    private val dao: PlaylistDao,
    private val library: LibraryRepository,
) : PlaylistRepository {

    override fun observePlaylists(): Flow<List<Playlist>> =
        combine(dao.observeAll(), library.observeTracks()) { rows, tracks ->
            val byId = tracks.associateBy { it.id }
            rows.map { row ->
                val ids = row.items.sortedBy { it.sortOrder }.map { it.trackId }
                val resolved = ids.mapNotNull { byId[it] }
                Playlist(row.playlist.id, row.playlist.name, resolved, ids.size - resolved.size, row.playlist.updatedAtEpochMs)
            }
        }.distinctUntilChanged()

    override suspend fun upsert(name: String, trackIds: List<Long>): Long = db.withTransaction {
        val now = System.currentTimeMillis()
        val clean = name.trim().ifEmpty { "Lista" }
        val id = dao.idByName(clean)?.also { dao.touch(it, now) }
            ?: dao.insert(PlaylistEntity(name = clean, createdAtEpochMs = now, updatedAtEpochMs = now))
        dao.replaceItems(id, trackIds)
        id
    }

    override suspend fun removeTrack(playlistId: Long, trackId: Long) {
        db.withTransaction {
            val ids = dao.trackIds(playlistId).toMutableList()
            if (!ids.remove(trackId)) return@withTransaction
            dao.replaceItems(playlistId, ids)
            dao.touch(playlistId, System.currentTimeMillis())
        }
    }

    override suspend fun delete(playlistId: Long) = dao.delete(playlistId)
}
