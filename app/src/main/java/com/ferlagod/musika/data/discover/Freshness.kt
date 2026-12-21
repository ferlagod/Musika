package com.ferlagod.musika.data.discover

import com.ferlagod.musika.data.local.db.entity.DiscoverImpressionEntity
import com.ferlagod.musika.data.local.db.entity.DiscoveredItemEntity
import com.ferlagod.musika.data.local.db.entity.DiscoveredItemType

/**
 * Renueva las recomendaciones: lo que ya ha salido varios días sin que lo abrieras, escucharas o
 * descargaras baja puestos y, al cabo de [MAX_SHOWN] apariciones, deja de salir una temporada
 * (hasta que su registro caduca). Lo que te interesó se queda donde está.
 */
object Freshness {

    const val MAX_SHOWN = 5
    /** Por cada aparición sin interés, la puntuación se multiplica por esto. */
    const val DECAY = 0.85f
    /** Varias recargas el mismo día cuentan como una sola aparición. */
    const val SAME_VIEW_MS = 12L * 60 * 60 * 1000

    class Result(val rows: List<DiscoveredItemEntity>, val impressions: List<DiscoverImpressionEntity>)

    fun apply(rows: List<DiscoveredItemEntity>, previous: Map<String, DiscoverImpressionEntity>, now: Long): Result {
        val kept = ArrayList<DiscoveredItemEntity>(rows.size)
        val impressions = ArrayList<DiscoverImpressionEntity>(rows.size)
        for (row in rows) {
            val seen = previous[row.key]
            val shown = seen?.timesShown ?: 0
            val engaged = seen?.engaged == true
            // Las listas de un género son pocas y casi fijas: se reordenan, pero no se quitan
            val retirable = row.type == DiscoveredItemType.ARTIST || row.type == DiscoveredItemType.TRACK
            if (!engaged && retirable && shown >= MAX_SHOWN) continue
            val penalty = if (engaged) 1f else pow(DECAY, shown)
            kept += row.copy(score = row.score * penalty)
            impressions += when {
                seen == null -> DiscoverImpressionEntity(row.key, 1, now, now, engaged = false)
                now - seen.lastShownAtEpochMs < SAME_VIEW_MS -> seen
                else -> seen.copy(timesShown = shown + 1, lastShownAtEpochMs = now)
            }
        }
        return Result(kept, impressions)
    }

    private fun pow(base: Float, exp: Int): Float {
        var r = 1f
        repeat(exp) { r *= base }
        return r
    }
}
