package com.ferlagod.musika.data.remote

import com.ferlagod.musika.data.discover.MusicMatching
import com.ferlagod.musika.data.discover.NewReleases
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Artistas parecidos y discos recientes en Deezer: rápido y sin clave. */
@Singleton
class DeezerSource @Inject constructor(
    private val api: DeezerApi,
    private val ids: RemoteArtistIds,
) {
    private val lock = Mutex()
    private var lastCall = 0L

    /** Parecidos a [artist], del más al menos, con un peso de 1 a 0; vacío si Deezer no lo conoce. */
    suspend fun similar(artist: String): List<Pair<String, Float>> {
        val id = idOf(artist) ?: return emptyList()
        val list = call { api.related(id) }
        return list.mapIndexed { i, a -> a.name to 1f - i.toFloat() / (list.size + 1) }
    }

    /** Todos los discos de [artist]; vacío si Deezer no lo conoce. */
    suspend fun releases(artist: String): List<NewReleases.Candidate> {
        val id = idOf(artist) ?: return emptyList()
        return call { api.albums(id) }.mapNotNull { it.toCandidate(artist) }
    }

    private suspend fun idOf(artist: String): String? =
        ids.get(RemoteArtistIds.Service.DEEZER, MusicMatching.normalize(artist)) {
            bestMatch(artist, call { api.searchArtist(artist) })?.id?.toString()
        }

    /** Unas 50 peticiones cada 5 s como mucho; si aun así dice que vamos rápido, se espera y se repite. */
    private suspend fun <T> call(block: suspend () -> DzList<T>): List<T> {
        repeat(2) { attempt ->
            lock.withLock {
                val wait = lastCall + INTERVAL_MS - System.currentTimeMillis()
                if (wait > 0) delay(wait)
                lastCall = System.currentTimeMillis()
            }
            val response = block()
            val error = response.error ?: return response.data
            if (error.code != QUOTA || attempt == 1) throw IOException("Deezer: ${error.code} ${error.message}")
            delay(QUOTA_WAIT_MS)
        }
        error("inalcanzable")
    }

    companion object {
        private const val INTERVAL_MS = 110L
        private const val QUOTA = 4
        private const val QUOTA_WAIT_MS = 5_000L

        /** Deezer no distingue directos ni reediciones de los discos nuevos: solo se ve en el título. */
private val notNew = Regex(
            """[(\[\-–][^)\]]*\blive\b|\blive (at|in|from|on)\b|\b(en directo|en vivo|remix(es|ed)?|remaster(ed|izado)?|karaoke|instrumentals?|anniversary|aniversario)\b""",
            RegexOption.IGNORE_CASE,
        )

        /** Hay artistas que se llaman igual: el del nombre exacto con más seguidores. */
        fun bestMatch(name: String, found: List<DzArtist>): DzArtist? {
            val wanted = MusicMatching.normalize(name)
            return found.filter { MusicMatching.normalize(it.name) == wanted }.maxByOrNull { it.fans }
        }

        fun DzAlbum.toCandidate(artist: String): NewReleases.Candidate? {
            val kind = when (recordType) { "album" -> "Album"; "ep" -> "EP"; "single" -> "Single"; else -> return null }
            if (notNew.containsMatchIn(title)) return null
            return NewReleases.Candidate(id.toString(), title, listOf(artist), releaseDate, kind, cover)
        }
    }
}
