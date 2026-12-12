package com.ferlagod.musika.data.remote.youtube

/**
 * Los vídeos normales (no canciones de YouTube Music) suelen titularse «Artista - Canción
 * (Official Video)» y los sube un canal cualquiera. Esto recupera artista y título limpios.
 */
object VideoTitles {

    private val noise = Regex(
        """\s*[(\[](?:official|oficial|video|vídeo|videoclip|lyric|lyrics|letra|audio|hd|hq|4k|remaster(?:ed)?|visualizer|music video)[^)\]]*[)\]]""",
        RegexOption.IGNORE_CASE,
    )
    private val separators = listOf(" - ", " – ", " — ", " | ")
    private val channelSuffix = Regex("""\s*(?:VEVO|Official|Oficial|Music|Records|TV)$""", RegexOption.IGNORE_CASE)

    /** Devuelve (artista, título). */
    fun split(rawTitle: String, uploader: String): Pair<String, String> {
        val title = rawTitle.replace(noise, "").trim()
        val cleanUploader = YouTubeMusicSource.cleanArtist(uploader)
        if (uploader.endsWith(" - Topic") || uploader.endsWith(" - Tema")) return cleanUploader to title
        for (sep in separators) {
            val i = title.indexOf(sep)
            if (i > 0) {
                val artist = title.substring(0, i).trim()
                val song = title.substring(i + sep.length).trim()
                if (artist.isNotEmpty() && song.isNotEmpty()) return artist to song
            }
        }
        return cleanUploader.replace(channelSuffix, "").ifBlank { cleanUploader } to title
    }
}
