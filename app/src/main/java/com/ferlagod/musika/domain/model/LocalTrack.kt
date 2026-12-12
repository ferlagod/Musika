package com.ferlagod.musika.domain.model

/**
 * Pista de audio presente en el almacenamiento del dispositivo.
 *
 * Se construye a partir de MediaStore; [id] es el `_ID` de MediaStore.Audio y [contentUri] su
 * URI `content://` (se guarda como String para que el dominio no dependa de `android.net.Uri`).
 */
data class LocalTrack(
    val id: Long,
    val contentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String?,
    val albumId: Long,
    val artistId: Long,
    val genre: String?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val year: Int?,
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String,
    /** Nombre del archivo, p. ej. `01 - Canción.mp3`. */
    val displayName: String,
    /** Ruta relativa al volumen, con barra final, p. ej. `Music/Descargas/`. */
    val relativePath: String,
    /** Volumen de MediaStore (`external_primary`, id de la tarjeta SD...). */
    val volumeName: String,
    val dateAddedEpochSec: Long,
    val dateModifiedEpochSec: Long,
) {
    /** Artistas individuales de la etiqueta (`No Doubt/Lady Saw` → `No Doubt`, `Lady Saw`). */
    val artistNames: List<String> by lazy { ArtistNames.split(artist) }

    /**
     * Artista con el que se agrupa el álbum: Album Artist si existe; si no, el artista principal,
     * para que las colaboraciones no partan el álbum en varios.
     */
    val groupingArtist: String by lazy { albumArtist?.takeIf { it.isNotBlank() } ?: artistNames.first() }

    /** Ruta de la carpeta sin barra final, usada por el explorador de carpetas. */
    val folderPath: String get() = relativePath.trimEnd('/')

    /** Nombre del archivo sin extensión: es el nombre que tendría su `.lrc` hermano. */
    val baseName: String get() = displayName.substringBeforeLast('.')

    /**
     * Identificador del álbum por nombre + artista de álbum (no el ALBUM_ID de MediaStore, que
     * separa un mismo álbum si sus pistas están en carpetas distintas).
     */
    val albumKey: Long by lazy { AlbumKey.of(album, groupingArtist) }
}

/** Hash FNV-1a de 64 bits sobre texto normalizado: identificadores estables entre ejecuciones. */
object NameKey {
    fun of(vararg parts: String): Long {
        var hash = -0x340d631b7bdddcdbL // 0xcbf29ce484222325
        for (ch in parts.joinToString("\u0001") { it.trim().lowercase() }) {
            hash = hash xor ch.code.toLong()
            hash *= 0x100000001b3L
        }
        return hash
    }
}

object AlbumKey {
    fun of(album: String, artist: String): Long = NameKey.of(album, artist)
}

/** Separa etiquetas de artista con varios nombres. */
object ArtistNames {
    private val separators = Regex("""\s*;\s*|\s+(?:feat\.?|ft\.|featuring)\s+""", RegexOption.IGNORE_CASE)

    /**
     * Divide por `;`, `feat.`/`ft.` y `/`. La barra solo separa si alguna parte tiene más de 3
     * letras, para no romper nombres como `AC/DC`.
     */
    fun split(raw: String): List<String> {
        val out = mutableListOf<String>()
        for (part in raw.split(separators)) {
            val slashParts = part.split('/').map { it.trim() }
            if (slashParts.size > 1 && slashParts.any { it.length > 3 }) out += slashParts else out += part.trim()
        }
        return out.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.ifEmpty { listOf(raw.trim()) }
    }
}
