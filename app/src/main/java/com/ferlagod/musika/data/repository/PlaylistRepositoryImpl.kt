package com.ferlagod.musika.data.repository

import com.ferlagod.musika.R
import android.content.Context
import androidx.core.net.toUri
import androidx.room.withTransaction
import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.data.importer.M3uWriter
import com.ferlagod.musika.data.local.db.MusikaDatabase
import com.ferlagod.musika.data.local.db.dao.PlaylistDao
import com.ferlagod.musika.data.local.db.entity.PlaylistEntity
import com.ferlagod.musika.domain.model.Playlist
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.PlaylistRepository
import com.ferlagod.musika.domain.usecase.PlaylistEdits
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaylistRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: MusikaDatabase,
    private val dao: PlaylistDao,
    private val library: LibraryRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) : PlaylistRepository {

    override fun observePlaylists(): Flow<List<Playlist>> =
        combine(dao.observeAll(), library.observeTracks(), library.observeAllTracks()) { rows, visible, all ->
            val byId = visible.associateBy { it.id }
            val existing = all.mapTo(HashSet()) { it.id }
            rows.map { row ->
                val ids = row.items.sortedBy { it.sortOrder }.map { it.trackId }
                val resolved = ids.mapNotNull { byId[it] }
                // Faltan las borradas del móvil; las ocultas por un filtro no cuentan como perdidas
                Playlist(row.playlist.id, row.playlist.name, resolved, ids.count { it !in existing }, row.playlist.updatedAtEpochMs)
            }
        }.distinctUntilChanged()

    override suspend fun upsert(name: String, trackIds: List<Long>): Long = db.withTransaction {
        val now = System.currentTimeMillis()
        val clean = name.trim().ifEmpty { defaultName }
        val id = dao.idByName(clean)?.also { dao.touch(it, now) }
            ?: dao.insert(PlaylistEntity(name = clean, createdAtEpochMs = now, updatedAtEpochMs = now))
        dao.replaceItems(id, trackIds)
        id
    }

    override suspend fun merge(name: String, trackIds: List<Long>): Long = db.withTransaction {
        val current = dao.idByName(name.trim())?.let { dao.trackIds(it) }.orEmpty()
        val incoming = trackIds.toHashSet()
        upsert(name, trackIds + current.filter { it !in incoming })
    }

    override suspend fun create(name: String, trackIds: List<Long>): Long = db.withTransaction {
        val now = System.currentTimeMillis()
        val unique = PlaylistEdits.uniqueName(name, dao.allNames(), defaultName)
        val id = dao.insert(PlaylistEntity(name = unique, createdAtEpochMs = now, updatedAtEpochMs = now))
        if (trackIds.isNotEmpty()) dao.replaceItems(id, PlaylistEdits.append(emptyList(), trackIds))
        id
    }

    override suspend fun rename(playlistId: Long, name: String): Boolean = db.withTransaction {
        val clean = name.trim()
        if (clean.isEmpty()) return@withTransaction false
        val owner = dao.idByName(clean)
        if (owner != null && owner != playlistId) return@withTransaction false
        dao.rename(playlistId, clean, System.currentTimeMillis())
        true
    }

    override suspend fun addTracks(playlistId: Long, trackIds: List<Long>): Int = db.withTransaction {
        val current = dao.trackIds(playlistId)
        val next = PlaylistEdits.append(current, trackIds)
        val added = next.size - current.size
        if (added > 0) {
            dao.replaceItems(playlistId, next)
            dao.touch(playlistId, System.currentTimeMillis())
        }
        added
    }

    override suspend fun removeTrack(playlistId: Long, trackId: Long) {
        db.withTransaction {
            val ids = dao.trackIds(playlistId).toMutableList()
            if (!ids.remove(trackId)) return@withTransaction
            dao.replaceItems(playlistId, ids)
            dao.touch(playlistId, System.currentTimeMillis())
        }
    }

    override suspend fun removeTracks(playlistId: Long, trackIds: Collection<Long>) {
        db.withTransaction {
            val current = dao.trackIds(playlistId)
            val next = PlaylistEdits.removeAll(current, trackIds)
            if (next.size == current.size) return@withTransaction
            dao.replaceItems(playlistId, next)
            dao.touch(playlistId, System.currentTimeMillis())
        }
    }

    override suspend fun reorder(playlistId: Long, visibleOrder: List<Long>) {
        db.withTransaction {
            val current = dao.trackIds(playlistId)
            val next = PlaylistEdits.applyVisibleOrder(current, visibleOrder)
            if (next == current) return@withTransaction
            dao.replaceItems(playlistId, next)
            dao.touch(playlistId, System.currentTimeMillis())
        }
    }

    override suspend fun exportM3u(playlistId: Long, destinationUri: String): Result<Int> = withContext(io) {
        runCatching {
            // Se exporta todo lo que existe en el móvil, también lo oculto por los filtros
            val tracks = library.getTracksByIds(dao.trackIds(playlistId))
            val out = context.contentResolver.openOutputStream(destinationUri.toUri(), "wt")
                ?: error("No se pudo abrir el destino")
            out.bufferedWriter(Charsets.UTF_8).use { it.write(M3uWriter.write(tracks)) }
            tracks.size
        }
    }

    override suspend fun delete(playlistId: Long) = dao.delete(playlistId)

    private val defaultName: String get() = context.getString(R.string.playlist_default_name)
}
