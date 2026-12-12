package com.ferlagod.musika.domain.model

/** Agrupaciones de la biblioteca local derivadas de [LocalTrack]. */

data class Album(
    /** [LocalTrack.albumKey]: nombre + artista de álbum. */
    val id: Long,
    val title: String,
    val artist: String,
    val year: Int?,
    val trackCount: Int,
    val durationMs: Long,
    /** URI de carátula de MediaStore (`content://media/external/audio/albumart/<id>`), para Android Auto. */
    val artworkUri: String?,
    /** URI de una pista del álbum: la UI extrae de ella la carátula incrustada. */
    val coverTrackUri: String,
)

data class Artist(
    val id: Long,
    val name: String,
    val albumCount: Int,
    val trackCount: Int,
)

data class Genre(
    val name: String,
    val trackCount: Int,
)

/**
 * Nodo del explorador de carpetas. Representa una carpeta real del almacenamiento;
 * [trackCount] cuenta solo las pistas directamente dentro, [totalTrackCount] incluye subcarpetas.
 */
data class MusicFolder(
    val volumeName: String,
    /** Ruta relativa sin barra final, p. ej. `Music/Rock`. Vacía para la raíz del volumen. */
    val path: String,
    val name: String,
    val subfolders: List<MusicFolder>,
    val trackCount: Int,
    val totalTrackCount: Int,
    /** Fecha de modificación más reciente de sus pistas (subcarpetas incluidas), en segundos. */
    val lastModifiedEpochSec: Long = 0,
)
