package com.ferlagod.musika.data.local.mediastore

import com.ferlagod.musika.domain.model.Album
import com.ferlagod.musika.domain.model.Artist
import com.ferlagod.musika.domain.model.Genre
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.MusicFolder
import com.ferlagod.musika.domain.model.NameKey

/** Agrupaciones de la biblioteca calculadas en memoria (Kotlin puro, testeable en JVM). */
object LibraryGrouping {
    /** Orden natural de nombre de archivo (`2 - x` antes que `10 - x`), como en un explorador. */
    val fileOrder: Comparator<LocalTrack> = Comparator { a, b -> naturalCompare(a.displayName, b.displayName) }

    fun naturalCompare(a: String, b: String): Int {
        val chunk = Regex("""\d+|\D+""")
        val ca = chunk.findAll(a.lowercase()).map { it.value }.toList()
        val cb = chunk.findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(ca.size, cb.size)) {
            val x = ca[i]
            val y = cb[i]
            val c = if (x[0].isDigit() && y[0].isDigit()) {
                x.trimStart('0').length.compareTo(y.trimStart('0').length).takeIf { it != 0 }
                    ?: x.trimStart('0').compareTo(y.trimStart('0'))
            } else {
                x.compareTo(y)
            }
            if (c != 0) return c
        }
        return ca.size.compareTo(cb.size)
    }


    /**
     * Orden alfabético del idioma del sistema: «Ámbar» va con la A y «ñ» tras la n (el NOCASE de
     * MediaStore/SQLite las mandaba al final). Nueva instancia en cada uso: Collator no es seguro
     * entre hilos y álbumes, artistas y géneros se calculan en paralelo.
     */
    fun nameOrder(): Comparator<String> {
        val collator = java.text.Collator.getInstance().apply { strength = java.text.Collator.SECONDARY }
        return Comparator { a, b -> collator.compare(a, b) }
    }

    /** Canciones por título con [nameOrder]. */
    fun byTitle(tracks: List<LocalTrack>): List<LocalTrack> {
        val order = nameOrder()
        return tracks.sortedWith { a, b -> order.compare(a.title, b.title) }
    }

    fun albums(tracks: List<LocalTrack>): List<Album> =
        tracks.groupBy { it.albumKey }.map { (key, ts) ->
            val first = ts.minWith(albumTrackOrder)
            Album(
                id = key,
                title = first.album,
                artist = first.groupingArtist,
                year = ts.mapNotNull { it.year }.maxOrNull(),
                trackCount = ts.size,
                durationMs = ts.sumOf { it.durationMs },
                artworkUri = "content://media/external/audio/albumart/${first.albumId}",
                coverTrackUri = first.contentUri,
            )
        }.sortedWith(compareBy(nameOrder()) { it.title })

    /** Un artista por nombre individual: una colaboración cuenta para cada participante. */
    fun artists(tracks: List<LocalTrack>): List<Artist> {
        val byName = LinkedHashMap<String, MutableList<LocalTrack>>()
        val display = HashMap<String, String>()
        for (t in tracks) for (name in t.artistNames) {
            val key = name.lowercase()
            byName.getOrPut(key) { mutableListOf() } += t
            display.putIfAbsent(key, name)
        }
        return byName.map { (key, ts) ->
            Artist(
                id = NameKey.of(key),
                name = display.getValue(key),
                albumCount = ts.map { it.albumKey }.distinct().size,
                trackCount = ts.size,
            )
        }.sortedWith(compareBy(nameOrder()) { it.name })
    }

    /** Pistas en las que participa [name] (como artista o artista del álbum). */
    fun tracksOfArtist(tracks: List<LocalTrack>, name: String): List<LocalTrack> =
        tracks.filter { t ->
            t.artistNames.any { it.equals(name, ignoreCase = true) } || t.albumArtist.equals(name, ignoreCase = true)
        }.sortedWith(compareBy<LocalTrack, String>(String.CASE_INSENSITIVE_ORDER) { it.album }.then(albumTrackOrder))

    /** Un mismo campo de género puede traer varios separados por `;` o `/`. */
    fun genres(tracks: List<LocalTrack>): List<Genre> {
        val counts = LinkedHashMap<String, Pair<String, Int>>()
        for (t in tracks) {
            val names = t.genre?.split(';', '/')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            for (name in names.distinctBy { it.lowercase() }) {
                val key = name.lowercase()
                val current = counts[key]
                counts[key] = (current?.first ?: name) to ((current?.second ?: 0) + 1)
            }
        }
        return counts.values.map { (name, n) -> Genre(name, n) }.sortedWith(compareBy(nameOrder()) { it.name })
    }

    /**
     * Árbol de carpetas reales por volumen. Incluye las carpetas intermedias aunque no tengan pistas
     * propias, para que la navegación refleje la jerarquía real del almacenamiento.
     */
    fun folderTree(tracks: List<LocalTrack>, volumeLabel: (String) -> String): List<MusicFolder> =
        tracks.groupBy { it.volumeName }.toSortedMap(compareBy { if (it == "external_primary") "" else it })
            .map { (volume, ts) ->
                val direct = ts.groupingBy { it.folderPath }.eachCount()
                val modified = HashMap<String, Long>()
                for (t in ts) modified.merge(t.folderPath, t.dateModifiedEpochSec, ::maxOf)
                val allPaths = HashSet<String>().apply {
                    add("")
                    for (p in direct.keys) {
                        var cur = p
                        while (cur.isNotEmpty()) {
                            add(cur)
                            cur = cur.substringBeforeLast('/', "")
                        }
                    }
                }
                val children = allPaths.filter { it.isNotEmpty() }.groupBy { it.substringBeforeLast('/', "") }

                fun build(path: String): MusicFolder {
                    val subs = children[path].orEmpty()
                        .sortedWith(String.CASE_INSENSITIVE_ORDER)
                        .map { build(it) }
                    val own = direct[path] ?: 0
                    return MusicFolder(
                        volumeName = volume,
                        path = path,
                        name = if (path.isEmpty()) volumeLabel(volume) else path.substringAfterLast('/'),
                        subfolders = subs,
                        trackCount = own,
                        totalTrackCount = own + subs.sumOf { it.totalTrackCount },
                        lastModifiedEpochSec = maxOf(modified[path] ?: 0L, subs.maxOfOrNull { it.lastModifiedEpochSec } ?: 0L),
                    )
                }
                build("")
            }

    /** Todas las carpetas del árbol (sin las raíces de volumen), en profundidad. */
    fun flatten(roots: List<MusicFolder>): List<MusicFolder> {
        val out = mutableListOf<MusicFolder>()
        fun walk(f: MusicFolder) {
            if (f.path.isNotEmpty()) out += f
            f.subfolders.forEach(::walk)
        }
        roots.forEach(::walk)
        return out
    }

    /** Orden natural de un álbum: disco, pista y, por último, título. */
    val albumTrackOrder: Comparator<LocalTrack> =
        compareBy<LocalTrack> { it.discNumber ?: 1 }
            .thenBy { it.trackNumber ?: Int.MAX_VALUE }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
}
