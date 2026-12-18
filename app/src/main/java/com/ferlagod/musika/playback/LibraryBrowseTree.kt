package com.ferlagod.musika.playback

import android.content.Context
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import com.ferlagod.musika.BuildConfig
import com.ferlagod.musika.R
import com.ferlagod.musika.data.local.mediastore.LibraryGrouping
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.MusicFolder
import com.ferlagod.musika.domain.repository.FavoritesRepository
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.PlayHistoryRepository
import com.ferlagod.musika.domain.repository.PlaylistRepository
import com.ferlagod.musika.domain.repository.QueueRepository
import com.ferlagod.musika.domain.usecase.LibrarySearch
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Árbol de navegación para Android Auto y otros navegadores Media3. Cuatro pestañas raíz (el máximo
 * que muestra Android Auto):
 *
 * ```
 * root
 * ├── recent     → «Continuar escuchando» (colas) + «Escuchado recientemente» (pistas)
 * ├── library    → albums (cuadrícula) → pistas · artists → pistas · songs
 * ├── folders    → carpetas reales → subcarpetas + pistas
 * └── playlists  → favorites + cada lista → pistas
 * ```
 *
 * Tocar una pista reproduce todo su contexto (álbum, carpeta, lista...) empezando por ella.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class LibraryBrowseTree @Inject constructor(
    @ApplicationContext private val context: Context,
    private val library: LibraryRepository,
    private val queues: QueueRepository,
    private val playlists: PlaylistRepository,
    private val favorites: FavoritesRepository,
    private val history: PlayHistoryRepository,
    private val librarySearch: LibrarySearch,
) {
    fun root(): MediaItem = browsableItem(MediaIds.ROOT, context.getString(R.string.app_name))

    /** Raíz que piden el coche y SystemUI para ofrecer «seguir escuchando». */
    fun recentRoot(): MediaItem = browsableItem(MediaIds.RECENT_ROOT, context.getString(R.string.auto_recent))

    /** Estilo por defecto: listas (más legibles conduciendo); los álbumes piden cuadrícula. */
    fun rootExtras(): Bundle = Bundle().apply {
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
    }

    suspend fun children(parentId: String, page: Int, pageSize: Int): List<MediaItem> {
        val all: List<MediaItem> = when (parentId) {
            MediaIds.ROOT -> rootTabs()
            MediaIds.RECENT_ROOT -> listOfNotNull(resumeItem())
            MediaIds.RECENT -> queueItems(group = context.getString(R.string.auto_group_continue)) + recentTrackItems()
            MediaIds.LIBRARY -> libraryNodes()
            MediaIds.FOLDERS -> folderRootItems()
            MediaIds.PLAYLISTS -> playlistItems()
            MediaIds.QUEUES -> queueItems(group = null)
            MediaIds.ALBUMS -> albumItems()
            MediaIds.ARTISTS -> artistItems()
            else -> MediaIds.folderOf(parentId)?.let { (volume, path) -> findFolder(volume, path)?.let { folderChildren(it) } }
                ?: tracksForContext(parentId).map { it.toMediaItem(MediaIds.trackInContext(parentId, it.id)) }
        }
        return all.page(page, pageSize)
    }

    suspend fun item(mediaId: String): MediaItem? {
        MediaIds.trackIdOf(mediaId)?.let { id ->
            return library.getTracksByIds(listOf(id)).firstOrNull()?.toMediaItem(mediaId)
        }
        return when (mediaId) {
            MediaIds.ROOT -> root()
            MediaIds.RECENT_ROOT -> recentRoot()
            MediaIds.RECENT, MediaIds.LIBRARY, MediaIds.FOLDERS, MediaIds.PLAYLISTS -> rootTabs().firstOrNull { it.mediaId == mediaId }
            MediaIds.ALBUMS, MediaIds.ARTISTS, MediaIds.SONGS -> libraryNodes().firstOrNull { it.mediaId == mediaId }
            else -> null
        }
    }

    // --- Raíz y nodos fijos ---

    private fun rootTabs(): List<MediaItem> = listOf(
        browsableItem(
            MediaIds.RECENT, context.getString(R.string.auto_recent),
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, artworkUri = iconUri("ic_auto_recent"),
        ),
        browsableItem(
            MediaIds.LIBRARY, context.getString(R.string.tab_library),
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, artworkUri = iconUri("ic_auto_library"),
        ),
        browsableItem(
            MediaIds.FOLDERS, context.getString(R.string.tab_folders),
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, artworkUri = iconUri("ic_auto_folder"),
        ),
        browsableItem(
            MediaIds.PLAYLISTS, context.getString(R.string.tab_playlists),
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, artworkUri = iconUri("ic_auto_playlists"),
        ),
    )

    private fun libraryNodes(): List<MediaItem> = listOf(
        browsableItem(
            MediaIds.ALBUMS, context.getString(R.string.tab_albums),
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS,
            extras = Bundle().apply {
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
            },
        ),
        browsableItem(MediaIds.ARTISTS, context.getString(R.string.tab_artists), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS),
        browsableItem(MediaIds.SONGS, context.getString(R.string.tab_songs), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
    )

    // --- Recientes y colas ---

    /** La cola activa como elemento reproducible: reanuda donde se quedó. */
    private suspend fun resumeItem(): MediaItem? {
        val queue = queues.getActiveQueue()?.takeIf { !it.isEmpty } ?: return null
        val current = queue.currentTrackId?.let { library.getTracksByIds(listOf(it)).firstOrNull() }
        return browsableItem(
            mediaId = MediaIds.queue(queue.id),
            title = current?.title ?: queue.name,
            subtitle = current?.artist ?: queue.name,
            mediaType = MediaMetadata.MEDIA_TYPE_MUSIC,
            artworkUri = current?.let { ArtworkProvider.uriFor(it).toString() },
            playable = true,
            browsable = false,
        )
    }

    private suspend fun queueItems(group: String?): List<MediaItem> {
        val all = queues.observeQueues().first().filter { !it.isEmpty }
        val current = library.getTracksByIds(all.mapNotNull { it.currentTrackId }).associateBy { it.id }
        return all.map { q ->
            val track = q.currentTrackId?.let(current::get)
            browsableItem(
                mediaId = MediaIds.queue(q.id),
                title = q.name,
                subtitle = track?.let { "${it.title} · ${it.artist}" } ?: songCount(q.trackIds.size),
                mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                artworkUri = track?.let { ArtworkProvider.uriFor(it).toString() },
                playable = true,
                browsable = false,
                extras = group?.let { groupTitle(it) },
            )
        }
    }

    private suspend fun recentTrackItems(): List<MediaItem> {
        val extras = groupTitle(context.getString(R.string.auto_group_recent))
        return recentTracks().map { it.toMediaItem(MediaIds.trackInContext(MediaIds.RECENT, it.id), extras) }
    }

    private suspend fun recentTracks(): List<LocalTrack> =
        library.getTracksByIds(history.observeRecentTrackIds(RECENT_LIMIT).first())

    // --- Biblioteca ---

    private suspend fun albumItems(): List<MediaItem> {
        val covers = library.getAllTracks().associateBy { it.contentUri }
        return library.observeAlbums().first().map { a ->
            browsableItem(
                mediaId = MediaIds.album(a.id),
                title = a.title,
                subtitle = a.artist,
                mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                artworkUri = covers[a.coverTrackUri]?.let { ArtworkProvider.uriFor(it).toString() },
            )
        }
    }

    private suspend fun artistItems(): List<MediaItem> = library.observeArtists().first().map { a ->
        browsableItem(
            mediaId = MediaIds.artist(a.id),
            title = a.name,
            subtitle = songCount(a.trackCount),
            mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
        )
    }

    // --- Carpetas ---

    /** Con un solo volumen se entra directamente en él, como en la pestaña Carpetas de la app. */
    private suspend fun folderRootItems(): List<MediaItem> {
        val roots = library.observeFolderTree().first()
        return roots.singleOrNull()?.let { folderChildren(it) } ?: roots.map(::folderItem)
    }

    private suspend fun folderChildren(node: MusicFolder): List<MediaItem> {
        val contextId = MediaIds.folder(node.volumeName, node.path)
        return node.subfolders.map(::folderItem) +
            tracksInFolder(node.volumeName, node.path).map { it.toMediaItem(MediaIds.trackInContext(contextId, it.id)) }
    }

    private fun folderItem(folder: MusicFolder): MediaItem = browsableItem(
        mediaId = MediaIds.folder(folder.volumeName, folder.path),
        title = folder.name,
        subtitle = songCount(folder.totalTrackCount),
        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
    )

    private suspend fun findFolder(volume: String, path: String): MusicFolder? {
        fun find(node: MusicFolder): MusicFolder? = when {
            node.path == path -> node
            else -> node.subfolders.firstOrNull { path == it.path || path.startsWith(it.path + "/") }?.let(::find)
        }
        return library.observeFolderTree().first().firstOrNull { it.volumeName == volume }?.let(::find)
    }

    private suspend fun tracksInFolder(volume: String, path: String): List<LocalTrack> =
        library.getAllTracks().filter { it.volumeName == volume && it.folderPath == path }.sortedWith(LibraryGrouping.fileOrder)

    // --- Listas ---

    private suspend fun playlistItems(): List<MediaItem> {
        val favs = favorites.observeFavorites().first()
        val favoritesItem = favs.takeIf { it.isNotEmpty() }?.let {
            browsableItem(
                mediaId = MediaIds.FAVORITES,
                title = context.getString(R.string.favorites_title),
                subtitle = songCount(it.size),
                mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                artworkUri = it.first().let { t -> ArtworkProvider.uriFor(t).toString() },
            )
        }
        return listOfNotNull(favoritesItem) + playlists.observePlaylists().first().filter { it.tracks.isNotEmpty() }.map { p ->
            browsableItem(
                mediaId = MediaIds.playlist(p.id),
                title = p.name,
                subtitle = songCount(p.tracks.size),
                mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                artworkUri = ArtworkProvider.uriFor(p.tracks.first()).toString(),
            )
        }
    }

    // --- Reproducción ---

    /**
     * Completa los elementos que llegan de un controlador (sin URI). Una sola pista con contexto se
     * expande a todo su álbum/artista/carpeta/lista empezando por ella.
     */
    suspend fun resolveForPlayback(items: List<MediaItem>, startIndex: Int, startPositionMs: Long): MediaItemsWithStartPosition {
        val single = items.singleOrNull()
        val context = single?.let { MediaIds.contextOf(it.mediaId) }
        val trackId = single?.let { MediaIds.trackIdOf(it.mediaId) }
        if (context != null && trackId != null) {
            val tracks = tracksForContext(context)
            val index = tracks.indexOfFirst { it.id == trackId }.coerceAtLeast(0)
            return MediaItemsWithStartPosition(tracks.map { it.toMediaItem() }, index, startPositionMs)
        }
        val resolved = resolveForAdd(items)
        val index = if (resolved.size == items.size) startIndex else 0
        return MediaItemsWithStartPosition(resolved, index.coerceIn(0, (resolved.size - 1).coerceAtLeast(0)), startPositionMs)
    }

    /** Convierte cada elemento a una pista reproducible; descarta lo que ya no existe. */
    suspend fun resolveForAdd(items: List<MediaItem>): List<MediaItem> {
        val ids = items.mapNotNull { MediaIds.trackIdOf(it.mediaId) }
        return library.getTracksByIds(ids).map { it.toMediaItem() }
    }

    // --- Búsqueda (por voz o con el teclado del coche) ---

    /** Resultados navegables de [query]: tocar uno reproduce todos los resultados desde él. */
    suspend fun searchItems(query: String): List<MediaItem> {
        val contextId = MediaIds.search(query)
        return search(query).map { it.toMediaItem(MediaIds.trackInContext(contextId, it.id)) }
    }

    /**
     * «Pon X en Musika». El Asistente puede mandar el título/artista/álbum por separado en [extras];
     * si no, se busca el texto completo. `null` si la petición viene vacía (reanudar) o no hay nada.
     */
    suspend fun playFromSearch(query: String, extras: Bundle?): MediaItemsWithStartPosition? {
        val tracks = tracksFromSearch(query, extras)
        if (tracks.isEmpty()) return null
        return MediaItemsWithStartPosition(tracks.map { it.toMediaItem() }, 0, 0)
    }

    /** Pistas para una búsqueda por voz; la usan Android Auto y el Asistente en el móvil. */
    suspend fun tracksFromSearch(query: String, extras: Bundle?): List<LocalTrack> {
        val title = extras?.getString(MediaStore.EXTRA_MEDIA_TITLE)
        val artist = extras?.getString(MediaStore.EXTRA_MEDIA_ARTIST)
        val album = extras?.getString(MediaStore.EXTRA_MEDIA_ALBUM)
        val tracks = when {
            !title.isNullOrBlank() -> search(title).filter { artist.isNullOrBlank() || matches(it.artist, artist) }
            !album.isNullOrBlank() -> search(album).filter { matches(it.album, album) }
            !artist.isNullOrBlank() -> search(artist)
            else -> search(query)
        }.ifEmpty { if (query.isNotBlank()) search(query) else emptyList() }
        return tracks
    }

    suspend fun search(query: String): List<LocalTrack> = librarySearch.tracksToPlay(query)

    private fun matches(value: String, wanted: String): Boolean =
        LibrarySearch.normalize(wanted) in LibrarySearch.normalize(value)

    private suspend fun tracksForContext(context: String): List<LocalTrack> {
        MediaIds.albumIdOf(context)?.let { albumId ->
            return library.getAllTracks().filter { it.albumKey == albumId }.sortedWith(LibraryGrouping.albumTrackOrder)
        }
        MediaIds.artistIdOf(context)?.let { artistId ->
            val name = library.observeArtists().first().firstOrNull { it.id == artistId }?.name ?: return emptyList()
            return LibraryGrouping.tracksOfArtist(library.getAllTracks(), name)
        }
        MediaIds.playlistIdOf(context)?.let { id ->
            return playlists.observePlaylists().first().firstOrNull { it.id == id }?.tracks.orEmpty()
        }
        MediaIds.folderOf(context)?.let { (volume, path) -> return tracksInFolder(volume, path) }
        MediaIds.searchQueryOf(context)?.let { return search(it) }
        return when (context) {
            MediaIds.SONGS -> library.getAllTracks()
            MediaIds.RECENT -> recentTracks()
            MediaIds.FAVORITES -> favorites.observeFavorites().first()
            else -> emptyList()
        }
    }

    // --- Utilidades ---

    private fun songCount(n: Int): String = context.resources.getQuantityString(R.plurals.auto_song_count, n, n)

    private fun groupTitle(title: String): Bundle =
        Bundle().apply { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, title) }

    /** Icono vectorial de pestaña para Android Auto (debe ser un recurso, no un mapa de bits). */
    private fun iconUri(name: String): String = "android.resource://${BuildConfig.APPLICATION_ID}/drawable/$name"

    private fun <T> List<T>.page(page: Int, pageSize: Int): List<T> {
        if (pageSize <= 0 || pageSize == Int.MAX_VALUE) return this
        val from = page.toLong() * pageSize
        if (from >= size) return emptyList()
        return subList(from.toInt(), minOf(size, (from + pageSize).toInt()))
    }

    private companion object {
        const val RECENT_LIMIT = 30
    }
}
