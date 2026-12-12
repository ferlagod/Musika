package com.ferlagod.musika.domain.usecase

import com.ferlagod.musika.data.local.mediastore.LibraryGrouping
import com.ferlagod.musika.domain.model.Album
import com.ferlagod.musika.domain.model.AlbumSort
import com.ferlagod.musika.domain.model.Artist
import com.ferlagod.musika.domain.model.ArtistSort
import com.ferlagod.musika.domain.model.FolderSort
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.MusicFolder
import com.ferlagod.musika.domain.model.TrackSort

/**
 * Ordenaciones de la biblioteca. Los criterios numéricos (año, duración, recuento...) van de mayor a
 * menor, que es lo que se busca al elegirlos; los empates se deshacen por nombre.
 */
object LibrarySorting {

    fun tracks(tracks: List<LocalTrack>, sort: TrackSort): List<LocalTrack> {
        val names = LibraryGrouping.nameOrder()
        val byTitle = compareBy(names) { t: LocalTrack -> t.title }
        val comparator: Comparator<LocalTrack> = when (sort) {
            TrackSort.TITLE_ASC -> byTitle
            TrackSort.TITLE_DESC -> byTitle.reversed()
            TrackSort.ARTIST -> compareBy(names) { t: LocalTrack -> t.artist }
                .thenBy(names) { it.album }.then(LibraryGrouping.albumTrackOrder)
            TrackSort.ALBUM -> compareBy(names) { t: LocalTrack -> t.album }.then(LibraryGrouping.albumTrackOrder)
            TrackSort.DATE_ADDED -> compareByDescending<LocalTrack> { it.dateAddedEpochSec }.then(byTitle)
            TrackSort.DURATION -> compareByDescending<LocalTrack> { it.durationMs }.then(byTitle)
            // Sin año al final
            TrackSort.YEAR -> compareByDescending<LocalTrack> { it.year ?: Int.MIN_VALUE }.then(byTitle)
        }
        return tracks.sortedWith(comparator)
    }

    fun albums(albums: List<Album>, sort: AlbumSort): List<Album> {
        val names = LibraryGrouping.nameOrder()
        val byTitle = compareBy(names) { a: Album -> a.title }
        val comparator: Comparator<Album> = when (sort) {
            AlbumSort.TITLE -> byTitle
            AlbumSort.ARTIST -> compareBy(names) { a: Album -> a.artist }
                .thenByDescending { it.year ?: Int.MIN_VALUE }.then(byTitle)
            AlbumSort.YEAR -> compareByDescending<Album> { it.year ?: Int.MIN_VALUE }.then(byTitle)
            AlbumSort.TRACK_COUNT -> compareByDescending<Album> { it.trackCount }.then(byTitle)
        }
        return albums.sortedWith(comparator)
    }

    fun artists(artists: List<Artist>, sort: ArtistSort): List<Artist> {
        val byName = compareBy(LibraryGrouping.nameOrder()) { a: Artist -> a.name }
        val comparator: Comparator<Artist> = when (sort) {
            ArtistSort.NAME -> byName
            ArtistSort.TRACK_COUNT -> compareByDescending<Artist> { it.trackCount }.then(byName)
            ArtistSort.ALBUM_COUNT -> compareByDescending<Artist> { it.albumCount }.then(byName)
        }
        return artists.sortedWith(comparator)
    }

    fun folders(folders: List<MusicFolder>, sort: FolderSort): List<MusicFolder> {
        val byName = Comparator<MusicFolder> { a, b -> LibraryGrouping.naturalCompare(a.name, b.name) }
        val comparator: Comparator<MusicFolder> = when (sort) {
            FolderSort.NAME -> byName
            FolderSort.DATE_MODIFIED -> compareByDescending<MusicFolder> { it.lastModifiedEpochSec }.then(byName)
            FolderSort.TRACK_COUNT -> compareByDescending<MusicFolder> { it.totalTrackCount }.then(byName)
        }
        return folders.sortedWith(comparator)
    }
}
