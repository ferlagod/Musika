package com.ferlagod.musika.domain.model

/**
 * Descarga de una pista hacia el almacenamiento local, ejecutada por WorkManager.
 *
 * Recorre los estados de [DownloadStatus] en orden: resolver metadatos → buscar fuente de
 * audio → descargar → etiquetar (ID3/Vorbis + carátula) → escanear con MediaScanner.
 */
data class DownloadTask(
    val id: String,
    /** Agrupa las pistas de un álbum o playlist descargados de una vez. */
    val batchId: String?,
    val metadata: TrackMetadata,
    val origin: DiscoverySource,
    /** URL de la que partió la petición (Spotify, Last.fm, YouTube...), si la hay. */
    val originUrl: String?,
    val status: DownloadStatus,
    val bytesDownloaded: Long,
    val totalBytes: Long?,
    /** URL de la página del vídeo/pista elegida como fuente de audio. */
    val resolvedSourceUrl: String?,
    /** URI `content://` del archivo final, una vez guardado. */
    val outputUri: String?,
    val errorMessage: String?,
    val workRequestId: String?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
) {
    /** Progreso 0..1, o `null` si se desconoce el tamaño total. */
    val progress: Float?
        get() = totalBytes?.takeIf { it > 0 }?.let { (bytesDownloaded.toFloat() / it).coerceIn(0f, 1f) }

    val isActive: Boolean get() = status in DownloadStatus.ACTIVE
}

/** Metadatos que se incrustarán en el archivo descargado. */
data class TrackMetadata(
    val title: String,
    val artist: String,
    val album: String?,
    val albumArtist: String?,
    val year: Int?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val genre: String?,
    val durationMs: Long?,
    val isrc: String?,
    /** Carátula en la mayor resolución disponible. */
    val artworkUrl: String?,
)

enum class DownloadStatus {
    QUEUED,
    RESOLVING_METADATA,
    SEARCHING_SOURCE,
    DOWNLOADING,
    TAGGING,
    SCANNING,
    COMPLETED,
    FAILED,
    CANCELLED;

    companion object {
        val ACTIVE = setOf(QUEUED, RESOLVING_METADATA, SEARCHING_SOURCE, DOWNLOADING, TAGGING, SCANNING)
    }
}
