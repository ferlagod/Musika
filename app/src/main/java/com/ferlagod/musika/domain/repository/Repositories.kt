package com.ferlagod.musika.domain.repository

import com.ferlagod.musika.domain.model.CustomSmartPlaylist
import com.ferlagod.musika.domain.model.SmartRules
import com.ferlagod.musika.domain.model.Album
import com.ferlagod.musika.domain.model.LibraryFilter
import com.ferlagod.musika.domain.model.LibrarySortSettings
import com.ferlagod.musika.domain.model.AppSettings
import com.ferlagod.musika.domain.model.DislikeAction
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
import com.ferlagod.musika.domain.model.SoundSettings
import com.ferlagod.musika.domain.lyrics.LyricsCandidate
import com.ferlagod.musika.domain.stats.PlayEvent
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
    /**
     * Como [upsert], pero sin quitar nada: las canciones que la lista ya tenía y no están en
     * [trackIds] se quedan al final (restaurar una copia de seguridad). Devuelve su id.
     */
    suspend fun merge(name: String, trackIds: List<Long>): Long
    /** Quita una aparición de la pista (si está repetida, la primera: son la misma canción). */
    suspend fun removeTrack(playlistId: Long, trackId: Long)
    suspend fun delete(playlistId: Long)
}

/** Listas inteligentes con reglas del usuario. */
interface SmartPlaylistRepository {
    fun observeAll(): Flow<List<CustomSmartPlaylist>>
    /** Canciones que cumplen cada juego de reglas, al día con la biblioteca, el historial y las favoritas. */
    fun observeTracks(rules: Flow<List<SmartRules>>): Flow<List<List<LocalTrack>>>
    /** Guarda los cambios de [id] o crea una nueva si es null; devuelve su id. */
    suspend fun save(id: Long?, name: String, rules: SmartRules): Long
    /** Añade las que no existan ya con ese nombre (copia de seguridad); devuelve cuántas. */
    suspend fun addMissing(playlists: List<Pair<String, SmartRules>>): Int
    suspend fun delete(id: Long)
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
    /** Guardado periódico mientras suena: no avisa a quien observa las colas. [getQueue] lo tiene en cuenta. */
    suspend fun saveProgress(queueId: Long, currentIndex: Int, positionMs: Long)
    suspend fun setModes(queueId: Long, repeatMode: RepeatMode, shuffleEnabled: Boolean)
    /** Orden aleatorio en curso (posiciones de la lista); null lo borra. */
    suspend fun saveShuffleOrder(queueId: Long, order: List<Int>?)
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

    /** Busca la letra en LRCLIB: primero por firma exacta y, si no, con una búsqueda más amplia. */
    suspend fun searchOnline(track: LocalTrack, query: String? = null): Result<List<LyricsCandidate>>
    /**
     * Descarga y guarda la mejor letra para [track]: como `.lrc` junto al audio si se puede (carpeta
     * concedida o ruta directa) y, si no, en la caché local de la app.
     */
    suspend fun downloadBest(track: LocalTrack): Result<OnlineLyricsResult>
    /** Guarda una letra descargada con la misma estrategia que [downloadBest]. */
    suspend fun saveDownloaded(track: LocalTrack, content: String): OnlineLyricsResult

    /**
     * Pasa las letras guardadas dentro de la app (descargadas cuando no había carpeta elegida) a
     * archivos `.lrc` junto a cada canción. Devuelve cuántas se han trasladado.
     */
    suspend fun moveCachedToFiles(tracks: List<LocalTrack>): Int
}

/** Resultado de descargar una letra. */
enum class OnlineLyricsResult {
    /** Guardada como `.lrc` junto al audio. */
    SAVED_FILE,
    /** Guardada en la caché de la app (sin acceso de escritura a la carpeta). */
    SAVED_CACHE,
    NOT_FOUND,
}

/** Lectura y escritura de etiquetas (ID3, Vorbis, MP4...) con JAudioTagger. */
interface TagRepository {
    suspend fun read(track: LocalTrack): TrackTags
    /** Carátula incrustada en el archivo o null si no tiene (para heredarla a pistas del mismo álbum). */
    suspend fun readArtwork(track: LocalTrack): ByteArray?
    /**
     * Aplica [edit] al archivo. Requiere permiso de escritura sobre el archivo (en Android 11+
     * lo concede el usuario con el diálogo de MediaStore antes de llamar aquí).
     * @throws SecurityException si falta ese permiso.
     */
    suspend fun write(track: LocalTrack, edit: TagEdit)
    /**
     * Si el archivo guarda el género como código numérico de ID3 («(137)»), su nombre en texto
     * («Heavy Metal») para reescribirlo; null si ya es texto o no tiene género.
     */
    suspend fun genreCodeAsText(track: LocalTrack): String?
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

    /** Velocidad, tono, saltar silencios, ReplayGain, perfiles por salida y reanudación automática. */
    val sound: Flow<SoundSettings>
    suspend fun updateSound(transform: (SoundSettings) -> SoundSettings)

    suspend fun setLastFmApiKey(key: String?)
    suspend fun setDownloadNoticeAccepted()

    suspend fun setSwipeToQueue(enabled: Boolean)
    suspend fun setDislikeAction(action: DislikeAction)
    suspend fun setOnlyMusicFolder(onlyMusic: Boolean)
    suspend fun setOnlineArtistPhotos(enabled: Boolean)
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

/** Historial de escuchas: alimenta «más escuchados» del analizador y «Tu resumen». */
interface PlayHistoryRepository {
    suspend fun recordPlay(trackId: Long, listenedMs: Long)
    /** Canción saltada a los pocos segundos (señal negativa para las recomendaciones). */
    suspend fun recordSkip(trackId: Long, listenedMs: Long)
    /** Saltos desde [sinceEpochMs]: pista e instante. */
    suspend fun skipsSince(sinceEpochMs: Long): List<com.ferlagod.musika.domain.stats.SkipEvent>
    /** Todas las escuchas desde [sinceEpochMs], con su instante (para pesar más lo reciente). */
    suspend fun eventsSince(sinceEpochMs: Long): List<PlayEvent>
    /** Escuchas desde [sinceEpochMs], actualizadas con cada nueva reproducción. */
    fun observeEventsSince(sinceEpochMs: Long): Flow<List<PlayEvent>>
    /** Todo el historial (copia de seguridad). */
    suspend fun allEvents(): List<PlayEvent>
    /** Inserta las escuchas que no estén ya (misma pista y mismo instante); devuelve cuántas añadió. */
    suspend fun insertMissing(events: List<PlayEvent>): Int
    /** Escuchas de siempre y última escucha de cada pista que ha sonado alguna vez. */
    suspend fun trackStats(): Map<Long, com.ferlagod.musika.domain.stats.TrackPlayStats>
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
    /** Géneros más escuchados/presentes en la biblioteca, ordenados por peso. */
    fun observeTopGenres(limit: Int = 8): Flow<List<String>>
    /**
     * Recalcula las recomendaciones. Sin [force], solo si la caché está vacía o tiene más de un día.
     * Devuelve cuántos artistas se encontraron.
     */
    suspend fun refreshRecommendations(force: Boolean): Result<Int>
    /** Playlists y canciones recomendadas para [genre] (bajo demanda y con caché en memoria). */
    suspend fun exploreGenre(genre: String): Result<com.ferlagod.musika.domain.model.GenreDiscovery>
    /** Canciones de una lista o mix de YouTube Music, marcando las que ya están en local. */
    suspend fun playlist(url: String): Result<RemoteResults>
    /** Canciones más escuchadas de [artist], marcando las que ya están en local. */
    suspend fun topTracks(artist: String): Result<List<RemoteTrack>>
    /** Busca canciones en YouTube Music. Acepta también enlaces de vídeo o de lista de YouTube. */
    suspend fun search(query: String): Result<RemoteResults>

    /** Lo marcado como «No me interesa», de lo más reciente a lo más antiguo. */
    fun observeHidden(): Flow<List<com.ferlagod.musika.domain.model.HiddenRecommendation>>
    /** No volver a recomendar a [artist] (ni sus canciones, mixes o discos). */
    suspend fun hideArtist(artist: String)
    /** No volver a mostrar este elemento concreto. */
    suspend fun hideItem(item: DiscoveredItem)
    suspend fun unhide(hidden: com.ferlagod.musika.domain.model.HiddenRecommendation)
    suspend fun clearHidden()
    /** El usuario abrió, escuchó o descargó esta recomendación: no se retira por repetida. */
    suspend fun markEngaged(key: String)
    /** Clave con la que se guarda una canción recomendada (para ocultarla o marcar interés). */
    fun trackKey(track: RemoteTrack): String
    /** Recuerda lo descargado desde Descubrir: si luego lo escuchas, cuenta a favor de ese artista. */
    suspend fun recordDownloaded(tracks: List<RemoteTrack>)
    /** El álbum de una novedad en YouTube Music, para abrirlo y descargarlo; `null` si no aparece. */
    suspend fun findAlbum(artist: String, title: String): Result<DiscoveredItem.Playlist?>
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

/** Copia de seguridad completa en un `.json` elegido por el usuario (selector del sistema). */
interface BackupRepository {
    suspend fun export(destinationUri: String): Result<com.ferlagod.musika.domain.backup.BackupSummary>
    /**
     * Restaura fusionando con lo que ya hay: nada se borra. Las listas con el mismo nombre se
     * completan, las colas con el mismo nombre se actualizan, las favoritas se suman y el historial añade solo las escuchas que faltan.
     */
    suspend fun restore(sourceUri: String): Result<com.ferlagod.musika.domain.backup.RestoreReport>
}

/** Etiquetas y carátulas en línea (MusicBrainz + Cover Art Archive + iTunes Search). */
interface MetadataRepository {
    suspend fun search(title: String, artist: String?, album: String?): Result<List<com.ferlagod.musika.domain.model.MetadataSuggestion>>
    /** Solo iTunes Search: segunda opinión cuando MusicBrainz devuelve resultados pero ninguno encaja. */
    suspend fun searchAlternative(title: String, artist: String): Result<List<com.ferlagod.musika.domain.model.MetadataSuggestion>>
    /** Carátula frontal en JPEG/PNG; null si la edición no tiene. */
    suspend fun cover(suggestion: com.ferlagod.musika.domain.model.MetadataSuggestion): Result<ByteArray?>
    /** Carátula HD directa de un álbum por artista + nombre (rápida vía iTunes); null si no hay coincidencia. */
    suspend fun albumCover(artist: String, album: String): Result<ByteArray?>
    /** Género musical principal del artista (rápido y con caché); null si no se encuentra. */
    suspend fun artistGenre(artist: String): Result<String?>
}
