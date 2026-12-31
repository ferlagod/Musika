package com.ferlagod.musika.domain.backup

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Nombres de las copias automáticas y cuáles sobran. */
object AutoBackupFiles {
    const val KEEP = 7

    // Ordenar por nombre es ordenar por fecha
    private val FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss", Locale.ROOT)
    private val OWN = Regex("""musika-auto-\d{4}-\d{2}-\d{2}-\d{6}\.json""")

    fun name(at: LocalDateTime): String = "musika-auto-${FORMAT.format(at)}.json"

    /** Las más antiguas de las nuestras; cualquier otro archivo de la carpeta no se toca. */
    fun toDelete(names: Collection<String>, keep: Int = KEEP): List<String> =
        names.filter(OWN::matches).sortedDescending().drop(keep)
}
