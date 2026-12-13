package com.ferlagod.musika.data.tags

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Canciones que el completado de etiquetas ya revisó, con la fecha de modificación que tenían.
 * En la siguiente pasada se saltan sin abrir el archivo, salvo que haya cambiado desde entonces
 * (se editó, se reemplazó...). Se guarda en un archivo de texto: `id fecha` por línea.
 */
@Singleton
class TagScanMemory @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val file = File(context.filesDir, "tags_checked.txt")

    fun load(): MutableMap<Long, Long> {
        val map = HashMap<Long, Long>()
        try {
            if (file.exists()) {
                file.forEachLine { line ->
                    val id = line.substringBefore(' ').toLongOrNull() ?: return@forEachLine
                    val modified = line.substringAfter(' ', "").toLongOrNull() ?: return@forEachLine
                    map[id] = modified
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo leer la memoria de revisadas", e)
        }
        return map
    }

    fun save(checked: Map<Long, Long>) {
        try {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.bufferedWriter().use { w -> checked.forEach { (id, modified) -> w.append("$id $modified\n") } }
            tmp.renameTo(file)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo guardar la memoria de revisadas", e)
        }
    }

    private companion object {
        const val TAG = "TagScanMemory"
    }
}
