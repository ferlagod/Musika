package com.ferlagod.musika.domain.model

/** Nombre (artista o género) con un peso relativo entre 0 y 1. */
data class WeightedName(val name: String, val weight: Float)
