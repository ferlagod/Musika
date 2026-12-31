package com.ferlagod.musika.data.repository

import android.content.Context
import com.ferlagod.musika.R
import dagger.hilt.android.qualifiers.ApplicationContext
import com.ferlagod.musika.core.di.ApplicationScope
import com.ferlagod.musika.core.di.DefaultDispatcher
import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.data.library.PendingDeletions
import com.ferlagod.musika.data.library.TrackIdentity
import com.ferlagod.musika.data.local.mediastore.LibraryGrouping
import com.ferlagod.musika.data.local.mediastore.MediaStoreDataSource
import com.ferlagod.musika.domain.model.Album
import com.ferlagod.musika.domain.model.Artist
import com.ferlagod.musika.domain.model.Genre
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.MusicFolder
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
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
 *
 * Los filtros de Ajustes (duración mínima, carpetas excluidas) se aplican aquí, sobre la caché: al
 * cambiarlos, toda la biblioteca se recalcula al momento sin volver a consultar MediaStore.
 */
@Singleton
class LibraryRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataSource: MediaStoreDataSource,
    private val settings: SettingsRepository,
    private val identity: TrackIdentity,
    pendingDeletions: PendingDeletions,
    @ApplicationScope private val appScope: CoroutineScope,
    @IoDispatcher private val io: CoroutineDispatcher,
    @DefaultDispatcher private val cpu: CoroutineDispatcher,
) : LibraryRepository {

    private val tracks = MutableStateFlow<List<LocalTrack>?>(null)
    private val loadMutex = Mutex()
    @Volatile private var observing = false

    /**
     * Todas las pistas de MediaStore sin los filtros de Ajustes, salvo las marcadas con «No me
     * gusta» que aún esperan a que se borre su archivo: esas no aparecen en ningún sitio.
     */
    private val allTracks: Flow<List<LocalTrack>> =
        combine(tracks.onStart { ensureLoaded() }.filterNotNull(), pendingDeletions.ids) { all, hidden ->
            if (hidden.isEmpty()) all else all.filterNot { it.id in hidden }
        }
            .distinctUntilChanged()
            .shareIn(appScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val filter = settings.libraryFilter

    /** Pistas visibles. Compartidas: el filtro se calcula una vez para todos los observadores. */
    private val loadedTracks: Flow<List<LocalTrack>> =
        combine(allTracks, filter) { all, f -> f.apply(all) }
            .distinctUntilChanged()
            .flowOn(cpu)
            .shareIn(appScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private fun <T> derived(transform: (List<LocalTrack>) -> T): Flow<T> =
        loadedTracks.map(transform).flowOn(cpu)
            .shareIn(appScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val albums = derived(LibraryGrouping::albums)
    private val artists = derived(LibraryGrouping::artists)
    private val genres = derived(LibraryGrouping::genres)
    private val folders = derived { LibraryGrouping.folderTree(it, ::volumeLabel) }

    override fun observeTracks(): Flow<List<LocalTrack>> = loadedTracks
    override fun observeAllTracks(): Flow<List<LocalTrack>> = allTracks
    override fun observeAlbums(): Flow<List<Album>> = albums
    override fun observeArtists(): Flow<List<Artist>> = artists
    override fun observeGenres(): Flow<List<Genre>> = genres
    override fun observeFolderTree(): Flow<List<MusicFolder>> = folders

    override suspend fun getAllTracks(): List<LocalTrack> = loadedTracks.first()

    private suspend fun unfilteredTracks(): List<LocalTrack> {
        ensureLoaded()
        return allTracks.first()
    }

    /** Índice por id de la última lista cargada; se reconstruye solo cuando la lista cambia. */
    @Volatile private var index: Pair<List<LocalTrack>, Map<Long, LocalTrack>>? = null

    override suspend fun getTracksByIds(ids: List<Long>): List<LocalTrack> {
        if (ids.isEmpty()) return emptyList()
        val all = unfilteredTracks()
        val byId = index?.takeIf { it.first === all }?.second
            ?: all.associateBy { it.id }.also { index = all to it }
        return ids.mapNotNull { byId[it] }
    }

    override suspend fun refresh() {
        val onlyMusic = settings.settings.first().onlyMusicFolder
        val fresh = withContext(io) { dataSource.queryTracks(onlyMusic) }.let { withContext(cpu) { LibraryGrouping.byTitle(it) } }
        // MediaStore avisa de cambios a menudo (escaneos de otras apps, descargas...). Si la lista es
        // idéntica no se publica: así no se recalculan álbumes/carpetas ni se recompone la UI.
        if (fresh != tracks.value) {
            // Antes de publicar: quien lea favoritas, listas o colas ya encuentra los ids correctos
            try {
                withContext(io) { identity.reconcile(fresh) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("LibraryRepository", "No se pudieron comprobar los ids de las canciones", e)
            }
            tracks.value = fresh
        }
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
            .onEach { refreshSafely() }
            .launchIn(appScope)
        settings.settings
            .map { it.onlyMusicFolder }
            .distinctUntilChanged()
            .onEach { refreshSafely() }
            .launchIn(appScope)
    }

    /**
     * Recarga en segundo plano. Un fallo inesperado de MediaStore (cursor ilegible, proveedor
     * reiniciándose...) no puede cerrar la app ni dejar de observar cambios: se conserva la
     * biblioteca anterior y se reintenta con el siguiente aviso.
     */
    private suspend fun refreshSafely() {
        try {
            refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("LibraryRepository", "No se pudo recargar la biblioteca", e)
        }
    }

    private fun volumeLabel(volume: String): String =
        if (volume == "external_primary") context.getString(R.string.volume_internal) else context.getString(R.string.volume_sd, volume)
}
