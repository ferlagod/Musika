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

    val ALL = arrayOf(MIGRATION_5_6)
}
