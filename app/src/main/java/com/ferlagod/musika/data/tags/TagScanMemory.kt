package com.ferlagod.musika.data.tags

import android.content.Context
import android.util.Log
import com.ferlagod.musika.domain.tags.BulkTagsProgress
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Canciones que el completado de etiquetas ya revisó, con su fecha de modificación, versión de
 * reglas y resultado (`C` completa / `N` no encontrada / `U` ilegible).
 *
 * Permite:
 * - Saltar en 0 ms las canciones completas sin abrir el archivo.
 * - Reintentar únicamente las marcadas como `N` (no encontradas) desde Ajustes sin reescanear toda
 *   la biblioteca.
 * - Mostrar en Ajustes el resumen de la última pasada aunque se detuviera a medias.
 */
@Singleton
class TagScanMemory @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val file = File(context.filesDir, "tags_checked.txt")
    private val lastRunFile = File(context.filesDir, "tags_last_run.txt")

    enum class Status(val code: String) {
        COMPLETE("C"),
        NOT_FOUND("N"),
        /** No se puede leer (dañado, sin audio): reintentar no lo arregla; si el archivo cambia, se vuelve a mirar. */
        UNREADABLE("U"),
        ;

        companion object {
            /** Las líneas antiguas (v1/v2) sin columna de estado se tratan como completas, no como «sin encontrar». */
            fun parse(token: String?): Status = entries.firstOrNull { it.code == token } ?: COMPLETE
        }
    }

    data class Entry(val modified: Long, val version: Int, val status: Status)

    private val _notFoundCount = MutableStateFlow(0)
    /** Número actual de canciones recordadas como «sin encontrar», para mostrar el botón de reintento. */
    val notFoundCount: StateFlow<Int> = _notFoundCount.asStateFlow()

    private val _unreadableIds = MutableStateFlow<Set<Long>>(emptySet())
    /** Canciones que no se pudieron leer (posibles archivos dañados), para revisarlas y borrarlas. */
    val unreadableIds: StateFlow<Set<Long>> = _unreadableIds.asStateFlow()

    init {
        publishCounts(readFromDisk())
    }

    fun load(): MutableMap<Long, Entry> {
        val map = readFromDisk()
        publishCounts(map)
        return map
    }

    private fun readFromDisk(): HashMap<Long, Entry> {
        val map = HashMap<Long, Entry>()
        try {
            if (file.exists()) {
                file.forEachLine { line ->
                    val parts = line.trim().split(' ')
                    val id = parts.getOrNull(0)?.toLongOrNull() ?: return@forEachLine
                    val modified = parts.getOrNull(1)?.toLongOrNull() ?: return@forEachLine
                    val version = parts.getOrNull(2)?.toIntOrNull() ?: 1
                    val status = Status.parse(parts.getOrNull(3))
                    map[id] = Entry(modified, version, status)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo leer la memoria de revisadas", e)
        }
        return map
    }

    private fun publishCounts(map: Map<Long, Entry>) {
        _notFoundCount.value = map.values.count { it.status == Status.NOT_FOUND }
        _unreadableIds.value = map.filterValues { it.status == Status.UNREADABLE }.keys.toSet()
    }

    /** Olvida canciones que ya no existen (p. ej. tras enviarlas a la papelera). */
    fun forget(ids: Set<Long>) {
        val map = load()
        if (map.keys.removeAll(ids)) save(map)
    }

    fun save(checked: Map<Long, Entry>) {
        try {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.bufferedWriter().use { w ->
                checked.forEach { (id, entry) ->
                    w.append("$id ${entry.modified} ${entry.version} ${entry.status.code}\n")
                }
            }
            tmp.renameTo(file)
            publishCounts(checked)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo guardar la memoria de revisadas", e)
        }
    }

    /**
     * Resumen de la última pasada, guardado por el propio worker. WorkManager descarta el progreso
     * al cancelar, así que sin esto «Detenido» no podría decir cuánto se llegó a completar.
     */
    fun saveLastRun(progress: BulkTagsProgress) {
        runCatching {
            lastRunFile.writeText(
                listOf(
                    progress.total, progress.done, progress.found, progress.already, progress.notFound,
                    progress.rateLimited, progress.errors, progress.noAccess, progress.coversFilled,
                    progress.genresFilled, progress.albumsFilled, progress.yearsFilled, progress.unreadable,
                    if (progress.fixingGenres) 1 else 0,
                ).joinToString(" "),
            )
        }.onFailure { Log.w(TAG, "No se pudo guardar el resumen de la última pasada", it) }
    }

    fun loadLastRun(): BulkTagsProgress? = runCatching {
        if (!lastRunFile.exists()) return null
        val v = lastRunFile.readText().trim().split(' ').map { it.toInt() }
        if (v.size < 12) return null
        BulkTagsProgress(
            total = v[0], done = v[1], found = v[2], already = v[3], notFound = v[4], rateLimited = v[5],
            errors = v[6], noAccess = v[7], coversFilled = v[8], genresFilled = v[9], albumsFilled = v[10],
            yearsFilled = v[11], unreadable = v.getOrElse(12) { 0 },
            fixingGenres = v.getOrElse(13) { 0 } == 1,
        )
    }.getOrNull()

    companion object {
        /**
         * - v1: álbum + carátula vía MusicBrainz/CAA.
         * - v2: añade género rápido por artista (iTunes + herencia local).
         * - v3: añade respaldo iTunes HD para carátulas/álbumes, herencia local de carátula/año y normalización de géneros.
         */
        const val CURRENT_VERSION = 3
        private const val TAG = "TagScanMemory"
    }
}
