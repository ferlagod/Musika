package com.ferlagod.musika.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Lo que el usuario ha dicho de las recomendaciones: artistas o elementos que no le interesan y
 * canciones que descargó desde «Descubrir». [target] es el artista normalizado, la clave del
 * elemento o la clave `artista|título` de la canción, según [kind].
 */
@Entity(tableName = "discover_feedback", primaryKeys = ["kind", "target"])
data class DiscoverFeedbackEntity(
    val kind: FeedbackKind,
    val target: String,
    /** Nombre tal y como se mostró, para poder listarlo y deshacerlo. */
    val label: String,
    val artist: String?,
    @ColumnInfo(name = "created_at") val createdAtEpochMs: Long,
)

enum class FeedbackKind { HIDDEN_ARTIST, HIDDEN_ITEM, DOWNLOADED }

/** Una canción que se saltó en los primeros segundos: señal de que no apetece. */
@Entity(
    tableName = "skip_events",
    indices = [Index("track_id"), Index("skipped_at")],
)
data class SkipEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "track_id") val trackId: Long,
    @ColumnInfo(name = "skipped_at") val skippedAtEpochMs: Long,
    @ColumnInfo(name = "listened_ms") val listenedMs: Long,
)

/**
 * Cuántas veces ha salido una recomendación y si el usuario hizo algo con ella (abrirla,
 * escucharla o descargarla). Lo que sale una y otra vez sin interés pierde puesto y acaba saliendo.
 */
@Entity(tableName = "discover_impressions")
data class DiscoverImpressionEntity(
    @PrimaryKey val key: String,
    @ColumnInfo(name = "times_shown") val timesShown: Int,
    @ColumnInfo(name = "first_shown_at") val firstShownAtEpochMs: Long,
    @ColumnInfo(name = "last_shown_at") val lastShownAtEpochMs: Long,
    val engaged: Boolean,
)
