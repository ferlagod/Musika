package com.ferlagod.musika.domain.model

/**
 * Resumen de los gustos del usuario calculado por el analizador de biblioteca. Es la semilla
 * del motor de recomendaciones de «Descubrir».
 */
data class LibraryProfile(
    val topArtists: List<WeightedName>,
    val topGenres: List<WeightedName>,
    /** Artistas presentes en local (normalizados), para no recomendar lo que ya se tiene. */
    val ownedArtists: Set<String>,
    val totalTracks: Int,
    val generatedAtEpochMs: Long,
)

/** Nombre con un peso combinado de reproducciones y número de pistas en local. */
data class WeightedName(val name: String, val weight: Float)
