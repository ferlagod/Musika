package com.ferlagod.musika.domain.usecase

import com.ferlagod.musika.data.local.mediastore.LibraryGrouping
import com.ferlagod.musika.domain.model.Album
import com.ferlagod.musika.domain.model.Artist
import com.ferlagod.musika.domain.model.Genre
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.MusicFolder
import com.ferlagod.musika.domain.model.Playlist
import com.ferlagod.musika.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.first
import java.text.Normalizer
import javax.inject.Inject

/** Resultados de buscar en la biblioteca local, ya ordenados por relevancia. */
data class SearchResults(
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val tracks: List<LocalTrack> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val genres: List<Genre> = emptyList(),
    val folders: List<MusicFolder> = emptyList(),
) {
    val isEmpty: Boolean
        get() = artists.isEmpty() && albums.isEmpty() && tracks.isEmpty() &&
            playlists.isEmpty() && genres.isEmpty() && folders.isEmpty()
}

/**
 * Búsqueda en la biblioteca local, compartida por la pantalla Buscar y Android Auto (voz y teclado).
 * No distingue mayúsculas ni tildes («cancion» encuentra «Canción»).
 */
class LibrarySearch @Inject constructor(private val library: LibraryRepository) {

    suspend fun search(query: String): SearchResults =
        search(query, library.getAllTracks(), library.observeAlbums().first(), library.observeArtists().first())

    /**
     * Para reproducir directamente: si el texto es exactamente un artista o un álbum se devuelve
     * entero en su orden; si no, las canciones que coinciden.
     */
    suspend fun tracksToPlay(query: String): List<LocalTrack> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val all = library.getAllTracks()
        library.observeArtists().first().firstOrNull { normalize(it.name) == q }?.let {
            return LibraryGrouping.tracksOfArtist(all, it.name)
        }
        library.observeAlbums().first().firstOrNull { normalize(it.title) == q }?.let { a ->
            return all.filter { it.albumKey == a.id }.sortedWith(LibraryGrouping.albumTrackOrder)
        }
        return rankTracks(q, all)
    }

    companion object {
        private val DIACRITICS = Regex("\\p{Mn}+")
        const val TRACK_LIMIT = 100
        private const val GROUP_LIMIT = 20

        fun normalize(s: String): String =
            Normalizer.normalize(s, Normalizer.Form.NFD).replace(DIACRITICS, "").lowercase().trim()

        /**
         * [folders] son las raíces del árbol de carpetas: se busca en todas sus subcarpetas por nombre.
         */
        fun search(
            query: String,
            tracks: List<LocalTrack>,
            albums: List<Album>,
            artists: List<Artist>,
            playlists: List<Playlist> = emptyList(),
            genres: List<Genre> = emptyList(),
            folders: List<MusicFolder> = emptyList(),
        ): SearchResults {
            val q = normalize(query)
            if (q.isEmpty()) return SearchResults()
            return SearchResults(
                playlists = rankByName(q, playlists) { it.name },
                genres = rankByName(q, genres) { it.name },
                folders = rankByName(q, LibraryGrouping.flatten(folders)) { it.name },
                artists = rankByName(q, artists) { it.name },
                albums = rankByName(q, albums) { "${it.title} ${it.artist}" }.let { byText ->
                    // El título pesa más que el artista: se reordena con el título delante
                    val titled = rankByName(q, albums) { it.title }
                    (titled + byText).distinctBy { it.id }
                }.take(GROUP_LIMIT),
                tracks = rankTracks(q, tracks),
            )
        }

        /** Coincidencia exacta, luego «empieza por», luego «contiene» (al inicio de palabra antes). */
        private fun <T> rankByName(q: String, items: List<T>, name: (T) -> String): List<T> =
            items.mapNotNull { item -> textRank(q, normalize(name(item)))?.let { item to it } }
                .sortedBy { it.second }
                .map { it.first }
                .take(GROUP_LIMIT)

        fun rankTracks(q: String, tracks: List<LocalTrack>): List<LocalTrack> =
            tracks.mapNotNull { t ->
                val rank = textRank(q, normalize(t.title))
                    ?: textRank(q, normalize(t.artist))?.plus(10)
                    ?: textRank(q, normalize(t.album))?.plus(20)
                rank?.let { t to it }
            }.sortedBy { it.second }.map { it.first }.take(TRACK_LIMIT)

        private fun textRank(q: String, text: String): Int? = when {
            text == q -> 0
            text.startsWith(q) -> 1
            text.contains(" $q") -> 2
            q in text -> 3
            else -> null
        }
    }
}
