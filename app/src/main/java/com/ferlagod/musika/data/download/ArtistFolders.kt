package com.ferlagod.musika.data.download

import java.text.Normalizer

/**
 * Nombre de la subcarpeta de `Music/` donde se guarda cada descarga: una por artista o grupo.
 *
 * Las variantes con tildes, diéresis o mayúsculas distintas van a la misma carpeta: «Måneskin»,
 * «Máneskin» y «maneskin» acaban todas en «Maneskin». Si ya hay una carpeta equivalente se
 * reutiliza tal cual (con su nombre original); si no, se crea con el nombre sin acentos.
 */
object ArtistFolders {
    const val UNKNOWN = "Artista desconocido"

    private val illegal = Regex("""[\\/:*?"<>|\u0000-\u001f]""")
    private val marks = Regex("""\p{Mn}+""")
    private val spaces = Regex("""\s+""")
    private val featuring = Regex("""\s+[(\[]?\s*(feat\.?|ft\.?|featuring)\s.*$""", RegexOption.IGNORE_CASE)

    /** Letras que no se descomponen en letra base + acento. */
    private val special = mapOf(
        'ø' to "o", 'Ø' to "O", 'æ' to "ae", 'Æ' to "AE", 'œ' to "oe", 'Œ' to "OE",
        'ß' to "ss", 'đ' to "d", 'Đ' to "D", 'ł' to "l", 'Ł' to "L", 'ı' to "i", 'þ' to "th", 'Þ' to "TH",
    )

    /** Artista que da nombre a la carpeta: el del álbum si lo hay, sin «feat. X». */
    fun artistFor(artist: String?, albumArtist: String?): String {
        val main = albumArtist?.trim()?.takeIf { it.isNotEmpty() } ?: artist?.trim().orEmpty()
        return main.replace(featuring, "").trim()
    }

    /** Nombre de carpeta limpio: sin acentos ni caracteres prohibidos. */
    fun folderName(artist: String): String {
        val decomposed = Normalizer.normalize(artist, Normalizer.Form.NFD).replace(marks, "")
        val plain = buildString { decomposed.forEach { c -> append(special[c] ?: c) } }
        val clean = plain.replace(illegal, " ").replace(spaces, " ").trim().trimEnd('.').trim().take(100)
        return clean.ifEmpty { UNKNOWN }
    }

    /**
     * Clave de comparación: dos carpetas con la misma clave son la misma carpeta. Solo cuentan
     * letras y números, así «AC/DC» encuentra «AC_DC» y «Guns N Roses» encuentra «Guns N' Roses».
     */
    fun key(name: String): String {
        val plain = folderName(name).lowercase()
        return plain.filter { it.isLetterOrDigit() }.ifEmpty { plain }
    }

    /** La carpeta existente equivalente a [artist], o un nombre nuevo sin acentos. */
    fun resolve(artist: String, existing: Collection<String>): String {
        val k = key(artist)
        return existing.firstOrNull { key(it) == k } ?: folderName(artist)
    }
}
