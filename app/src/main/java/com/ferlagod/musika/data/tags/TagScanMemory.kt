package com.ferlagod.musika.data.tags

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Canciones que el completado de etiquetas ya revisó, con su fecha de modificación, versión de
 * reglas y resultado (`C` completa / `N` no encontrada).
 *
 * Permite:
 * - Saltar en 0 ms las canciones completas sin abrir el archivo.
 * - Reintentar únicamente las marcadas como `N` (no encontradas) desde Ajustes sin reescanear toda
 *   la biblioteca.
 */
@Singleton
class TagScanMemory @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val file = File(context.filesDir, "tags_checked.txt")

    enum class Status(val code: String) {
        COMPLETE("C"),
        NOT_FOUND("N"),
        ;

        companion object {
            /** Las líneas antiguas (v1/v2) sin columna de estado se tratan como completas, no como «sin encontrar». */
            fun parse(token: String?): Status = if (token == NOT_FOUND.code) NOT_FOUND else COMPLETE
        }
    }

    data class Entry(val modified: Long, val version: Int, val status: Status)

    private val _notFoundCount = MutableStateFlow(countNotFoundFromDisk())
    /** Número actual de canciones recordadas como «sin encontrar», para mostrar el botón de reintento. */
    val notFoundCount: StateFlow<Int> = _notFoundCount.asStateFlow()

    fun load(): MutableMap<Long, Entry> {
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
        _notFoundCount.value = map.values.count { it.status == Status.NOT_FOUND }
        return map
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
            _notFoundCount.value = checked.values.count { it.status == Status.NOT_FOUND }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo guardar la memoria de revisadas", e)
        }
    }

    /** Borra únicamente las canciones recordadas como «sin encontrar» para reintentarlas. */
    fun clearNotFound(): Int {
        val map = load()
        val before = map.size
        map.entries.removeAll { it.value.status == Status.NOT_FOUND }
        val removed = before - map.size
        if (removed > 0) save(map)
        return removed
    }

    private fun countNotFoundFromDisk(): Int {
        if (!file.exists()) return 0
        var count = 0
        runCatching {
            file.forEachLine { line ->
                val parts = line.trim().split(' ')
                if (parts.size >= 4 && Status.parse(parts.getOrNull(3)) == Status.NOT_FOUND) count++
            }
        }
        return count
    }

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
