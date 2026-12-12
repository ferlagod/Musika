package com.ferlagod.musika.playback

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Identificadores de MediaItem compartidos por el reproductor, la UI y Android Auto.
 *
 * - En el reproductor cada elemento es siempre `track:<id>`.
 * - En el árbol de navegación una pista lleva su contexto delante (`album:12|track:345`) para que,
 *   al tocarla en Android Auto, se reproduzca todo el álbum/artista/carpeta empezando por ella.
 * - Los textos libres (rutas de carpeta, búsquedas) van codificados, así nunca contienen `|` ni `:`.
 */
object MediaIds {
    const val ROOT = "root"
    /** Raíz que pide el sistema para la reanudación («reproducido recientemente» del coche/SystemUI). */
    const val RECENT_ROOT = "recent_root"

    // Pestañas raíz de Android Auto
    const val RECENT = "recent"
    const val LIBRARY = "library"
    const val FOLDERS = "folders"
    const val PLAYLISTS = "playlists"

    // Nodos dentro de las pestañas
    const val QUEUES = "queues"
    const val ALBUMS = "albums"
    const val ARTISTS = "artists"
    const val SONGS = "songs"
    const val FAVORITES = "favorites"

    private const val TRACK = "track:"
    private const val QUEUE = "queue:"
    private const val ALBUM = "album:"
    private const val ARTIST = "artist:"
    private const val PLAYLIST = "playlist:"
    private const val FOLDER = "folder:"
    private const val SEARCH = "search:"
    private const val SEP = '|'

    fun track(id: Long) = "$TRACK$id"
    fun queue(id: Long) = "$QUEUE$id"
    fun album(id: Long) = "$ALBUM$id"
    fun artist(id: Long) = "$ARTIST$id"
    fun playlist(id: Long) = "$PLAYLIST$id"
    fun folder(volume: String, path: String) = "$FOLDER${encode(volume)}:${encode(path)}"
    fun search(query: String) = "$SEARCH${encode(query)}"
    fun trackInContext(context: String, trackId: Long) = "$context$SEP${track(trackId)}"

    fun trackIdOf(mediaId: String): Long? =
        mediaId.substringAfterLast(SEP).takeIf { it.startsWith(TRACK) }?.removePrefix(TRACK)?.toLongOrNull()

    /** Contexto de navegación de una pista (`album:12`, `songs`...) o `null` si no lo tiene. */
    fun contextOf(mediaId: String): String? =
        if (SEP in mediaId) mediaId.substringBefore(SEP) else null

    fun queueIdOf(mediaId: String): Long? = mediaId.removePrefixOrNull(QUEUE)?.toLongOrNull()
    fun albumIdOf(mediaId: String): Long? = mediaId.removePrefixOrNull(ALBUM)?.toLongOrNull()
    fun artistIdOf(mediaId: String): Long? = mediaId.removePrefixOrNull(ARTIST)?.toLongOrNull()
    fun playlistIdOf(mediaId: String): Long? = mediaId.removePrefixOrNull(PLAYLIST)?.toLongOrNull()

    /** `(volumen, ruta)` de un id de carpeta, o `null`. */
    fun folderOf(mediaId: String): Pair<String, String>? {
        val rest = mediaId.removePrefixOrNull(FOLDER) ?: return null
        val volume = rest.substringBefore(':', missingDelimiterValue = "").takeIf { it.isNotEmpty() } ?: return null
        return decode(volume) to decode(rest.substringAfter(':'))
    }

    fun searchQueryOf(mediaId: String): String? = mediaId.removePrefixOrNull(SEARCH)?.let(::decode)

    private fun encode(s: String): String = URLEncoder.encode(s, Charsets.UTF_8.name())
    private fun decode(s: String): String = URLDecoder.decode(s, Charsets.UTF_8.name())

    private fun String.removePrefixOrNull(prefix: String): String? =
        if (startsWith(prefix)) removePrefix(prefix) else null
}
