package com.ferlagod.musika.data.tags

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Canciones que el completado de etiquetas ya revisó, con su fecha de modificación y la versión de
 * reglas usada. En la siguiente pasada se saltan sin abrir el archivo, salvo que hayan cambiado o
 * pertenezcan a una versión anterior (p. ej. v1 antes de incluir la pasada rápida de géneros).
 * Se guarda en un archivo de texto: `id fecha version` por línea.
 */
@Singleton
class TagScanMemory @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val file = File(context.filesDir, "tags_checked.txt")

    data class Entry(val modified: Long, val version: Int)

    fun load(): MutableMap<Long, Entry> {
        val map = HashMap<Long, Entry>()
        try {
            if (file.exists()) {
                file.forEachLine { line ->
                    val parts = line.trim().split(' ')
                    val id = parts.getOrNull(0)?.toLongOrNull() ?: return@forEachLine
                    val modified = parts.getOrNull(1)?.toLongOrNull() ?: return@forEachLine
                    val version = parts.getOrNull(2)?.toIntOrNull() ?: 1
                    map[id] = Entry(modified, version)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo leer la memoria de revisadas", e)
        }
        return map
    }

    fun save(checked: Map<Long, Entry>) {
        try {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.bufferedWriter().use { w ->
                checked.forEach { (id, entry) -> w.append("$id ${entry.modified} ${entry.version}\n") }
            }
            tmp.renameTo(file)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo guardar la memoria de revisadas", e)
        }
    }

    companion object {
        /** v1: álbum + carátula. v2: incluye pasada rápida de género musical por artista. */
        const val CURRENT_VERSION = 2
        private const val TAG = "TagScanMemory"
    }
}
