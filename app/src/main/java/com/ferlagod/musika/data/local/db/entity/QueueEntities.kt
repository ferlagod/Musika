package com.ferlagod.musika.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.ferlagod.musika.domain.model.RepeatMode

@Entity(
    tableName = "queues",
    indices = [Index(value = ["slot"], unique = true)],
)
data class QueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val slot: Int,
    @ColumnInfo(name = "current_index") val currentIndex: Int,
    @ColumnInfo(name = "position_ms") val positionMs: Long,
    @ColumnInfo(name = "repeat_mode") val repeatMode: RepeatMode,
    @ColumnInfo(name = "shuffle_enabled") val shuffleEnabled: Boolean,
    @ColumnInfo(name = "is_active") val isActive: Boolean,
    @ColumnInfo(name = "updated_at") val updatedAtEpochMs: Long,
    /**
     * Con aleatorio: posiciones de la lista en el orden en que suenan, separadas por comas. Se
     * guarda para reanudar con el mismo orden; null sin aleatorio.
     */
    @ColumnInfo(name = "shuffle_order") val shuffleOrder: String? = null,
)

/**
 * Una fila por pista en cada cola. [sortOrder] define el orden; se permiten repetidos porque la
 * clave primaria es la pareja (cola, posición), no la pista.
 */
@Entity(
    tableName = "queue_items",
    primaryKeys = ["queue_id", "sort_order"],
    foreignKeys = [
        ForeignKey(
            entity = QueueEntity::class,
            parentColumns = ["id"],
            childColumns = ["queue_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("track_id")],
)
data class QueueItemEntity(
    @ColumnInfo(name = "queue_id") val queueId: Long,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "track_id") val trackId: Long,
)

data class QueueWithItems(
    @Embedded val queue: QueueEntity,
    @Relation(parentColumn = "id", entityColumn = "queue_id")
    val items: List<QueueItemEntity>,
)
