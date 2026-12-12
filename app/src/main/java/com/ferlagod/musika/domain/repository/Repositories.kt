package com.ferlagod.musika.domain.repository

import com.ferlagod.musika.domain.model.Album
import com.ferlagod.musika.domain.model.LibraryFilter
import com.ferlagod.musika.domain.model.LibrarySortSettings
import com.ferlagod.musika.domain.model.AppSettings
import com.ferlagod.musika.domain.model.Artist
import com.ferlagod.musika.domain.model.DiscoveredItem
import com.ferlagod.musika.domain.model.DiscoverySource
import com.ferlagod.musika.domain.model.DownloadTask
import com.ferlagod.musika.domain.model.EqProfile
import com.ferlagod.musika.domain.model.EqualizerSettings
import com.ferlagod.musika.domain.model.Genre
import com.ferlagod.musika.domain.model.RemoteResults
import com.ferlagod.musika.domain.model.RemoteTrack
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.Lyrics
import com.ferlagod.musika.domain.model.LyricsSaveResult
import com.ferlagod.musika.domain.model.MusicFolder
import com.ferlagod.musika.domain.model.PlaybackQueue
import com.ferlagod.musika.domain.model.Playlist
import com.ferlagod.musika.domain.model.RepeatMode
import com.ferlagod.musika.domain.model.TagEdit
import com.ferlagod.musika.domain.model.ThemeMode
import com.ferlagod.musika.domain.model.TrackMetadata
import com.ferlagod.musika.domain.model.TrackTags
import com.ferlagod.musika.domain.model.TransitionSettings
import kotlinx.coroutines.flow.Flow

/**
 * Pistas con «Me gusta». La lista Favoritas se deriva de aquí y se actualiza sola con cada cambio.
 */
interface FavoritesRepository {
    /** IDs con «Me gusta». */
    fun observeLikedIds(): Flow<Set<Long>>
    /** Favoritas resueltas, de la más reciente a la más antigua; omite las pistas que ya no existen. */
    fun observeFavorites(): Flow<List<LocalTrack>>
    /** Cambia el «Me gusta» de la pista y devuelve el nuevo estado. */
    suspend fun toggle(trackId: Long): Boolean
    suspend fun setLiked(trackIds: List<Long>, liked: Boolean)
}

/** Listas de reproducción guardadas (creadas en la app o importadas de Musicolet, por ejemplo). */
interface PlaylistRepository {
    /** Todas las listas, resueltas y por nombre. */
    fun observePlaylists(): Flow<List<Playlist>>
    /** Crea una lista nueva (si el nombre está ocupado, «Nombre (2)»...) y devuelve su id. */
    suspend fun create(name: String, trackIds: List<Long> = emptyList()): Long
    /** Cambia el nombre. Devuelve `false` si otra lista ya se llama así. */
    suspend fun rename(playlistId: Long, name: String): Boolean
    /** Añade al final las pistas que aún no estaban; devuelve cuántas se añadieron. */
    suspend fun addTracks(playlistId: Long, trackIds: List<Long>): Int
    /** Quita todas las apariciones de [trackIds]. */
    suspend fun removeTracks(playlistId: Long, trackIds: Collection<Long>)
    /** Guarda el nuevo orden de las pistas visibles; las ocultas o desaparecidas no se mueven. */
    suspend fun reorder(playlistId: Long, visibleOrder: List<Long>)
    /**
     * Exporta la lista a un `.m3u` en [destinationUri] (documento creado con el selector del sistema).
     * Devuelve cuántas canciones se escribieron.
     */
    suspend fun exportM3u(playlistId: Long, destinationUri: String): Result<Int>
    /**
     * Crea la lista o, si ya existe una con ese nombre, sustituye sus pistas: así volver a
     * importar la misma lista la actualiza en vez de duplicarla. Devuelve su id.
     */
    suspend fun upsert(name: String, trackIds: List<Long>): Long
    /** Quita una aparición de la pista (si está repetida, la primera: son la misma canción). */
    suspend fun removeTrack(playlistId: Long, trackId: Long)
    suspend fun delete(playlistId: Long)
}

/** Biblioteca local (MediaStore). Se recarga sola cuando MediaStore cambia. */
interface LibraryRepository {
    /** Pistas visibles: sin las que ocultan los filtros de Ajustes (duración mínima, carpetas excluidas). */
    fun observeTracks(): Flow<List<LocalTrack>>
    /**
     * Todas las pistas, también las ocultas por los filtros. Para resolver por id lo que ya está en
     * colas o en el reproductor, y para elegir carpetas que excluir.
     */
    fun observeAllTracks(): Flow<List<LocalTrack>>
    fun observeAlbums(): Flow<List<Album>>
    fun observeArtists(): Flow<List<Artist>>
    fun observeGenres(): Flow<List<Genre>>
    /** Árbol de carpetas reales que contienen audio, un nodo raíz por volumen. */
    fun observeFolderTree(): Flow<List<MusicFolder>>
    /**
     * Pistas en el mismo orden que [ids]; las que ya no existen se omiten. Resuelve también las
     * ocultas por los filtros: una cola guardada no debe perder canciones por cambiar un ajuste.
     */
    suspend fun getTracksByIds(ids: List<Long>): List<LocalTrack>
    /** Pistas visibles (con los filtros aplicados). */
    suspend fun getAllTracks(): List<LocalTrack>
    /** Fuerza un reescaneo de MediaStore (p. ej. tras conceder el permiso o una descarga). */
    suspend fun refresh()
}

/**
 * Colas múltiples persistidas en Room.
 *
 * Regla de escritura: la cola ACTIVA la escribe solo el servicio de reproducción (es un espejo del
 * reproductor). Las demás colas pueden editarse desde la UI directamente con este repositorio.
 */
interface QueueRepository {
    fun observeQueues(): Flow<List<PlaybackQueue>>
    fun observeActiveQueueId(): Flow<Long?>
    suspend fun getQueue(id: Long): PlaybackQueue?
    suspend fun getActiveQueue(): PlaybackQueue?
    /**
     * Crea una cola en el primer hueco libre (nombre por defecto «Cola N» si [name] es nulo).
     * Devuelve `null` si ya hay [PlaybackQueue.MAX_QUEUES].
     */
    suspend fun createQueue(name: String? = null, trackIds: List<Long>, startIndex: Int = 0): Long?
    /** Sustituye las pistas; no hace nada si la cola ya no existe. */
    suspend fun replaceTracks(queueId: Long, trackIds: List<Long>, currentIndex: Int, positionMs: Long)
    suspend fun savePlaybackState(queueId: Long, currentIndex: Int, positionMs: Long)
    suspend fun setModes(queueId: Long, repeatMode: RepeatMode, shuffleEnabled: Boolean)
    suspend fun setActiveQueue(queueId: Long)
    suspend fun renameQueue(queueId: Long, name: String)
    /** Borra la cola; si era la activa, pasa a activa la de menor posición que quede. */
    suspend fun deleteQueue(queueId: Long)
}

/** Letras: `.lrc` junto al audio (vía carpeta concedida) y, desde la fase 4, letras incrustadas. */
interface LyricsRepository {
    suspend fun lyricsFor(track: LocalTrack): Lyrics?
    /** Emite cada vez que se guarda una letra, para que la UI vuelva a leerla. */
    val changes: Flow<Int>
    /** Texto del `.lrc` (o de la letra incrustada en el archivo) para editarlo; null si no hay. */
    suspend fun rawLyrics(track: LocalTrack): String?
    /** Guarda `<nombre>.lrc` junto al audio. */
    suspend fun saveLyrics(track: LocalTrack, content: String): LyricsSaveResult
}

/** Lectura y escritura de etiquetas (ID3, Vorbis, MP4...) con JAudioTagger. */
interface TagRepository {
    suspend fun read(track: LocalTrack): TrackTags
    /**
     * Aplica [edit] al archivo. Requiere permiso de escritura sobre el archivo (en Android 11+
     * lo concede el usuario con el diálogo de MediaStore antes de llamar aquí).
     * @throws SecurityException si falta ese permiso.
     */
    suspend fun write(track: LocalTrack, edit: TagEdit)
}

/** Perfiles de ecualización guardados por el usuario (Room). */
interface EqProfileRepository {
    fun observeProfiles(): Flow<List<EqProfile>>
    suspend fun save(name: String, bandLevels: List<Int>, bassBoost: Int): Long
    suspend fun delete(id: Long)
}

/** Preferencias de la app (DataStore). */
interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setDynamicColor(enabled: Boolean)
    suspend fun setPureBlack(enabled: Boolean)
    suspend fun setArtworkAccent(enabled: Boolean)
    suspend fun setLyricsTreeUri(uri: String?)

    val equalizer: Flow<EqualizerSettings>
    suspend fun updateEqualizer(transform: (EqualizerSettings) -> EqualizerSettings)

    val transitions: Flow<TransitionSettings>
    suspend fun updateTransitions(transform: (TransitionSettings) -> TransitionSettings)

    suspend fun setLastFmApiKey(key: String?)
    suspend fun setDownloadNoticeAccepted()

    suspend fun setSwipeToQueue(enabled: Boolean)
    suspend fun setMinTrackDuration(seconds: Int)
    suspend fun setFolderExcluded(folderKey: String, excluded: Boolean)
    suspend fun updateSort(transform: (LibrarySortSettings) -> LibrarySortSettings)

    /** Filtro de la biblioteca derivado de los ajustes (solo emite cuando cambia). */
    val libraryFilter: Flow<LibraryFilter>

    /** Últimas búsquedas, la más reciente primero (máximo 10). */
    val recentSearches: Flow<List<String>>
    suspend fun addRecentSearch(query: String)
    suspend fun clearRecentSearches()
}

/** Historial de escuchas: alimenta «más escuchados» del analizador. */
interface PlayHistoryRepository {
    suspend fun recordPlay(trackId: Long, listenedMs: Long)
    /** Reproducciones por ID de pista desde [sinceEpochMs]. */
    suspend fun playCountsSince(sinceEpochMs: Long): Map<Long, Int>
    /** IDs de las últimas [limit] pistas distintas escuchadas (para «Recientes» e Inicio/Android Auto). */
    fun observeRecentTrackIds(limit: Int): Flow<List<Long>>
}

/**
 * Recomendaciones de «Descubrir» a partir de la biblioteca (Last.fm si hay clave; si no,
 * MusicBrainz + ListenBrainz) y búsqueda de canciones en YouTube Music.
 */
interface DiscoverRepository {
    /** Artistas recomendados en caché, ordenados por relevancia. */
    fun observeRecommendations(): Flow<List<DiscoveredItem>>
    /**
     * Recalcula las recomendaciones. Sin [force], solo si la caché está vacía o tiene más de un día.
     * Devuelve cuántos artistas se encontraron.
     */
    suspend fun refreshRecommendations(force: Boolean): Result<Int>
    /** Canciones de una lista o mix de YouTube Music, marcando las que ya están en local. */
    suspend fun playlist(url: String): Result<RemoteResults>
    /** Canciones más escuchadas de [artist], marcando las que ya están en local. */
    suspend fun topTracks(artist: String): Result<List<RemoteTrack>>
    /** Busca canciones en YouTube Music. Acepta también enlaces de vídeo o de lista de YouTube. */
    suspend fun search(query: String): Result<RemoteResults>
}

/** Cola de descargas (WorkManager + Room). */
interface DownloadRepository {
    fun observeDownloads(): Flow<List<DownloadTask>>
    /** Encola una o varias pistas (las de una lista comparten lote) y devuelve sus IDs. */
    suspend fun enqueue(tracks: List<RemoteTrack>, origin: DiscoverySource, originUrl: String? = null): List<String>
    suspend fun cancel(taskId: String)
    suspend fun retry(taskId: String)
    suspend fun remove(taskId: String)
    suspend fun clearFinished()
}
