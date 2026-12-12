package com.ferlagod.musika.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Foto de artista ya buscada (o buscada sin éxito, con [url] nula) para no repetir la consulta. */
@Entity(tableName = "artist_images")
data class ArtistImageEntity(
    /** Nombre normalizado del artista. */
    @PrimaryKey val key: String,
    val url: String?,
    @ColumnInfo(name = "fetched_at") val fetchedAtEpochMs: Long,
)
