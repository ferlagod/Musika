package com.ferlagod.musika.data.discover

import com.ferlagod.musika.domain.model.DiscoveredItem
import com.ferlagod.musika.domain.model.RecommendationReason

/**
 * Quita de las recomendaciones lo que el usuario ha marcado como «No me interesa». Ocultar un
 * artista quita también sus canciones (aunque vaya acompañado: «A feat. B»), los mixes que parten
 * de él y sus discos.
 */
class HiddenFilter(hiddenArtists: Collection<String>, private val hiddenItems: Set<String>) {

    private val artists: Set<String> = hiddenArtists.mapTo(HashSet()) { MusicMatching.normalize(it) }

    val isEmpty: Boolean get() = artists.isEmpty() && hiddenItems.isEmpty()

    fun isHiddenArtist(name: String): Boolean =
        artists.isNotEmpty() && FavoritesTaste.credits(name).any { MusicMatching.normalize(it) in artists }

    fun keep(item: DiscoveredItem): Boolean {
        if (item.key in hiddenItems) return false
        if (artists.isEmpty()) return true
        return when (item) {
            is DiscoveredItem.Artist -> !isHiddenArtist(item.name)
            is DiscoveredItem.Track -> !isHiddenArtist(item.artist)
            is DiscoveredItem.Album -> !isHiddenArtist(item.artist)
            is DiscoveredItem.Playlist -> item.reason is RecommendationReason.PopularInGenre || !isHiddenArtist(item.reason.seed)
        }
    }

    companion object {
        val NONE = HiddenFilter(emptySet(), emptySet())
    }
}
