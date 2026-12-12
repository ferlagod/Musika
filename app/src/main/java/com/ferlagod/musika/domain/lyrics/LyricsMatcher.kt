package com.ferlagod.musika.domain.lyrics

import java.text.Normalizer
import kotlin.math.abs

/** Letra encontrada en un servicio en línea, ya independiente de su formato de red. */
data class LyricsCandidate(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Long?,
    val synced: String?,
    val plain: String?,
    val instrumental: Boolean = false,
) {
    val hasSynced: Boolean get() = !synced.isNullOrBlank()
    val hasLyrics: Boolean get() = hasSynced || !plain.isNullOrBlank()
    /** Lo que se guarda: la sincronizada si existe; si no, la plana. */
    val content: String? get() = synced?.takeIf { it.isNotBlank() } ?: plain?.takeIf { it.isNotBlank() }
}

/** Datos de la pista local con los que se busca su letra. */
data class LyricsQuery(val title: String, val artist: String, val album: String?, val durationMs: Long)

/**
 * Elige la letra que corresponde a una pista entre los resultados de búsqueda.
 *
 * Puntúa el parecido de título y artista (sin acentos, mayúsculas, signos ni añadidos como
 * «(Remastered 2011)» o «feat. X») y la diferencia de duración; prefiere las sincronizadas. Un
 * resultado con más de [MAX_DURATION_DIFF_MS] de diferencia es otra versión y se descarta.
 */
object LyricsMatcher {
    const val MAX_DURATION_DIFF_MS = 8_000L
    /** Por debajo de esta puntuación no se acepta automáticamente (sí puede elegirse a mano). */
    const val MIN_SCORE = 0.7
    /** Además, el título debe parecerse: mismo artista y duración no bastan para otra canción. */
    const val MIN_TITLE_SIMILARITY = 0.75

    private val bracketed = Regex("""\s*[(\[][^)\]]*(remaster|live|version|versión|edit|mono|stereo|deluxe|bonus|explicit|feat|ft\.|with|en directo|acoustic)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val dashSuffix = Regex("""\s+-\s+.*(remaster|live|version|versión|edit|mono|stereo|en directo).*$""", RegexOption.IGNORE_CASE)
    private val featuring = Regex("""\s+(feat\.?|ft\.|featuring|con|with)\s+.*$""", RegexOption.IGNORE_CASE)
    private val nonAlnum = Regex("""[^\p{L}\p{N}]+""")
    private val diacritics = Regex("""\p{Mn}+""")

    /** Texto comparable: sin acentos, en minúsculas, sin añadidos de versión ni signos. */
    fun normalize(text: String, isArtist: Boolean = false): String {
        var t = text.replace(bracketed, "").replace(dashSuffix, "")
        if (isArtist) t = t.replace(featuring, "")
        t = Normalizer.normalize(t, Normalizer.Form.NFD).replace(diacritics, "")
        t = t.lowercase().replace("&", " and ").replace(nonAlnum, " ").trim()
        return t.removePrefix("the ").trim()
    }

    /** Parecido entre 0 y 1 (1 = iguales tras normalizar). */
    fun similarity(a: String, b: String, isArtist: Boolean = false): Double {
        val x = normalize(a, isArtist)
        val y = normalize(b, isArtist)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        if (x.contains(y) || y.contains(x)) return 0.85
        val tokensX = x.split(' ').toSet()
        val tokensY = y.split(' ').toSet()
        val jaccard = tokensX.intersect(tokensY).size.toDouble() / tokensX.union(tokensY).size
        val lev = 1.0 - levenshtein(x, y).toDouble() / maxOf(x.length, y.length)
        return maxOf(jaccard, lev)
    }

    /** Puntuación de un candidato; null si no puede ser esta pista (duración muy distinta o sin letra). */
    fun score(query: LyricsQuery, c: LyricsCandidate): Double? {
        if (!c.hasLyrics) return null
        val diff = c.durationMs?.takeIf { query.durationMs > 0 }?.let { abs(it - query.durationMs) }
        if (diff != null && diff > MAX_DURATION_DIFF_MS) return null
        val title = similarity(query.title, c.title)
        val artist = similarity(query.artist, c.artist, isArtist = true)
        val duration = when {
            diff == null -> 0.5
            diff <= 2_000 -> 1.0
            else -> 1.0 - (diff - 2_000).toDouble() / (MAX_DURATION_DIFF_MS - 2_000)
        }
        val album = if (query.album != null && c.album != null && similarity(query.album, c.album) > 0.8) 0.05 else 0.0
        val synced = if (c.hasSynced) 0.05 else 0.0
        return 0.5 * title + 0.3 * artist + 0.15 * duration + album + synced
    }

    /** Candidatos ordenados de mejor a peor (solo los compatibles). */
    fun rank(query: LyricsQuery, candidates: List<LyricsCandidate>): List<LyricsCandidate> =
        candidates.mapNotNull { c -> score(query, c)?.let { c to it } }
            .sortedByDescending { it.second }
            .map { it.first }

    /** El mejor candidato si es lo bastante fiable para guardarlo sin preguntar. */
    fun best(query: LyricsQuery, candidates: List<LyricsCandidate>): LyricsCandidate? =
        candidates.mapNotNull { c -> score(query, c)?.let { c to it } }
            .filter { (c, score) -> score >= MIN_SCORE && similarity(query.title, c.title) >= MIN_TITLE_SIMILARITY }
            .maxByOrNull { it.second }
            ?.first

    private fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }
}
