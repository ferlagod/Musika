package com.ferlagod.musika.data.repository

import com.ferlagod.musika.core.di.ApplicationScope
import com.ferlagod.musika.data.discover.MusicMatching
import com.ferlagod.musika.data.local.db.dao.ArtistImageDao
import com.ferlagod.musika.data.local.db.entity.ArtistImageEntity
import com.ferlagod.musika.data.remote.youtube.YouTubeMusicSource
import com.ferlagod.musika.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fotos de artistas tomadas de YouTube Music. Se buscan solo cuando un artista aparece en pantalla
 * (y, fuera de «Descubrir», solo si el usuario no lo ha desactivado: ver [enabled]) y se guardan en Room:
 * las encontradas valen 60 días y las no encontradas se reintentan a la semana.
 */
@Singleton
class ArtistImageRepository @Inject constructor(
    private val dao: ArtistImageDao,
    private val youtube: YouTubeMusicSource,
    settings: SettingsRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    /**
     * Se pueden buscar fotos para los artistas de la biblioteca. Empieza en `false` hasta leer los
     * ajustes, para no consultar nada si el usuario las ha desactivado.
     */
    val enabled: StateFlow<Boolean> = settings.settings.map { it.onlineArtistPhotos }
        .stateIn(scope, SharingStarted.Eagerly, false)

    private val memory = ConcurrentHashMap<String, Result>()
    private val inFlight = ConcurrentHashMap<String, Deferred<String?>>()
    private val network = Semaphore(3)

    private data class Result(val url: String?)

    /** URL ya conocida (memoria) sin esperar; para pintar sin parpadeo al volver a una pantalla. */
    fun cached(name: String): String? = memory[MusicMatching.normalize(name)]?.url

    suspend fun imageFor(name: String): String? {
        val key = MusicMatching.normalize(name)
        if (key.isEmpty()) return null
        memory[key]?.let { return it.url }
        // La búsqueda sigue aunque la pantalla que la pidió desaparezca: así queda guardada.
        val job = inFlight.getOrPut(key) { scope.async { load(key, name) } }
        return try {
            job.await()
        } finally {
            if (job.isCompleted) inFlight.remove(key, job)
        }
    }

    private suspend fun load(key: String, name: String): String? {
        val now = System.currentTimeMillis()
        dao.get(key)?.let { row ->
            val maxAge = if (row.url != null) FOUND_TTL else MISSING_TTL
            // Las guardadas antes de exigir que el canal coincida pueden ser de otro artista: se rehacen
            if (now - row.fetchedAtEpochMs < maxAge && row.fetchedAtEpochMs >= STRICT_MATCH_SINCE) {
                memory[key] = Result(row.url)
                return row.url
            }
        }
        val url = network.withPermit { runCatchingNonCancel { youtube.artistImage(name) } }
            .getOrElse { return null } // sin red: no se guarda, se reintentará
        dao.upsert(ArtistImageEntity(key, url, now))
        memory[key] = Result(url)
        return url
    }

    private companion object {
        const val FOUND_TTL = 60L * 24 * 60 * 60 * 1000
        const val MISSING_TTL = 7L * 24 * 60 * 60 * 1000
        /** 2026-12-21 15:00 UTC: desde aquí solo se acepta la foto de un canal con el mismo nombre que el artista. */
        const val STRICT_MATCH_SINCE = 1797865200000L
    }
}
