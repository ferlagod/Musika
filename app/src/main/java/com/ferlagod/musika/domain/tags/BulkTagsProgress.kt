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
    /** Encontradas pero no se pudieron guardar: el archivo queda fuera de la carpeta concedida. */
    val noAccess: Int = 0,
    /** Archivos que no se pueden leer: dañados o sin audio (p. ej. descargas a medias). */
    val unreadable: Int = 0,
    val coversFilled: Int = 0,
    val genresFilled: Int = 0,
    val albumsFilled: Int = 0,
    val yearsFilled: Int = 0,
    /** Pasada de «Corregir géneros guardados como código», no de completado normal. */
    val fixingGenres: Boolean = false,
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
    fun recordNoAccess(): BulkTagsProgress = copy(done = done + 1, noAccess = noAccess + 1)
    fun recordUnreadable(): BulkTagsProgress = copy(done = done + 1, unreadable = unreadable + 1)
}

/** Estado visible en Ajustes para «Completar información y carátulas». */
sealed interface BulkTagsState {
    data object Idle : BulkTagsState
    /** [waiting]: en cola, todavía sin empezar (normalmente porque no hay conexión). */
    data class Running(val progress: BulkTagsProgress, val waiting: Boolean = false) : BulkTagsState
    /** [offline]: se detuvo por errores de red seguidos. [cancelled]: lo paró el usuario o el sistema. */
    data class Finished(
        val progress: BulkTagsProgress,
        val offline: Boolean = false,
        val cancelled: Boolean = false,
    ) : BulkTagsState
}
