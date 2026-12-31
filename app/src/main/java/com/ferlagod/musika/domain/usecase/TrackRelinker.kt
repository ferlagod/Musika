package com.ferlagod.musika.domain.usecase

import com.ferlagod.musika.domain.backup.TrackRef
import com.ferlagod.musika.domain.backup.TrackResolver
import com.ferlagod.musika.domain.backup.TrackTable.Companion.toRef
import com.ferlagod.musika.domain.model.LocalTrack

/** Lo que se sabe de una pista para reconocerla aunque su id de MediaStore cambie. */
data class KnownTrack(val ref: TrackRef, val volume: String)

fun LocalTrack.toKnown() = KnownTrack(toRef(), volumeName)

/**
 * Decide qué ids guardados (favoritas, listas, colas, historial) hay que cambiar para que sigan
 * apuntando a la misma canción. Los ids de MediaStore solo valen mientras no se rehaga su base de
 * datos: en otro móvil, el mismo id es otra canción.
 */
object TrackRelinker {
    /**
     * @param known datos guardados de cada id.
     * @param referenced ids que usan los datos del usuario.
     * @param idsStillValid false si MediaStore se ha rehecho o es otro móvil: ningún id es de fiar.
     * @return cambios `id guardado → id nuevo`. Un id negativo marca una canción que aún no está: así
     *   nunca apunta a otra, y se enlaza en cuanto aparezca.
     */
    fun plan(
        known: Map<Long, KnownTrack>,
        referenced: Set<Long>,
        library: List<LocalTrack>,
        idsStillValid: Boolean,
    ): Map<Long, Long> {
        val byId = library.associateBy { it.id }
        val candidates = referenced.filter { it in known && (!idsStillValid || it !in byId) }
        if (candidates.isEmpty()) return emptyMap()
        val resolver by lazy { TrackResolver(library) }
        val byPath by lazy { library.associateBy { it.volumeName to pathOf(it) } }
        var nextPlaceholder = minOf(0L, referenced.min(), known.keys.min()) - 1
        val changes = LinkedHashMap<Long, Long>()
        for (id in candidates) {
            val track = known.getValue(id)
            val samePlace = byPath[track.volume to track.ref.path.lowercase()]
            val target = when {
                samePlace != null -> samePlace.id
                // Mismo móvil: puede ser una tarjeta sin montar. No se cambia por otra copia parecida
                idsStillValid && id > 0 -> continue
                else -> resolver.resolve(track.ref)?.id ?: if (id < 0) continue else nextPlaceholder--
            }
            if (target != id) changes[id] = target
        }
        return changes
    }

    private fun pathOf(t: LocalTrack) = (t.relativePath + t.displayName).lowercase()
}
