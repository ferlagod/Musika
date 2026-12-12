package com.ferlagod.musika.domain.lyrics

/** Recuento de la descarga de letras de toda la biblioteca. */
data class BulkLyricsProgress(
    val total: Int = 0,
    val done: Int = 0,
    /** Descargadas en esta pasada. */
    val found: Int = 0,
    /** Ya tenían letra y no se han tocado. */
    val already: Int = 0,
    val notFound: Int = 0,
    val errors: Int = 0,
) {
    enum class Outcome { FOUND, ALREADY, NOT_FOUND, ERROR }

    val percent: Int get() = if (total <= 0) 0 else (done * 100 / total).coerceIn(0, 100)

    /** Canciones que han pasado por LRCLIB (sin contar las que ya tenían letra). */
    val searched: Int get() = found + notFound + errors

    fun record(outcome: Outcome): BulkLyricsProgress = when (outcome) {
        Outcome.FOUND -> copy(done = done + 1, found = found + 1)
        Outcome.ALREADY -> copy(done = done + 1, already = already + 1)
        Outcome.NOT_FOUND -> copy(done = done + 1, notFound = notFound + 1)
        Outcome.ERROR -> copy(done = done + 1, errors = errors + 1)
    }
}

/** Estado visible en Ajustes. */
sealed interface BulkLyricsState {
    data object Idle : BulkLyricsState
    data class Running(val progress: BulkLyricsProgress) : BulkLyricsState
    /** [offline]: se detuvo por errores de red seguidos. [cancelled]: lo paró el usuario. */
    data class Finished(val progress: BulkLyricsProgress, val offline: Boolean = false, val cancelled: Boolean = false) : BulkLyricsState
}
