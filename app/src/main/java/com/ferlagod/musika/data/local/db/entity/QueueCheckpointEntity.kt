package com.ferlagod.musika.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * Posición guardada cada pocos segundos mientras suena. Va aparte de `queues` para que esos
 * guardados no obliguen a releer todas las colas, con miles de canciones, a quien las observa. Existe solo si es
 * más reciente que la de `queues`: cualquier escritura allí la borra.
 */
@Entity(
    tableName = "queue_checkpoints",
    foreignKeys = [
        ForeignKey(entity = QueueEntity::class, parentColumns = ["id"], childColumns = ["queue_id"], onDelete = ForeignKey.CASCADE),
    ],
)
data class QueueCheckpointEntity(
    @PrimaryKey @ColumnInfo(name = "queue_id") val queueId: Long,
    @ColumnInfo(name = "current_index") val currentIndex: Int,
    @ColumnInfo(name = "position_ms") val positionMs: Long,
)
