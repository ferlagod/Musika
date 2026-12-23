package com.ferlagod.musika.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import kotlin.random.Random

/**
 * Orden aleatorio del reproductor que, al cargar una lista nueva, pone primero la pista por la que
 * se empieza. El de ExoPlayer la deja en un punto al azar del orden: lo que va antes no sonaría y
 * lo de después incluye canciones ya oídas. Quitar e insertar conservan el orden relativo.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class StartFirstShuffleOrder private constructor(private val inner: ShuffleOrder) : ShuffleOrder by inner {

    constructor() : this(DefaultShuffleOrder(0, Random.nextLong()))

    /** Restaura un orden guardado: [shuffled] son índices de la lista en el orden en que suenan. */
    constructor(shuffled: IntArray) : this(DefaultShuffleOrder(shuffled, Random.nextLong()))

    override fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): ShuffleOrder =
        StartFirstShuffleOrder(inner.cloneAndInsert(insertionIndex, insertionCount))

    override fun cloneAndRemove(indexFrom: Int, indexToExclusive: Int): ShuffleOrder =
        StartFirstShuffleOrder(inner.cloneAndRemove(indexFrom, indexToExclusive))

    override fun cloneAndClear(): ShuffleOrder = StartFirstShuffleOrder(inner.cloneAndClear())

    override fun cloneAndMove(indexFrom: Int, indexToExclusive: Int, newIndexFrom: Int): ShuffleOrder =
        StartFirstShuffleOrder(inner.cloneAndMove(indexFrom, indexToExclusive, newIndexFrom))

    override fun cloneAndSet(insertionCount: Int, startIndex: Int): ShuffleOrder =
        StartFirstShuffleOrder(DefaultShuffleOrder(startingWith(insertionCount, startIndex), Random.nextLong()))

    companion object {
        /** Permutación al azar de `0 until count` con [first] delante (si es un índice válido). */
        fun startingWith(count: Int, first: Int): IntArray {
            val rest = (0 until count).filter { it != first }.shuffled()
            return (if (first in 0 until count) listOf(first) + rest else rest).toIntArray()
        }

        /** Índices de la lista en el orden en que suenan con aleatorio. */
        fun playOrder(timeline: Timeline): List<Int> {
            val order = ArrayList<Int>(timeline.windowCount)
            var i = timeline.getFirstWindowIndex(true)
            while (i != C.INDEX_UNSET && order.size < timeline.windowCount) {
                order.add(i)
                i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
            }
            return order
        }
    }
}
