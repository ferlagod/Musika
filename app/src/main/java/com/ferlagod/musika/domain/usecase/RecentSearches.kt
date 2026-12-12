package com.ferlagod.musika.domain.usecase

/** Historial de búsquedas recientes: la más nueva primero, sin repetidas y con un máximo. */
object RecentSearches {
    const val MAX = 10

    fun push(history: List<String>, query: String, max: Int = MAX): List<String> {
        val q = query.trim().replace('\n', ' ')
        if (q.isEmpty()) return history
        return (listOf(q) + history.filterNot { it.equals(q, ignoreCase = true) }).take(max)
    }
}
