package com.ferlagod.musika.data.local.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migraciones explícitas. Nunca se usa `fallbackToDestructiveMigration`: colas, listas, favoritas
 * e historial son datos del usuario que no se pueden regenerar.
 */
object Migrations {
    /** 5 → 6: caché local de letras descargadas (LRCLIB). Solo añade una tabla. */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(CREATE_LYRICS_CACHE_6)
        }
    }

    /** Debe coincidir con el `createSql` de `schemas/.../6.json` (lo comprueba un test). */
    const val CREATE_LYRICS_CACHE_6 =
        "CREATE TABLE IF NOT EXISTS `lyrics_cache` (`track_key` TEXT NOT NULL, `content` TEXT NOT NULL, " +
            "`source` TEXT NOT NULL, `fetched_at` INTEGER NOT NULL, PRIMARY KEY(`track_key`))"

    /**
     * 6 → 7: lo que el usuario opina de las recomendaciones («No me interesa», descargas desde
     * Descubrir), los saltos rápidos y cuántas veces se ha mostrado cada recomendación. Solo añade tablas.
     */
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CREATE_7.forEach(db::execSQL)
        }
    }

    const val CREATE_DISCOVER_FEEDBACK_7 =
        "CREATE TABLE IF NOT EXISTS `discover_feedback` (`kind` TEXT NOT NULL, `target` TEXT NOT NULL, " +
            "`label` TEXT NOT NULL, `artist` TEXT, `created_at` INTEGER NOT NULL, PRIMARY KEY(`kind`, `target`))"
    const val CREATE_SKIP_EVENTS_7 =
        "CREATE TABLE IF NOT EXISTS `skip_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`track_id` INTEGER NOT NULL, `skipped_at` INTEGER NOT NULL, `listened_ms` INTEGER NOT NULL)"
    const val CREATE_SKIP_EVENTS_TRACK_INDEX_7 =
        "CREATE INDEX IF NOT EXISTS `index_skip_events_track_id` ON `skip_events` (`track_id`)"
    const val CREATE_SKIP_EVENTS_DATE_INDEX_7 =
        "CREATE INDEX IF NOT EXISTS `index_skip_events_skipped_at` ON `skip_events` (`skipped_at`)"
    const val CREATE_DISCOVER_IMPRESSIONS_7 =
        "CREATE TABLE IF NOT EXISTS `discover_impressions` (`key` TEXT NOT NULL, `times_shown` INTEGER NOT NULL, " +
            "`first_shown_at` INTEGER NOT NULL, `last_shown_at` INTEGER NOT NULL, `engaged` INTEGER NOT NULL, PRIMARY KEY(`key`))"

    val CREATE_7 = listOf(
        CREATE_DISCOVER_FEEDBACK_7,
        CREATE_SKIP_EVENTS_7,
        CREATE_SKIP_EVENTS_TRACK_INDEX_7,
        CREATE_SKIP_EVENTS_DATE_INDEX_7,
        CREATE_DISCOVER_IMPRESSIONS_7,
    )

    val ALL = arrayOf(MIGRATION_5_6, MIGRATION_6_7)
}
