package com.ferlagod.musika.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Letra descargada que no se pudo guardar como `.lrc` junto al audio (sin acceso a la carpeta).
 * [trackKey] es la ruta relativa + nombre del archivo: sobrevive a un reescaneo de MediaStore.
 */
@Entity(tableName = "lyrics_cache")
data class LyricsCacheEntity(
    @PrimaryKey @ColumnInfo(name = "track_key") val trackKey: String,
    val content: String,
    /** Origen de la letra (p. ej. `lrclib`). */
    val source: String,
    @ColumnInfo(name = "fetched_at") val fetchedAtEpochMs: Long,
)
