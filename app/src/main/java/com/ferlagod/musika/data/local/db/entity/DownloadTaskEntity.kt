package com.ferlagod.musika.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ferlagod.musika.domain.model.DiscoverySource
import com.ferlagod.musika.domain.model.DownloadStatus

/** Historial y estado de las descargas. El Worker actualiza esta fila en cada etapa. */
@Entity(
    tableName = "download_tasks",
    indices = [Index("status"), Index("batch_id"), Index("created_at")],
)
data class DownloadTaskEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "batch_id") val batchId: String?,
    // Metadatos destino
    val title: String,
    val artist: String,
    val album: String?,
    @ColumnInfo(name = "album_artist") val albumArtist: String?,
    val year: Int?,
    @ColumnInfo(name = "track_number") val trackNumber: Int?,
    @ColumnInfo(name = "disc_number") val discNumber: Int?,
    val genre: String?,
    @ColumnInfo(name = "duration_ms") val durationMs: Long?,
    val isrc: String?,
    @ColumnInfo(name = "artwork_url") val artworkUrl: String?,
    // Origen y estado
    val origin: DiscoverySource,
    @ColumnInfo(name = "origin_url") val originUrl: String?,
    val status: DownloadStatus,
    @ColumnInfo(name = "bytes_downloaded") val bytesDownloaded: Long,
    @ColumnInfo(name = "total_bytes") val totalBytes: Long?,
    @ColumnInfo(name = "resolved_source_url") val resolvedSourceUrl: String?,
    @ColumnInfo(name = "output_uri") val outputUri: String?,
    @ColumnInfo(name = "error_message") val errorMessage: String?,
    @ColumnInfo(name = "work_request_id") val workRequestId: String?,
    @ColumnInfo(name = "created_at") val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at") val updatedAtEpochMs: Long,
)
