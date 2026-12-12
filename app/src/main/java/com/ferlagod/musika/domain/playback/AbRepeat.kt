package com.ferlagod.musika.domain.playback

/**
 * Repetición A-B dentro de la pista actual. Se marca en dos pasos: el primero fija A y el segundo B.
 * Con los dos puntos, al llegar a B la reproducción vuelve a A.
 */
data class AbRepeat(val startMs: Long? = null, val endMs: Long? = null) {
    /** Hay un tramo completo que se está repitiendo. */
    val isActive: Boolean get() = startMs != null && endMs != null
    /** Solo está marcado A: falta B. */
    val awaitingEnd: Boolean get() = startMs != null && endMs == null

    /**
     * Marca el siguiente punto en [positionMs]. Si B quedaría antes de A (o demasiado cerca), se
     * intercambian o se ignora la pulsación; con el tramo completo, vuelve a empezar desde A.
     */
    fun mark(positionMs: Long): AbRepeat {
        val pos = positionMs.coerceAtLeast(0)
        return when {
            startMs == null || endMs != null -> AbRepeat(startMs = pos)
            pos - startMs >= MIN_LENGTH_MS -> copy(endMs = pos)
            startMs - pos >= MIN_LENGTH_MS -> AbRepeat(startMs = pos, endMs = startMs)
            else -> this
        }
    }

    /** Hay que volver a A: la posición alcanzó B. */
    fun shouldLoop(positionMs: Long): Boolean = isActive && positionMs >= endMs!!

    /** Fracciones (0..1) de A y B sobre [durationMs], para dibujarlas en la barra. */
    fun fractions(durationMs: Long): Pair<Float, Float?>? {
        val a = startMs ?: return null
        if (durationMs <= 0) return null
        return (a.toFloat() / durationMs).coerceIn(0f, 1f) to endMs?.let { (it.toFloat() / durationMs).coerceIn(0f, 1f) }
    }

    companion object {
        val None = AbRepeat()
        /** Tramo mínimo: por debajo, el salto continuo sonaría a error. */
        const val MIN_LENGTH_MS = 1_000L
    }
}
