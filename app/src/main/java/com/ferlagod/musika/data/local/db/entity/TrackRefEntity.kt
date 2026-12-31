package com.ferlagod.musika.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Ruta y etiquetas de cada pista por su id de MediaStore. No es una copia de la biblioteca: solo
 * sirve para reconocer las canciones de favoritas, listas, colas e historial si sus ids cambian.
 */
@Entity(tableName = "track_refs")
data class TrackRefEntity(
    @PrimaryKey @ColumnInfo(name = "track_id") val trackId: Long,
    val volume: String,
    val path: String,
    val title: String,
    val artist: String,
    val album: String?,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
)
