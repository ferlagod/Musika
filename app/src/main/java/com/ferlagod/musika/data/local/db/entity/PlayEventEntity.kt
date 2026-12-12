package com.ferlagod.musika.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Una escucha completada (o superior al umbral) de una pista local. */
@Entity(
    tableName = "play_events",
    indices = [Index("track_id"), Index("played_at")],
)
data class PlayEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "track_id") val trackId: Long,
    @ColumnInfo(name = "played_at") val playedAtEpochMs: Long,
    @ColumnInfo(name = "listened_ms") val listenedMs: Long,
)
