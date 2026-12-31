package com.ferlagod.musika.data.local.db.dao

import com.ferlagod.musika.data.local.db.entity.SmartPlaylistEntity
import com.ferlagod.musika.data.local.db.entity.QueueCheckpointEntity
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.ferlagod.musika.data.local.db.entity.ArtistImageEntity
import com.ferlagod.musika.data.local.db.entity.DiscoveredItemEntity
import com.ferlagod.musika.data.local.db.entity.DownloadTaskEntity
import com.ferlagod.musika.data.local.db.entity.EqProfileEntity
import com.ferlagod.musika.data.local.db.entity.LikedTrackEntity
import com.ferlagod.musika.data.local.db.entity.PlaylistEntity
import com.ferlagod.musika.data.local.db.entity.PlaylistItemEntity
import com.ferlagod.musika.data.local.db.entity.PlaylistWithItems
import com.ferlagod.musika.data.local.db.entity.PlayEventEntity
import com.ferlagod.musika.data.local.db.entity.QueueEntity
import com.ferlagod.musika.data.local.db.entity.QueueItemEntity
import com.ferlagod.musika.data.local.db.entity.QueueWithItems
import com.ferlagod.musika.data.local.db.entity.LyricsCacheEntity
import com.ferlagod.musika.data.local.db.entity.DiscoverFeedbackEntity
import com.ferlagod.musika.data.local.db.entity.DiscoverImpressionEntity
import com.ferlagod.musika.data.local.db.entity.FeedbackKind
import com.ferlagod.musika.data.local.db.entity.SkipEventEntity
import com.ferlagod.musika.data.local.db.entity.TrackRefEntity
import com.ferlagod.musika.domain.model.DownloadStatus
import com.ferlagod.musika.domain.model.RepeatMode
import kotlinx.coroutines.flow.Flow

@Dao
interface QueueDao {
    @Transaction
    @Query("SELECT * FROM queues ORDER BY slot")
    fun observeQueuesWithItems(): Flow<List<QueueWithItems>>

    @Transaction
    @Query("SELECT * FROM queues WHERE id = :id")
    suspend fun getQueueWithItems(id: Long): QueueWithItems?

    @Transaction
    @Query("SELECT * FROM queues ORDER BY slot")
    suspend fun allWithItems(): List<QueueWithItems>

    @Query("SELECT id FROM queues WHERE is_active = 1 LIMIT 1")
    fun observeActiveQueueId(): Flow<Long?>

    @Query("SELECT id FROM queues WHERE is_active = 1 LIMIT 1")
    suspend fun getActiveQueueId(): Long?

    @Query("SELECT id FROM queues ORDER BY slot LIMIT 1")
    suspend fun getFirstQueueId(): Long?

    @Query("SELECT EXISTS(SELECT 1 FROM queues WHERE id = :id)")
    suspend fun exists(id: Long): Boolean

    @Query("SELECT slot FROM queues")
    suspend fun usedSlots(): List<Int>

    @Insert
    suspend fun insertQueue(queue: QueueEntity): Long

    @Query("UPDATE queues SET current_index = :index, position_ms = :positionMs, updated_at = :now WHERE id = :id")
    suspend fun writePlaybackState(id: Long, index: Int, positionMs: Long, now: Long)

    @Query("DELETE FROM queue_checkpoints WHERE queue_id = :id")
    suspend fun clearCheckpoint(id: Long)

    @Upsert
    suspend fun saveCheckpoint(checkpoint: QueueCheckpointEntity)

    @Query("SELECT * FROM queue_checkpoints")
    suspend fun checkpoints(): List<QueueCheckpointEntity>

    @Transaction
    suspend fun updatePlaybackState(id: Long, index: Int, positionMs: Long, now: Long) {
        writePlaybackState(id, index, positionMs, now)
        clearCheckpoint(id)
    }

    @Query("UPDATE queues SET repeat_mode = :repeatMode, shuffle_enabled = :shuffle, updated_at = :now WHERE id = :id")
    suspend fun updateModes(id: Long, repeatMode: RepeatMode, shuffle: Boolean, now: Long)

    @Query("UPDATE queues SET shuffle_order = :order WHERE id = :id")
    suspend fun updateShuffleOrder(id: Long, order: String?)

    @Query("UPDATE queues SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("UPDATE queues SET is_active = (id = :id)")
    suspend fun setActive(id: Long)

    @Query("DELETE FROM queues WHERE id = :id")
    suspend fun deleteQueue(id: Long)

    @Query("DELETE FROM queue_items WHERE queue_id = :queueId")
    suspend fun clearItems(queueId: Long)

    @Insert
    suspend fun insertItems(items: List<QueueItemEntity>)

    /** Sustituye todas las pistas de una cola de forma atómica. */
    @Transaction
    suspend fun replaceItems(queueId: Long, trackIds: List<Long>) {
        clearItems(queueId)
        insertItems(trackIds.mapIndexed { i, trackId -> QueueItemEntity(queueId, i, trackId) })
    }
}

@Dao
interface PlayEventDao {
    @Insert
    suspend fun insert(event: PlayEventEntity)

    @Query("SELECT track_id AS trackId, COUNT(*) AS plays, MAX(played_at) AS lastPlayed FROM play_events GROUP BY track_id")
    suspend fun trackStats(): List<TrackStatsRow>

    @Query("SELECT track_id AS trackId, COUNT(*) AS plays FROM play_events WHERE played_at >= :since GROUP BY track_id")
    suspend fun playCountsSince(since: Long): List<TrackPlayCount>

    @Query("SELECT track_id AS trackId, played_at AS playedAt, listened_ms AS listenedMs FROM play_events WHERE played_at >= :since")
    fun observeSince(since: Long): Flow<List<PlayEventRow>>

    @Query("SELECT track_id AS trackId, played_at AS playedAt, listened_ms AS listenedMs FROM play_events ORDER BY played_at")
    suspend fun all(): List<PlayEventRow>

    @Query("SELECT track_id AS trackId, played_at AS playedAt, listened_ms AS listenedMs FROM play_events WHERE played_at >= :since")
    suspend fun eventsSince(since: Long): List<PlayEventRow>

    @Insert
    suspend fun insertAll(events: List<PlayEventEntity>)

    /** Pistas distintas, de la escuchada más recientemente a la más antigua. */
    @Query("SELECT track_id FROM play_events GROUP BY track_id ORDER BY MAX(played_at) DESC LIMIT :limit")
    fun observeRecentTrackIds(limit: Int): kotlinx.coroutines.flow.Flow<List<Long>>
}

data class TrackPlayCount(val trackId: Long, val plays: Int)

data class TrackStatsRow(val trackId: Long, val plays: Int, val lastPlayed: Long)

@Dao
interface SkipEventDao {
    @Insert
    suspend fun insert(event: SkipEventEntity)

    @Query("SELECT track_id AS trackId, skipped_at AS skippedAt FROM skip_events WHERE skipped_at >= :since")
    suspend fun since(since: Long): List<SkipRow>

    /** Los saltos solo cuentan unos meses: se borran los viejos para que la tabla no crezca sin fin. */
    @Query("DELETE FROM skip_events WHERE skipped_at < :olderThan")
    suspend fun deleteOlderThan(olderThan: Long)
}

data class SkipRow(val trackId: Long, val skippedAt: Long)

@Dao
interface DiscoverFeedbackDao {
    @Query("SELECT * FROM discover_feedback ORDER BY created_at DESC")
    fun observeAll(): Flow<List<DiscoverFeedbackEntity>>

    @Query("SELECT * FROM discover_feedback WHERE kind = :kind ORDER BY created_at DESC")
    suspend fun byKind(kind: FeedbackKind): List<DiscoverFeedbackEntity>

    @Upsert
    suspend fun upsertAll(rows: List<DiscoverFeedbackEntity>)

    @Query("DELETE FROM discover_feedback WHERE kind = :kind AND target = :target")
    suspend fun delete(kind: FeedbackKind, target: String)

    @Query("DELETE FROM discover_feedback WHERE kind IN ('HIDDEN_ARTIST', 'HIDDEN_ITEM')")
    suspend fun clearHidden()
}

@Dao
interface DiscoverImpressionDao {
    @Query("SELECT * FROM discover_impressions WHERE `key` IN (:keys)")
    suspend fun byKeys(keys: List<String>): List<DiscoverImpressionEntity>

    @Upsert
    suspend fun upsertAll(rows: List<DiscoverImpressionEntity>)

    @Query("UPDATE discover_impressions SET engaged = 1 WHERE `key` = :key")
    suspend fun markEngaged(key: String)

    @Query("DELETE FROM discover_impressions WHERE last_shown_at < :olderThan")
    suspend fun deleteOlderThan(olderThan: Long)
}

data class PlayEventRow(val trackId: Long, val playedAt: Long, val listenedMs: Long)

@Dao
interface LyricsCacheDao {
    @Query("SELECT content FROM lyrics_cache WHERE track_key = :key")
    suspend fun get(key: String): String?

    @Upsert
    suspend fun upsert(entry: LyricsCacheEntity)

    @Query("DELETE FROM lyrics_cache WHERE track_key = :key")
    suspend fun delete(key: String)

    @Query("SELECT * FROM lyrics_cache")
    suspend fun all(): List<LyricsCacheEntity>
}

@Dao
interface DiscoveredItemDao {
    @Query("SELECT * FROM discovered_items ORDER BY score DESC")
    fun observeAll(): Flow<List<DiscoveredItemEntity>>

    @Upsert
    suspend fun upsertAll(items: List<DiscoveredItemEntity>)

    @Query("DELETE FROM discovered_items WHERE fetched_at < :olderThan")
    suspend fun deleteOlderThan(olderThan: Long)

    @Query("SELECT MAX(fetched_at) FROM discovered_items")
    suspend fun newestFetchedAt(): Long?

    /** Sustituye la caché entera por [items] en una sola transacción. */
    @Transaction
    suspend fun replaceAll(items: List<DiscoveredItemEntity>, now: Long) {
        upsertAll(items)
        deleteOlderThan(now)
    }
}

@Dao
interface DownloadTaskDao {
    @Query("SELECT * FROM download_tasks ORDER BY created_at DESC")
    fun observeAll(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks WHERE id = :id")
    suspend fun get(id: String): DownloadTaskEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(tasks: List<DownloadTaskEntity>)

    @Query("UPDATE download_tasks SET status = :status, error_message = :error, updated_at = :now WHERE id = :id")
    suspend fun updateStatus(id: String, status: DownloadStatus, error: String?, now: Long)

    @Query("UPDATE download_tasks SET bytes_downloaded = :downloaded, total_bytes = :total, updated_at = :now WHERE id = :id")
    suspend fun updateProgress(id: String, downloaded: Long, total: Long?, now: Long)

    @Query("UPDATE download_tasks SET work_request_id = :workId WHERE id = :id")
    suspend fun setWorkRequestId(id: String, workId: String)

    @Query("DELETE FROM download_tasks WHERE status IN ('COMPLETED', 'FAILED', 'CANCELLED')")
    suspend fun clearFinished()

    @Query("DELETE FROM download_tasks WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE download_tasks SET resolved_source_url = :url, updated_at = :now WHERE id = :id")
    suspend fun setResolvedSource(id: String, url: String, now: Long)

    @Query("UPDATE download_tasks SET output_uri = :uri, updated_at = :now WHERE id = :id")
    suspend fun setOutputUri(id: String, uri: String, now: Long)

    @Query("UPDATE download_tasks SET status = 'QUEUED', error_message = NULL, bytes_downloaded = 0, total_bytes = NULL, updated_at = :now WHERE id = :id")
    suspend fun resetForRetry(id: String, now: Long)

    @Query("SELECT status FROM download_tasks WHERE id = :id")
    suspend fun status(id: String): DownloadStatus?

    @Query("SELECT * FROM download_tasks WHERE status = 'COMPLETED' AND output_uri IS NOT NULL")
    suspend fun completedWithOutput(): List<DownloadTaskEntity>
}

@Dao
interface EqProfileDao {
    @Query("SELECT * FROM eq_profiles ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<EqProfileEntity>>

    @Upsert
    suspend fun upsert(profile: EqProfileEntity): Long

    @Query("SELECT * FROM eq_profiles ORDER BY name COLLATE NOCASE")
    suspend fun all(): List<EqProfileEntity>

    @Query("SELECT id FROM eq_profiles WHERE name = :name LIMIT 1")
    suspend fun idByName(name: String): Long?

    @Query("DELETE FROM eq_profiles WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ArtistImageDao {
    @Query("SELECT * FROM artist_images WHERE `key` = :key")
    suspend fun get(key: String): ArtistImageEntity?

    @Upsert
    suspend fun upsert(image: ArtistImageEntity)
}

@Dao
interface SmartPlaylistDao {
    @Query("SELECT * FROM smart_playlists ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<SmartPlaylistEntity>>

    @Insert
    suspend fun insert(playlist: SmartPlaylistEntity): Long

    @Query("UPDATE smart_playlists SET name = :name, rules = :rules WHERE id = :id")
    suspend fun update(id: Long, name: String, rules: String): Int

    @Query("DELETE FROM smart_playlists WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface TrackRefDao {
    @Query("SELECT * FROM track_refs")
    suspend fun all(): List<TrackRefEntity>

    /** Ids de pista que aparecen en los datos del usuario. */
    @Query(
        "SELECT track_id FROM liked_tracks UNION SELECT track_id FROM playlist_items UNION SELECT track_id FROM queue_items " +
            "UNION SELECT track_id FROM play_events UNION SELECT track_id FROM skip_events",
    )
    suspend fun referencedIds(): List<Long>

    @Upsert
    suspend fun upsertAll(rows: List<TrackRefEntity>)

    @Query("DELETE FROM track_refs WHERE track_id IN (:ids)")
    suspend fun delete(ids: List<Long>)
}

@Dao
interface LikedTrackDao {
    /** IDs con «Me gusta», del más reciente al más antiguo. */
    @Query("SELECT track_id FROM liked_tracks ORDER BY liked_at DESC")
    fun observeIds(): Flow<List<Long>>

    @Query("SELECT * FROM liked_tracks ORDER BY liked_at DESC")
    suspend fun all(): List<LikedTrackEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM liked_tracks WHERE track_id = :trackId)")
    suspend fun isLiked(trackId: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(rows: List<LikedTrackEntity>)

    @Query("DELETE FROM liked_tracks WHERE track_id IN (:trackIds)")
    suspend fun deleteAll(trackIds: List<Long>)
}

@Dao
interface PlaylistDao {
    @Transaction
    @Query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<PlaylistWithItems>>

    @Query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE")
    suspend fun allPlaylists(): List<PlaylistEntity>

    @Query("SELECT id FROM playlists WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun idByName(name: String): Long?

    @Insert
    suspend fun insert(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET updated_at = :now WHERE id = :id")
    suspend fun touch(id: Long, now: Long)

    @Query("UPDATE playlists SET name = :name, updated_at = :now WHERE id = :id")
    suspend fun rename(id: Long, name: String, now: Long)

    @Query("SELECT name FROM playlists")
    suspend fun allNames(): List<String>

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT track_id FROM playlist_items WHERE playlist_id = :id ORDER BY sort_order")
    suspend fun trackIds(id: Long): List<Long>

    @Query("DELETE FROM playlist_items WHERE playlist_id = :id")
    suspend fun clearItems(id: Long)

    @Insert
    suspend fun insertItems(items: List<PlaylistItemEntity>)

    /** Sustituye todas las pistas de una lista de forma atómica. */
    @Transaction
    suspend fun replaceItems(id: Long, trackIds: List<Long>) {
        clearItems(id)
        insertItems(trackIds.mapIndexed { i, trackId -> PlaylistItemEntity(id, i, trackId) })
    }
}
