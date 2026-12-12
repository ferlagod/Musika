package com.ferlagod.musika.domain.model

/**
 * Lista de reproducción guardada, ya resuelta: las pistas que han desaparecido del almacenamiento
 * se omiten de [tracks] y se cuentan en [missingCount].
 */
data class Playlist(
    val id: Long,
    val name: String,
    val tracks: List<LocalTrack>,
    val missingCount: Int,
    val updatedAtEpochMs: Long,
)
