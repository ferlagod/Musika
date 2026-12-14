package com.ferlagod.musika.domain.tags

/** Recuento y desglose del completado de etiquetas y carátulas de toda la biblioteca. */
data class BulkTagsProgress(
    val total: Int = 0,
    val done: Int = 0,
    /** Canciones modificadas en esta pasada. */
    val found: Int = 0,
    /** Ya estaban completas y no se tocaron. */
    val already: Int = 0,
    val notFound: Int = 0,
    /** Pendientes por límite temporal de red (se reintentan automáticamente en la siguiente pasada). */
    val rateLimited: Int = 0,
    val errors: Int = 0,
    val coversFilled: Int = 0,
    val genresFilled: Int = 0,
    val albumsFilled: Int = 0,
    val yearsFilled: Int = 0,
) {
    val percent: Int get() = if (total <= 0) 0 else (done * 100 / total).coerceIn(0, 100)

    fun recordFilled(
        cover: Boolean = false,
        genre: Boolean = false,
        album: Boolean = false,
        year: Boolean = false,
    ): BulkTagsProgress = copy(
        done = done + 1,
        found = found + 1,
        coversFilled = coversFilled + if (cover) 1 else 0,
        genresFilled = genresFilled + if (genre) 1 else 0,
        albumsFilled = albumsFilled + if (album) 1 else 0,
        yearsFilled = yearsFilled + if (year) 1 else 0,
    )

    fun recordAlready(): BulkTagsProgress = copy(done = done + 1, already = already + 1)
    fun recordNotFound(): BulkTagsProgress = copy(done = done + 1, notFound = notFound + 1)
    fun recordRateLimited(): BulkTagsProgress = copy(done = done + 1, rateLimited = rateLimited + 1)
    fun recordError(): BulkTagsProgress = copy(done = done + 1, errors = errors + 1)
}

/** Estado visible en Ajustes para «Completar información y carátulas». */
sealed interface BulkTagsState {
    data object Idle : BulkTagsState
    data class Running(val progress: BulkTagsProgress) : BulkTagsState
    /** [offline]: se detuvo por errores de red seguidos. [cancelled]: lo paró el usuario. */
    data class Finished(
        val progress: BulkTagsProgress,
        val offline: Boolean = false,
        val cancelled: Boolean = false,
    ) : BulkTagsState
}
