package com.ferlagod.musika.domain.model

/**
 * Una de las colas de reproducción independientes (estilo Musicolet).
 *
 * Cada cola recuerda su pista actual y el milisegundo exacto en que se pausó, de modo que al
 * cambiar de cola la reproducción se reanuda donde se dejó.
 */
data class PlaybackQueue(
    val id: Long,
    val name: String,
    /** Posición de la cola en el selector (0 ..< [MAX_QUEUES]). */
    val slot: Int,
    /** IDs de [LocalTrack] en orden de reproducción; puede contener repetidos. */
    val trackIds: List<Long>,
    val currentIndex: Int,
    val positionMs: Long,
    val repeatMode: RepeatMode,
    val shuffleEnabled: Boolean,
    val updatedAtEpochMs: Long,
    /** Con aleatorio, posiciones de [trackIds] en el orden en que suenan; null si no se guardó. */
    val shuffleOrder: List<Int>? = null,
) {
    val currentTrackId: Long? get() = trackIds.getOrNull(currentIndex)
    val isEmpty: Boolean get() = trackIds.isEmpty()

    companion object {
        const val MAX_QUEUES = 10
    }
}

enum class RepeatMode { OFF, ONE, ALL }

/**
 * Cola resuelta para la UI: cada ID ya convertido en su [LocalTrack]. Las pistas que han
 * desaparecido del almacenamiento se omiten de [tracks] y se cuentan en [missingCount].
 */
data class ResolvedQueue(
    val queue: PlaybackQueue,
    val tracks: List<LocalTrack>,
    val missingCount: Int,
)
