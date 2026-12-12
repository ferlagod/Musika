package com.ferlagod.musika.data.local.db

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
    ],
    // 5 → 6 con migración explícita (Migrations.MIGRATION_5_6)
    version = 6,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5)],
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

    companion object {
        const val NAME = "musika.db"
    }
}
