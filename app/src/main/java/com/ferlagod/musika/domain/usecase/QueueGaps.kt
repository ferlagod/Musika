package com.ferlagod.musika.domain.usecase

/**
 * Pistas de una cola que ahora mismo no se encuentran (tarjeta SD sin montar, biblioteca aún
 * escaneándose...). El reproductor no puede cargarlas, pero tampoco deben borrarse de la cola
 * guardada: aquí se recuerda dónde iban para volver a ponerlas en su sitio.
 *
 * @property original la cola tal y como estaba guardada, con las que faltan.
 * @property missing ids de [original] que no se pudieron cargar.
 */
data class QueueGaps(val original: List<Long>, val missing: Set<Long>) {

    /**
     * @property ids la lista completa, con las que faltan en su sitio.
     * @property positions para cada pista de la lista de partida, su posición en [ids].
     */
    class Merged(val ids: List<Long>, val positions: IntArray) {
        /** Posición en la lista completa de la pista [index] de la lista reproducible. */
        fun indexOf(index: Int): Int = positions.getOrElse(index) { index.coerceAtLeast(0) }

        /** Orden aleatorio de la lista reproducible, llevado a la completa; las que faltan, al final. */
        fun shuffleOrder(order: List<Int>): List<Int> {
            val mapped = order.map(::indexOf)
            val used = mapped.toHashSet()
            return mapped + ids.indices.filter { it !in used }
        }
    }

    /**
     * Combina [current] (lo que hay en el reproductor, quizá ya editado) con las que faltan: cada
     * una va detrás de la pista que tenía delante o, si esa se quitó, de la anterior que siga.
     */
    fun merge(current: List<Long>): Merged {
        if (missing.isEmpty() || current.isEmpty()) return Merged(current, IntArray(current.size) { it })
        val present = occurrences(current).toHashSet()
        val survivors = original.filter { it !in missing }
        val survivorKeys = occurrences(survivors)
        // Huecos agrupados por la pista tras la que van (null = al principio)
        val after = HashMap<Occurrence?, MutableList<Long>>()
        var anchor: Occurrence? = null
        var next = 0
        for (id in original) {
            if (id in missing) {
                after.getOrPut(anchor) { mutableListOf() } += id
            } else {
                survivorKeys[next++].let { if (it in present) anchor = it }
            }
        }
        val ids = ArrayList<Long>(current.size + missing.size)
        val positions = IntArray(current.size)
        after[null]?.let(ids::addAll)
        occurrences(current).forEachIndexed { i, key ->
            positions[i] = ids.size
            ids += key.id
            after[key]?.let(ids::addAll)
        }
        return Merged(ids, positions)
    }

    /** Una misma pista puede repetirse en la cola: se distingue por qué aparición es. */
    private data class Occurrence(val id: Long, val number: Int)

    private fun occurrences(list: List<Long>): List<Occurrence> {
        val seen = HashMap<Long, Int>()
        return list.map { id -> Occurrence(id, seen.merge(id, 1, Int::plus)!!) }
    }

    companion object {
        /** Los huecos de [ids] según las pistas que existen; null si no falta ninguna. */
        fun of(ids: List<Long>, existing: Set<Long>): QueueGaps? =
            ids.filterTo(HashSet()) { it !in existing }.takeIf { it.isNotEmpty() }?.let { QueueGaps(ids, it) }
    }
}
