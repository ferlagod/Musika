package com.ferlagod.musika.domain.model

/** Orden de la pestaña Canciones. */
enum class TrackSort { TITLE_ASC, TITLE_DESC, ARTIST, ALBUM, DATE_ADDED, DURATION, YEAR }

/** Orden de la pestaña Álbumes. */
enum class AlbumSort { TITLE, ARTIST, YEAR, TRACK_COUNT }

/** Orden de la pestaña Artistas. */
enum class ArtistSort { NAME, TRACK_COUNT, ALBUM_COUNT }

/** Orden de las subcarpetas en el explorador de carpetas. */
enum class FolderSort { NAME, DATE_MODIFIED, TRACK_COUNT }

/** Orden elegido en cada vista de la biblioteca (se guarda en DataStore). */
data class LibrarySortSettings(
    val tracks: TrackSort = TrackSort.TITLE_ASC,
    val albums: AlbumSort = AlbumSort.TITLE,
    val artists: ArtistSort = ArtistSort.NAME,
    val folders: FolderSort = FolderSort.NAME,
)

/**
 * Qué audios se ocultan de toda la biblioteca: los muy cortos (notas de voz de WhatsApp, tonos de
 * notificación...) y los de carpetas excluidas por el usuario.
 */
data class LibraryFilter(
    /** Duración mínima en milisegundos; 0 = sin filtro. */
    val minDurationMs: Long = 0,
    /** Carpetas excluidas, como claves de [FolderKey]. Excluir una carpeta excluye sus subcarpetas. */
    val excludedFolders: Set<String> = emptySet(),
) {
    val isEmpty: Boolean get() = minDurationMs <= 0 && excludedFolders.isEmpty()

    fun accepts(track: LocalTrack): Boolean {
        // Duración 0 = desconocida (MediaStore no la leyó): no se oculta por no saberla
        if (minDurationMs > 0 && track.durationMs in 1 until minDurationMs) return false
        if (excludedFolders.isEmpty()) return true
        return excludedFolders.none { FolderKey.contains(it, track.volumeName, track.folderPath) }
    }

    fun apply(tracks: List<LocalTrack>): List<LocalTrack> = if (isEmpty) tracks else tracks.filter(::accepts)

    companion object {
        /** Opciones de duración mínima que ofrece Ajustes, en segundos. */
        val MIN_DURATION_OPTIONS_SEC = listOf(0, 15, 30, 60)
    }
}

/** Clave estable de una carpeta: `volumen:ruta/relativa` (sin barra final). */
object FolderKey {
    fun of(volume: String, path: String): String = "$volume:${path.trim('/')}"

    fun volumeOf(key: String): String = key.substringBefore(':')
    fun pathOf(key: String): String = key.substringAfter(':', "")

    /** `true` si la carpeta [folderPath] de [volume] es la de [key] o está dentro de ella. */
    fun contains(key: String, volume: String, folderPath: String): Boolean {
        if (volumeOf(key) != volume) return false
        val root = pathOf(key)
        return root.isEmpty() || folderPath == root || folderPath.startsWith("$root/")
    }
}
