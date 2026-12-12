package com.ferlagod.musika.domain.model

/** Letra de una pista: sincronizada (`.lrc` con marcas de tiempo) o texto plano. */
sealed interface Lyrics {
    data class Synced(val lines: List<LyricLine>) : Lyrics {
        /** Índice de la línea que corresponde a [positionMs], o -1 antes de la primera. */
        fun indexAt(positionMs: Long): Int {
            var lo = 0
            var hi = lines.lastIndex
            var result = -1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (lines[mid].timeMs <= positionMs) {
                    result = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            return result
        }
    }

    data class Plain(val text: String) : Lyrics
}

data class LyricLine(val timeMs: Long, val text: String)
