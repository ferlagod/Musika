package com.ferlagod.musika.data.local.file

import org.jaudiotagger.tag.reference.GenreTypes

/**
 * Géneros guardados como código numérico de ID3v1 (`(137)` o `137`). JAudioTagger solo traduce al
 * leer los del estándar (< 125), no la ampliación de Winamp (125-147: «Heavy Metal», «Thrash
 * Metal»...): sin esto se veían como vacíos y el completado los reescribía en cada pasada.
 */
object Id3Genres {
    private val code = Regex("""^\(?(\d{1,3})\)?$""")

    /** El valor es un código numérico (no texto). */
    fun isCode(raw: String): Boolean = code.matches(raw.trim())

    fun decode(raw: String): String {
        val id = code.matchEntire(raw.trim())?.groupValues?.get(1)?.toIntOrNull() ?: return raw
        return GenreTypes.getInstanceOf().getValueForId(id) ?: raw
    }
}
