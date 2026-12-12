package com.ferlagod.musika.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Una pista marcada con «Me gusta». La lista Favoritas sale de esta tabla, ordenada por [likedAtEpochMs]. */
@Entity(tableName = "liked_tracks")
data class LikedTrackEntity(
    @PrimaryKey @ColumnInfo(name = "track_id") val trackId: Long,
    @ColumnInfo(name = "liked_at") val likedAtEpochMs: Long,
)
