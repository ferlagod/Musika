package com.ferlagod.musika.data.lyrics

import com.ferlagod.musika.domain.model.LyricLine
import com.ferlagod.musika.domain.model.Lyrics

/**
 * Parser de letras `.lrc`. Admite:
 * - varias marcas por línea: `[00:12.00][01:30.50]Estribillo`
 * - centésimas, milésimas o sin fracción: `[1:02]`, `[01:02.5]`, `[01:02.345]`
 * - `[offset:+250]` (ms; positivo adelanta la letra, como en el estándar)
 * - marcas por palabra del formato «enhanced» (`<00:12.30>`), que se eliminan
 * - etiquetas de cabecera (`[ar:...]`, `[ti:...]`), que se ignoran
 *
 * Si no hay ninguna marca de tiempo válida, el contenido se devuelve como letra plana.
 */
object LrcParser {
    private val timeTag = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val wordTag = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")
    private val offsetTag = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val headerTag = Regex("""^\[[a-zA-Z]+:.*]$""")

    fun parse(content: String): Lyrics? {
        val text = content.removePrefix("\uFEFF")
        val offset = offsetTag.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val lines = mutableListOf<LyricLine>()

        for (raw in text.lineSequence()) {
            val line = raw.trim()
            var pos = 0
            val times = mutableListOf<Long>()
            while (true) {
                val m = timeTag.matchAt(line, pos) ?: break
                times += toMs(m.groupValues[1], m.groupValues[2], m.groupValues[3])
                pos = m.range.last + 1
            }
            if (times.isEmpty()) continue
            val lyric = wordTag.replace(line.substring(pos), "").trim()
            times.forEach { lines += LyricLine((it - offset).coerceAtLeast(0), lyric) }
        }

        if (lines.isNotEmpty()) return Lyrics.Synced(lines.sortedBy { it.timeMs })

        val plain = text.lineSequence()
            .filterNot { headerTag.matches(it.trim()) }
            .joinToString("\n")
            .trim()
        return plain.takeIf { it.isNotEmpty() }?.let { Lyrics.Plain(it) }
    }

    private fun toMs(min: String, sec: String, frac: String): Long {
        val fracMs = when (frac.length) {
            0 -> 0L
            1 -> frac.toLong() * 100
            2 -> frac.toLong() * 10
            else -> frac.take(3).toLong()
        }
        return min.toLong() * 60_000 + sec.toLong() * 1_000 + fracMs
    }
}
