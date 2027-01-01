package com.ferlagod.musika.domain.backup

import com.ferlagod.musika.domain.model.SmartRules
import com.ferlagod.musika.domain.lyrics.LyricsMatcher
import com.ferlagod.musika.domain.model.LocalTrack
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs

/**
 * Copia de seguridad completa en JSON.
 *
 * Los IDs de MediaStore cambian al reinstalar o al cambiar de teléfono, así que las pistas no se
 * guardan por ID: van una sola vez en [tracks] (ruta relativa + título, artista, álbum y duración) y
 * el resto de secciones las referencian por su posición en esa lista.
 */
@Serializable
data class BackupFile(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val createdAtEpochMs: Long,
    val appVersion: String? = null,
    val tracks: List<TrackRef> = emptyList(),
    val favorites: List<FavoriteEntry> = emptyList(),
    val playlists: List<PlaylistEntry> = emptyList(),
    val queues: List<QueueEntry> = emptyList(),
    val eqProfiles: List<EqProfileEntry> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val smartPlaylists: List<SmartPlaylistEntry> = emptyList(),
    /** Desfase de la letra sincronizada (ms) por archivo: `Music/Rock/01 - Canción.mp3`. */
    val lyricsOffsets: Map<String, Long> = emptyMap(),
    val settings: SettingsEntry? = null,
) {
    companion object {
        const val FORMAT = "musika-backup"
        const val VERSION = 1
    }
}

/** Una pista: [path] es `Music/Rock/01 - Canción.mp3` (relativa al volumen, que puede cambiar). */
@Serializable
data class TrackRef(
    val path: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0,
)

@Serializable data class SmartPlaylistEntry(val name: String, val rules: SmartRules)

@Serializable data class FavoriteEntry(val track: Int, val likedAtEpochMs: Long)

@Serializable
data class PlaylistEntry(
    val name: String,
    val tracks: List<Int>,
    val createdAtEpochMs: Long = 0,
)

@Serializable
data class QueueEntry(
    val name: String,
    val tracks: List<Int>,
    val currentIndex: Int = 0,
    val positionMs: Long = 0,
    val repeatMode: String = "OFF",
    val shuffle: Boolean = false,
    val active: Boolean = false,
)

@Serializable
data class EqProfileEntry(val name: String, val bandLevels: List<Int>, val bassBoost: Int = 0)

@Serializable
data class HistoryEntry(val track: Int, val playedAtEpochMs: Long, val listenedMs: Long)

/**
 * Preferencias principales. No incluye la carpeta de letras (el permiso SAF no sobrevive a una
 * reinstalación) ni la clave de Last.fm (es personal y la copia puede compartirse).
 */
@Serializable
data class SettingsEntry(
    val themeMode: String? = null,
    val dynamicColor: Boolean? = null,
    val pureBlack: Boolean? = null,
    val artworkAccent: Boolean? = null,
    val swipeToQueue: Boolean? = null,
    val minTrackDurationSec: Int? = null,
    val excludedFolders: List<String>? = null,
    val sortTracks: String? = null,
    val sortAlbums: String? = null,
    val sortArtists: String? = null,
    val sortFolders: String? = null,
    val crossfadeMs: Int? = null,
    val gaplessAlbums: Boolean? = null,
    val smoothPlayPause: Boolean? = null,
    val onlyMusicFolder: Boolean? = null,
    val onlineArtistPhotos: Boolean? = null,
    val dislikeAction: String? = null,
    val eqEnabled: Boolean? = null,
    val eqBandLevels: List<Int>? = null,
    val eqBassBoost: Int? = null,
    val eqPreamp: Int? = null,
    val eqProfileName: String? = null,
    val speed: Float? = null,
    val pitch: Float? = null,
    val skipSilence: Boolean? = null,
    val replayGain: String? = null,
    val autoResumeOnConnect: Boolean? = null,
    @SerialName("deviceProfiles") val deviceProfiles: Map<String, String>? = null,
)

class InvalidBackupException(message: String) : Exception(message)

/** Lectura y escritura del JSON. Ignora campos desconocidos: una copia más nueva sigue siendo legible. */
object BackupCodec {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun encode(backup: BackupFile): String = json.encodeToString(BackupFile.serializer(), backup)

    /** @throws InvalidBackupException si no es una copia de Musika o es de una versión futura incompatible. */
    fun decode(text: String): BackupFile {
        val backup = try {
            json.decodeFromString(BackupFile.serializer(), text.removePrefix("\uFEFF"))
        } catch (e: Exception) {
            throw InvalidBackupException("JSON no válido: ${e.message}")
        }
        if (backup.format != BackupFile.FORMAT) throw InvalidBackupException("No es una copia de Musika")
        if (backup.version > BackupFile.VERSION) throw InvalidBackupException("Versión ${backup.version} no compatible")
        val max = backup.tracks.size
        fun Int.valid() = this in 0 until max
        // Referencias fuera de rango = archivo corrupto o manipulado: se rechaza entero
        val refs = backup.favorites.map { it.track } + backup.history.map { it.track } +
            backup.playlists.flatMap { it.tracks } + backup.queues.flatMap { it.tracks }
        if (refs.any { !it.valid() }) throw InvalidBackupException("Referencias de pista no válidas")
        return backup
    }
}

/** Construcción de la tabla de pistas al exportar: cada pista aparece una sola vez. */
class TrackTable {
    private val index = LinkedHashMap<Long, Int>()
    private val refs = mutableListOf<TrackRef>()

    fun refOf(track: LocalTrack): Int = index.getOrPut(track.id) {
        refs += track.toRef()
        refs.lastIndex
    }

    fun build(): List<TrackRef> = refs.toList()

    companion object {
        fun LocalTrack.toRef() = TrackRef(
            path = relativePath + displayName,
            title = title,
            artist = artist,
            album = album.takeIf { it.isNotBlank() },
            durationMs = durationMs,
        )
    }
}

/**
 * Encuentra en la biblioteca actual la pista de cada [TrackRef]:
 * 1. misma ruta relativa (sin distinguir mayúsculas; la tarjeta SD puede cambiar de volumen);
 * 2. mismo título y artista normalizados (si hay varias, la de duración más parecida y, a igualdad,
 *    la del mismo álbum);
 * 3. si no, se da por perdida (null).
 */
class TrackResolver(library: List<LocalTrack>) {
    private val byPath = library.groupBy { (it.relativePath + it.displayName).lowercase() }
    private val byName = library.groupBy { key(it.title, it.artist) }

    fun resolve(ref: TrackRef): LocalTrack? {
        byPath[ref.path.lowercase()]?.let { return it.closest(ref) }
        val candidates = byName[key(ref.title, ref.artist)] ?: return null
        val compatible = candidates.filter {
            ref.durationMs <= 0 || it.durationMs <= 0 || abs(it.durationMs - ref.durationMs) <= MAX_DURATION_DIFF_MS
        }
        return compatible.closest(ref)
    }

    /** IDs resueltos en el mismo orden que [refs]; los no encontrados se omiten. */
    fun resolveAll(refs: List<TrackRef>): List<Long?> = refs.map { resolve(it)?.id }

    private fun List<LocalTrack>.closest(ref: TrackRef): LocalTrack? = minWithOrNull(
        compareBy<LocalTrack> { if (ref.durationMs > 0 && it.durationMs > 0) abs(it.durationMs - ref.durationMs) else 0L }
            .thenBy { if (ref.album != null && LyricsMatcher.normalize(it.album) == LyricsMatcher.normalize(ref.album)) 0 else 1 }
            .thenBy { it.id },
    )

    private fun key(title: String, artist: String) =
        LyricsMatcher.normalize(title) + "\u0001" + LyricsMatcher.normalize(artist, isArtist = true)

    companion object {
        /** Otra codificación del mismo archivo puede variar unos segundos; más ya es otra versión. */
        const val MAX_DURATION_DIFF_MS = 5_000L
    }
}

/**
 * Posición de la pista actual tras quitar las pistas no encontradas: cuenta las resueltas antes de
 * [index]. Si la actual se perdió, queda en la siguiente que sí existe.
 */
fun remapIndex(resolved: List<Long?>, index: Int): Int {
    if (resolved.isEmpty()) return 0
    val kept = resolved.take(index.coerceIn(0, resolved.size)).count { it != null }
    val total = resolved.count { it != null }
    return kept.coerceAtMost((total - 1).coerceAtLeast(0))
}

/** Lo que contiene una copia exportada. */
data class BackupSummary(
    val tracks: Int,
    val favorites: Int,
    val playlists: Int,
    val queues: Int,
    val eqProfiles: Int,
    val history: Int,
)

/** Resultado de una restauración: qué se añadió y cuántas pistas no se encontraron. */
data class RestoreReport(
    val favorites: Int = 0,
    val playlists: Int = 0,
    val queues: Int = 0,
    val eqProfiles: Int = 0,
    val history: Int = 0,
    val settings: Boolean = false,
    val unresolvedTracks: Int = 0,
    val totalTracks: Int = 0,
)
