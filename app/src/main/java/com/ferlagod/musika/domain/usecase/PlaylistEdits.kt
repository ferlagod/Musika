package com.ferlagod.musika.domain.usecase

/**
 * Operaciones puras sobre la lista de IDs de una playlist (Kotlin puro, testeable en JVM).
 *
 * Una lista guarda todas sus pistas, también las que hoy no se ven (borradas del móvil u ocultas por
 * los filtros de la biblioteca). Estas funciones editan lo visible sin perder lo demás.
 */
object PlaylistEdits {

    /** Nombre libre: si «Rock» ya existe, «Rock (2)», «Rock (3)»... Sin distinguir mayúsculas. */
    fun uniqueName(wanted: String, existing: Collection<String>, fallback: String = "Lista"): String {
        val base = wanted.trim().ifEmpty { fallback }
        val taken = existing.mapTo(HashSet()) { it.trim().lowercase() }
        if (base.lowercase() !in taken) return base
        var n = 2
        while ("$base ($n)".lowercase() in taken) n++
        return "$base ($n)"
    }

    /** Añade al final las pistas que aún no están (y sin repetir las que llegan duplicadas). */
    fun append(current: List<Long>, toAdd: List<Long>): List<Long> {
        val present = current.toHashSet()
        val fresh = toAdd.filter { present.add(it) }
        return current + fresh
    }

    /** Quita todas las apariciones de [toRemove]. */
    fun removeAll(current: List<Long>, toRemove: Collection<Long>): List<Long> {
        val set = toRemove.toHashSet()
        return current.filterNot { it in set }
    }

    /**
     * Aplica el nuevo orden de las pistas visibles ([visibleOrder], tal y como quedó tras arrastrar)
     * dejando las ocultas en su sitio. Admite pistas repetidas: cada aparición cuenta por separado.
     * Si [visibleOrder] no es una permutación de lo visible, devuelve [current] sin cambios.
     */
    fun applyVisibleOrder(current: List<Long>, visibleOrder: List<Long>): List<Long> {
        val remaining = HashMap<Long, Int>()
        for (id in visibleOrder) remaining[id] = (remaining[id] ?: 0) + 1
        val pending = HashMap(remaining)
        val next = visibleOrder.iterator()
        val out = ArrayList<Long>(current.size)
        for (id in current) {
            val left = pending[id] ?: 0
            if (left > 0 && next.hasNext()) {
                pending[id] = left - 1
                out += next.next()
            } else {
                out += id
            }
        }
        // Debe haberse consumido exactamente lo visible
        return if (pending.values.all { it == 0 } && !next.hasNext()) out else current
    }

    /** Mueve el elemento de [from] a [to] (índices sobre la lista visible). */
    fun <T> move(list: List<T>, from: Int, to: Int): List<T> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        return list.toMutableList().apply { add(to, removeAt(from)) }
    }
}
