package com.ferlagod.musika.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ferlagod.musika.domain.model.DiscoverySource

/**
 * Caché plana de recomendaciones. [type] y [reasonType] permiten reconstruir el
 * `DiscoveredItem` sellado; los campos que no aplican a un tipo quedan a `null`.
 */
@Entity(
    tableName = "discovered_items",
    indices = [Index("type"), Index("fetched_at")],
)
data class DiscoveredItemEntity(
    @PrimaryKey val key: String,
    val type: DiscoveredItemType,
    val source: DiscoverySource,
    @ColumnInfo(name = "reason_type") val reasonType: ReasonType,
    @ColumnInfo(name = "reason_seed") val reasonSeed: String,
    val title: String,
    /** Artista (álbum/pista) o propietario (playlist). */
    val subtitle: String?,
    /** Álbum de la pista; en las novedades (tipo ALBUM), la fecha de publicación `AAAA-MM[-DD]`. */
    val album: String?,
    val year: Int?,
    @ColumnInfo(name = "track_count") val trackCount: Int?,
    @ColumnInfo(name = "duration_ms") val durationMs: Long?,
    @ColumnInfo(name = "artwork_url") val artworkUrl: String?,
    @ColumnInfo(name = "external_id") val externalId: String?,
    val isrc: String?,
    val url: String?,
    /** Etiquetas separadas por `|` (artistas); en las novedades, el tipo: Album, EP o Single. */
    val tags: String?,
    @ColumnInfo(name = "local_track_id") val localTrackId: Long?,
    val score: Float,
    @ColumnInfo(name = "fetched_at") val fetchedAtEpochMs: Long,
)

enum class DiscoveredItemType { ARTIST, ALBUM, TRACK, PLAYLIST }

enum class ReasonType { SIMILAR_TO_ARTIST, SIMILAR_TO_LIKED, MISSING_ALBUM_OF, TOP_TRACK_OF, POPULAR_IN_GENRE, FROM_IMPORTED_PLAYLIST, NEW_RELEASE }
