package com.ferlagod.musika.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Perfil de ecualización del usuario. Los niveles van en milibelios separados por comas. */
@Entity(tableName = "eq_profiles")
data class EqProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "band_levels") val bandLevels: String,
    @ColumnInfo(name = "bass_boost") val bassBoost: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)
