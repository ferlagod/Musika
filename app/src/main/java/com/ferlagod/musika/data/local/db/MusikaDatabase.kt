package com.ferlagod.musika.data.local.db

import com.ferlagod.musika.data.local.db.entity.SmartPlaylistEntity
import com.ferlagod.musika.data.local.db.dao.SmartPlaylistDao
import com.ferlagod.musika.data.local.db.entity.QueueCheckpointEntity
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import com.ferlagod.musika.data.local.db.dao.DiscoveredItemDao
import com.ferlagod.musika.data.local.db.dao.DownloadTaskDao
import com.ferlagod.musika.data.local.db.dao.ArtistImageDao
import com.ferlagod.musika.data.local.db.dao.EqProfileDao
import com.ferlagod.musika.data.local.db.dao.LikedTrackDao
import com.ferlagod.musika.data.local.db.dao.PlaylistDao
import com.ferlagod.musika.data.local.db.dao.PlayEventDao
import com.ferlagod.musika.data.local.db.dao.QueueDao
import com.ferlagod.musika.data.local.db.entity.DiscoveredItemEntity
import com.ferlagod.musika.data.local.db.entity.DownloadTaskEntity
import com.ferlagod.musika.data.local.db.entity.ArtistImageEntity
import com.ferlagod.musika.data.local.db.entity.EqProfileEntity
import com.ferlagod.musika.data.local.db.entity.LikedTrackEntity
import com.ferlagod.musika.data.local.db.entity.PlaylistEntity
import com.ferlagod.musika.data.local.db.entity.PlaylistItemEntity
import com.ferlagod.musika.data.local.db.entity.PlayEventEntity
import com.ferlagod.musika.data.local.db.entity.QueueEntity
import com.ferlagod.musika.data.local.db.entity.QueueItemEntity
import com.ferlagod.musika.data.local.db.entity.LyricsCacheEntity
import com.ferlagod.musika.data.local.db.dao.LyricsCacheDao
import com.ferlagod.musika.data.local.db.dao.DiscoverFeedbackDao
import com.ferlagod.musika.data.local.db.dao.DiscoverImpressionDao
import com.ferlagod.musika.data.local.db.dao.SkipEventDao
import com.ferlagod.musika.data.local.db.dao.TrackRefDao
import com.ferlagod.musika.data.local.db.entity.TrackRefEntity
import com.ferlagod.musika.data.local.db.entity.DiscoverFeedbackEntity
import com.ferlagod.musika.data.local.db.entity.DiscoverImpressionEntity
import com.ferlagod.musika.data.local.db.entity.SkipEventEntity

/**
 * Base de datos de la app. La biblioteca de pistas NO se duplica aquí: MediaStore es la fuente
 * de verdad y Room solo guarda lo que MediaStore no sabe (colas, historial, descargas, caché).
 */
@Database(
    entities = [
        QueueEntity::class,
        QueueItemEntity::class,
        PlayEventEntity::class,
        DiscoveredItemEntity::class,
        DownloadTaskEntity::class,
        EqProfileEntity::class,
        ArtistImageEntity::class,
        LikedTrackEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        LyricsCacheEntity::class,
        DiscoverFeedbackEntity::class,
        SkipEventEntity::class,
        DiscoverImpressionEntity::class,
        TrackRefEntity::class,
        QueueCheckpointEntity::class,
        SmartPlaylistEntity::class,
    ],
    // 5 → 6 y 6 → 7 con migraciones explícitas (Migrations)
    version = 11,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 7, to = 8), AutoMigration(from = 8, to = 9), AutoMigration(from = 9, to = 10), AutoMigration(from = 10, to = 11)],
)
abstract class MusikaDatabase : RoomDatabase() {
    abstract fun queueDao(): QueueDao
    abstract fun playEventDao(): PlayEventDao
    abstract fun discoveredItemDao(): DiscoveredItemDao
    abstract fun downloadTaskDao(): DownloadTaskDao
    abstract fun eqProfileDao(): EqProfileDao
    abstract fun artistImageDao(): ArtistImageDao
    abstract fun likedTrackDao(): LikedTrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun lyricsCacheDao(): LyricsCacheDao
    abstract fun discoverFeedbackDao(): DiscoverFeedbackDao
    abstract fun skipEventDao(): SkipEventDao
    abstract fun discoverImpressionDao(): DiscoverImpressionDao
    abstract fun trackRefDao(): TrackRefDao
    abstract fun smartPlaylistDao(): SmartPlaylistDao

    companion object {
        const val NAME = "musika.db"
    }
}
