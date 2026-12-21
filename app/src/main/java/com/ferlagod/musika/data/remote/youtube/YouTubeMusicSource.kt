package com.ferlagod.musika.data.remote.youtube

import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.domain.model.RemoteResults
import com.ferlagod.musika.domain.model.RemoteTrack
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService.LinkType
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Audio listo para descargar de una página de YouTube. */
data class ResolvedAudio(
    val streamUrl: String,
    /** Extensión del contenedor (`m4a`, `webm`). */
    val extension: String,
    val mimeType: String,
    val bitrate: Int,
    val title: String,
    val uploader: String,
    val durationMs: Long?,
    val thumbnailUrl: String?,
    /** Álbum y año, si la descripción es la automática de un sello. */
    val album: String? = null,
    val year: Int? = null,
)

/** Playlist pública encontrada en YouTube Music (para explorar géneros). */
data class RemotePlaylist(
    val title: String,
    val owner: String?,
    val url: String,
    val artworkUrl: String?,
    val trackCount: Int?,
)

/** Búsqueda en YouTube Music y extracción de audio mediante NewPipeExtractor. */
@Singleton
class YouTubeMusicSource @Inject constructor(
    private val downloader: NewPipeDownloader,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    @Volatile private var initialized = false

    private fun ensureInit() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val locale = Locale.getDefault()
            NewPipe.init(
                downloader,
                Localization.fromLocale(locale),
                ContentCountry(locale.country.ifBlank { "ES" }),
            )
            initialized = true
        }
    }

    /** Canciones de YouTube Music; si no hay ninguna, vídeos normales. */
    suspend fun searchSongs(query: String, limit: Int = 25): List<RemoteTrack> = withContext(io) {
        ensureInit()
        val songs = search(query, YoutubeSearchQueryHandlerFactory.MUSIC_SONGS)
        val items = songs.ifEmpty { search(query, YoutubeSearchQueryHandlerFactory.VIDEOS) }
        items.take(limit).map { it.toRemote() }
    }

    /** Playlists públicas de YouTube Music (p. ej. para explorar por género musical). */
    suspend fun searchPlaylists(query: String, limit: Int = 8): List<RemotePlaylist> = withContext(io) {
        ensureInit()
        val items = searchPlaylistItems(query, YoutubeSearchQueryHandlerFactory.MUSIC_PLAYLISTS)
            .ifEmpty { searchPlaylistItems(query, YoutubeSearchQueryHandlerFactory.PLAYLISTS) }
        items
            .filter { it.url.isNotBlank() && it.name.isNotBlank() }
            .distinctBy { it.url }
            .take(limit)
            .map { item ->
                RemotePlaylist(
                    title = item.name.trim(),
                    owner = item.uploaderName?.trim()?.takeIf { it.isNotEmpty() },
                    url = item.url,
                    artworkUrl = bestImage(item.thumbnails),
                    trackCount = item.streamCount.takeIf { it > 0 }?.toInt(),
                )
            }
    }

    /** Álbumes de YouTube Music (son listas): para abrir una novedad y poder descargarla. */
    suspend fun searchAlbums(query: String, limit: Int = 5): List<RemotePlaylist> = withContext(io) {
        ensureInit()
        searchPlaylistItems(query, YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS)
            .filter { it.url.isNotBlank() && it.name.isNotBlank() }
            .take(limit)
            .map { item ->
                RemotePlaylist(
                    title = item.name.trim(),
                    owner = item.uploaderName?.trim()?.takeIf { it.isNotEmpty() },
                    url = item.url,
                    artworkUrl = bestImage(item.thumbnails),
                    trackCount = item.streamCount.takeIf { it > 0 }?.toInt(),
                )
            }
    }

    private fun searchPlaylistItems(query: String, filter: String): List<PlaylistInfoItem> {
        val extractor = ServiceList.YouTube.getSearchExtractor(query, listOf(filter), "")
        extractor.fetchPage()
        return extractor.initialPage.items.filterIsInstance<PlaylistInfoItem>()
    }

    private fun search(query: String, filter: String): List<StreamInfoItem> {
        val extractor = ServiceList.YouTube.getSearchExtractor(query, listOf(filter), "")
        extractor.fetchPage()
        return extractor.initialPage.items.filterIsInstance<StreamInfoItem>()
    }

    /** Foto del artista en YouTube Music (su canal), o `null` si no aparece. */
    suspend fun artistImage(name: String): String? = withContext(io) {
        ensureInit()
        val extractor = ServiceList.YouTube.getSearchExtractor(name, listOf(YoutubeSearchQueryHandlerFactory.MUSIC_ARTISTS), "")
        extractor.fetchPage()
        val channels = extractor.initialPage.items.filterIsInstance<ChannelInfoItem>()
        val wanted = com.ferlagod.musika.data.discover.MusicMatching.normalize(name)
        val match = channels.firstOrNull { com.ferlagod.musika.data.discover.MusicMatching.normalize(it.name) == wanted }
            ?: channels.firstOrNull()
        bestImage(match?.thumbnails)
    }

    /**
     * Mix automático de YouTube Music («radio») a partir de una canción: mezcla la canción con otras
     * de artistas parecidos. Devuelve la URL de la lista y la canción usada como semilla.
     */
    suspend fun mixFor(artist: String): Pair<String, RemoteTrack>? {
        val wanted = com.ferlagod.musika.data.discover.MusicMatching.artistKey(artist)
        val seed = searchSongs(artist, limit = 8).firstOrNull {
            val got = com.ferlagod.musika.data.discover.MusicMatching.normalize(it.artist)
            got == wanted || wanted in got
        } ?: return null
        val videoId = seed.sourceUrl?.let(::videoId) ?: return null
        return "https://www.youtube.com/watch?v=$videoId&list=RDAMVM$videoId" to seed
    }

    /** Como [mixFor], pero a partir de una canción concreta (p. ej. una de Favoritas). */
    suspend fun mixForSong(title: String, artist: String, durationMs: Long?): Pair<String, RemoteTrack>? {
        val candidates = searchSongs("$artist $title", limit = 8)
        val seed = com.ferlagod.musika.data.discover.MusicMatching.bestSource(candidates, title, artist, durationMs) ?: return null
        val videoId = seed.sourceUrl?.let(::videoId) ?: return null
        return "https://www.youtube.com/watch?v=$videoId&list=RDAMVM$videoId" to seed
    }

    /** Primeras canciones de una lista (los mix son casi infinitos: se lee solo la primera página). */
    suspend fun playlist(url: String, maxItems: Int = 50): RemoteResults = withContext(io) {
        ensureInit()
        val service = ServiceList.YouTube
        val info = PlaylistInfo.getInfo(service, url)
        val items = info.relatedItems.toMutableList()
        var next = info.nextPage
        while (next != null && items.size < maxItems) {
            val page = PlaylistInfo.getMoreItems(service, url, next)
            items += page.items
            next = if (page.hasNextPage()) page.nextPage else null
        }
        RemoteResults(items.take(maxItems).map { it.toRemote() }.distinctBy { it.sourceUrl }, playlistTitle = info.name)
    }

    /** Si [text] es un enlace de YouTube, devuelve su vídeo o las canciones de su lista; si no, `null`. */
    suspend fun fromUrl(text: String, maxItems: Int = 200): RemoteResults? = withContext(io) {
        if (!text.startsWith("http", ignoreCase = true)) return@withContext null
        ensureInit()
        val service = ServiceList.YouTube
        when (runCatching { service.getLinkTypeByUrl(text) }.getOrNull()) {
            LinkType.STREAM -> {
                val info = StreamInfo.getInfo(service, text)
                val (artist, title) = VideoTitles.split(info.name, info.uploaderName.orEmpty())
                RemoteResults(
                    listOf(
                        RemoteTrack(
                            title = title,
                            artist = artist,
                            durationMs = info.duration.takeIf { it > 0 }?.times(1000),
                            sourceUrl = info.url,
                            artworkUrl = bestImage(info.thumbnails),
                        ),
                    ),
                )
            }
            LinkType.PLAYLIST -> playlist(text, maxItems)
            else -> null
        }
    }

    /**
     * Elige el mejor audio de [pageUrl]: AAC/M4A (se puede etiquetar y lo lee cualquier
     * reproductor); si no hay, el de mayor calidad disponible.
     */
    suspend fun resolveAudio(pageUrl: String): ResolvedAudio = withContext(io) {
        ensureInit()
        val info = StreamInfo.getInfo(ServiceList.YouTube, pageUrl)
        val candidates = info.audioStreams.filter {
            it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && isOriginalTrack(it)
        }
        val best = candidates.filter { it.format == MediaFormat.M4A }.maxByOrNull { it.averageBitrate }
            ?: candidates.maxByOrNull { it.averageBitrate }
            ?: throw IllegalStateException("No hay audio descargable para $pageUrl")
        val described = YouTubeDescription.parse(runCatching { info.description?.content() }.getOrNull())
        ResolvedAudio(
            streamUrl = best.content,
            extension = best.format?.suffix ?: "m4a",
            mimeType = best.format?.mimeType ?: "audio/mp4",
            bitrate = best.averageBitrate,
            title = info.name,
            uploader = cleanArtist(info.uploaderName),
            durationMs = info.duration.takeIf { it > 0 }?.times(1000),
            thumbnailUrl = bestImage(info.thumbnails),
            album = described?.album,
            year = described?.year,
        )
    }

    /** Descarta pistas de audio dobladas o descriptivas: solo la original o la única que haya. */
    private fun isOriginalTrack(stream: AudioStream): Boolean {
        val type = stream.audioTrackType ?: return true
        return type.name == "ORIGINAL"
    }

    /** Las canciones de YouTube Music ya traen título y artista; los vídeos se separan del título. */
    private fun StreamInfoItem.toRemote(): RemoteTrack {
        val isMusic = url.contains("music.youtube.com")
        val (artist, title) = if (isMusic) cleanArtist(uploaderName) to name else VideoTitles.split(name, uploaderName.orEmpty())
        return toRemote(title, artist)
    }

    private fun StreamInfoItem.toRemote(title: String, artist: String) = RemoteTrack(
        title = title,
        artist = artist,
        durationMs = duration.takeIf { it > 0 }?.times(1000),
        sourceUrl = url,
        artworkUrl = bestImage(thumbnails),
    )

    companion object {
        /** Los canales automáticos de YouTube se llaman «Artista - Topic». */
        fun cleanArtist(raw: String?): String =
            raw.orEmpty().removeSuffix(" - Topic").removeSuffix(" - Tema").trim()

        /** Mayor miniatura; las de YouTube Music se piden a 600 px. */
        fun bestImage(images: List<Image>?): String? {
            val url = images.orEmpty().maxByOrNull { it.width }?.url ?: return null
            return upscaleArtwork(url)
        }

        fun upscaleArtwork(url: String): String =
            if ("googleusercontent.com" in url || "ggpht.com" in url) {
                url.replace(Regex("""=(?:w\d+-h\d+|s\d+)[^/]*$"""), "=w600-h600-l90-rj")
            } else {
                url
            }

        /** `...watch?v=ID&...` → `ID`. */
        fun videoId(url: String): String? =
            Regex("""[?&]v=([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)
                ?: Regex("""youtu\.be/([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)
    }
}
