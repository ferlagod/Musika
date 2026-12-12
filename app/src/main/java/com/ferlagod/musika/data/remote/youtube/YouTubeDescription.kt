package com.ferlagod.musika.data.remote.youtube

/**
 * Lee el álbum y el año de las descripciones que YouTube genera para las canciones de los sellos:
 *
 * ```
 * Provided to YouTube by Sello
 *
 * Título · Artista
 *
 * Álbum
 *
 * ℗ 1990 Sello
 *
 * Released on: 1990-05-01
 * ```
 */
object YouTubeDescription {

    data class Info(val album: String?, val year: Int?)

    private val released = Regex("""Released on:\s*(\d{4})""")
    private val phonogram = Regex("""[℗©]\s*(\d{4})""")

    fun parse(description: String?): Info? {
        val text = description?.let(::toPlainText)?.trim() ?: return null
        if (!text.startsWith("Provided to YouTube by")) return null
        val paragraphs = text.split(Regex("""\n\s*\n""")).map { it.trim() }.filter { it.isNotEmpty() }
        val album = paragraphs.getOrNull(2)?.takeIf { p ->
            '\n' !in p && p.first() !in "℗©" && !p.startsWith("Released on") && !p.startsWith("Auto-generated")
        }
        // El año del ℗ es el de la grabación original; «Released on» suele ser la edición digital.
        val year = (phonogram.find(text) ?: released.find(text))?.groupValues?.get(1)?.toIntOrNull()
        return Info(album, year)
    }

    /** NewPipe puede devolver la descripción en HTML (`<br>`, enlaces, entidades). */
    private fun toPlainText(raw: String): String = raw
        .replace("\r", "")
        .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("""<[^>]+>"""), "")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&nbsp;", " ").replace("&amp;", "&")
}
