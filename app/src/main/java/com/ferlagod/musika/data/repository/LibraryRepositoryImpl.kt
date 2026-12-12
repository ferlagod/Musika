package com.ferlagod.musika.data.repository

import com.ferlagod.musika.core.di.ApplicationScope
import com.ferlagod.musika.core.di.DefaultDispatcher
import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.data.local.mediastore.LibraryGrouping
import com.ferlagod.musika.data.local.mediastore.MediaStoreDataSource
import com.ferlagod.musika.domain.model.Album
import com.ferlagod.musika.domain.model.Artist
import com.ferlagod.musika.domain.model.Genre
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.MusicFolder
import com.ferlagod.musika.domain.repository.LibraryRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Caché en memoria de la biblioteca. MediaStore se consulta una vez al arrancar y de nuevo cuando
 * su ContentObserver avisa de cambios (agrupados con un debounce de 1 s).
 */
@Singleton
class LibraryRepositoryImpl @Inject constructor(
    private val dataSource: MediaStoreDataSource,
    @ApplicationScope private val appScope: CoroutineScope,
    @IoDispatcher private val io: CoroutineDispatcher,
    @DefaultDispatcher private val cpu: CoroutineDispatcher,
) : LibraryRepository {

    private val tracks = MutableStateFlow<List<LocalTrack>?>(null)
    private val loadMutex = Mutex()
    @Volatile private var observing = false

    private val loadedTracks: Flow<List<LocalTrack>> =
        tracks.onStart { ensureLoaded() }.filterNotNull()

    private fun <T> derived(transform: (List<LocalTrack>) -> T): Flow<T> =
        loadedTracks.map(transform).flowOn(cpu)
            .shareIn(appScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val albums = derived(LibraryGrouping::albums)
    private val artists = derived(LibraryGrouping::artists)
    private val genres = derived(LibraryGrouping::genres)
    private val folders = derived { LibraryGrouping.folderTree(it, ::volumeLabel) }

    override fun observeTracks(): Flow<List<LocalTrack>> = loadedTracks
    override fun observeAlbums(): Flow<List<Album>> = albums
    override fun observeArtists(): Flow<List<Artist>> = artists
    override fun observeGenres(): Flow<List<Genre>> = genres
    override fun observeFolderTree(): Flow<List<MusicFolder>> = folders

    override suspend fun getAllTracks(): List<LocalTrack> {
        ensureLoaded()
        return tracks.filterNotNull().first()
    }

    /** Índice por id de la última lista cargada; se reconstruye solo cuando la lista cambia. */
    @Volatile private var index: Pair<List<LocalTrack>, Map<Long, LocalTrack>>? = null

    override suspend fun getTracksByIds(ids: List<Long>): List<LocalTrack> {
        if (ids.isEmpty()) return emptyList()
        val all = getAllTracks()
        val byId = index?.takeIf { it.first === all }?.second
            ?: all.associateBy { it.id }.also { index = all to it }
        return ids.mapNotNull { byId[it] }
    }

    override suspend fun refresh() {
        val fresh = withContext(io) { dataSource.queryTracks() }.let { withContext(cpu) { LibraryGrouping.byTitle(it) } }
        // MediaStore avisa de cambios a menudo (escaneos de otras apps, descargas...). Si la lista es
        // idéntica no se publica: así no se recalculan álbumes/carpetas ni se recompone la UI.
        if (fresh != tracks.value) tracks.value = fresh
        startObservingChanges()
    }

    private suspend fun ensureLoaded() {
        if (tracks.value != null) return
        loadMutex.withLock { if (tracks.value == null) refresh() }
    }

    @OptIn(FlowPreview::class)
    private fun startObservingChanges() {
        if (observing) return
        observing = true
        dataSource.changes()
            .debounce(1_000)
            .onEach { refresh() }
            .launchIn(appScope)
    }

    private fun volumeLabel(volume: String): String =
        if (volume == "external_primary") "Almacenamiento interno" else "Tarjeta SD ($volume)"
}
