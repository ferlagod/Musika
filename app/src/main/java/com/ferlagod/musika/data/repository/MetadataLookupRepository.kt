package com.ferlagod.musika.data.repository

import com.ferlagod.musika.BuildConfig
import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.data.discover.MusicMatching
import com.ferlagod.musika.data.remote.ItunesApi
import com.ferlagod.musika.data.remote.ItunesGenreMapper
import com.ferlagod.musika.data.remote.ItunesRateLimitedException
import com.ferlagod.musika.data.remote.MusicBrainzMapping
import com.ferlagod.musika.data.remote.MusicBrainzRecordingsApi
import com.ferlagod.musika.domain.model.ArtistNames
import com.ferlagod.musika.domain.model.MetadataSuggestion
import com.ferlagod.musika.domain.repository.MetadataRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.HttpException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Busca etiquetas en MusicBrainz, carátulas en Cover Art Archive y géneros musicales por artista en
 * iTunes Search (todo abierto y sin clave). Solo propone: el editor de etiquetas enseña lo
 * encontrado y el usuario decide si lo aplica; el completado masivo solo rellena huecos vacíos.
 */
@Singleton
class MetadataLookupRepository @Inject constructor(
    private val api: MusicBrainzRecordingsApi,
    private val itunes: ItunesApi,
    /** Cliente base: el de metadatos fuerza `Accept: application/json` y aquí se piden imágenes. */
    private val client: OkHttpClient,
    @IoDispatcher private val io: CoroutineDispatcher,
) : MetadataRepository {

    /** Caché en memoria de géneros por clave de artista (`""` = buscado sin resultado). */
    private val genreCache = ConcurrentHashMap<String, String>()
    private val itunesMutex = Mutex()
    private val lastItunesAt = AtomicLong(0L)
    private val itunesCooldownUntil = AtomicLong(0L)

    override suspend fun search(title: String, artist: String?, album: String?): Result<List<MetadataSuggestion>> = withContext(io) {
        catching {
            var found = api.searchRecordings(MusicBrainzMapping.query(title, artist, album)).recordings
            // Con el álbum la búsqueda es muy estricta: si no hay nada, se repite sin él
            if (found.isEmpty() && !album.isNullOrBlank()) {
                found = api.searchRecordings(MusicBrainzMapping.query(title, artist, null)).recordings
            }
            val suggestions = MusicBrainzMapping.suggestions(found)
            // MusicBrainz rara vez incluye tags en grabaciones: si falta género, lo completamos en 1 llamada rápida por artista
            if (suggestions.any { it.genre == null }) {
                val queryArtist = artist?.trim()?.takeIf { it.isNotEmpty() }
                    ?: suggestions.firstOrNull { it.artist.isNotBlank() }?.artist
                val fallbackGenre = queryArtist?.let { artistGenre(it).getOrNull() }
                if (fallbackGenre != null) {
                    suggestions.map { s -> if (s.genre == null) s.copy(genre = fallbackGenre) else s }
                } else {
                    suggestions
                }
            } else {
                suggestions
            }
        }
    }

    override suspend fun artistGenre(artist: String): Result<String?> = withContext(io) {
        val primary = ArtistNames.split(artist).firstOrNull()?.trim().orEmpty()
        val key = MusicMatching.artistKey(primary)
        if (key.isEmpty()) return@withContext Result.success(null)

        genreCache[key]?.let { cached ->
            return@withContext Result.success(cached.ifEmpty { null })
        }

        val now = System.currentTimeMillis()
        if (now < itunesCooldownUntil.get()) {
            return@withContext Result.failure(ItunesRateLimitedException())
        }

        try {
            val response = itunesMutex.withLock {
                val currentNow = System.currentTimeMillis()
                if (currentNow < itunesCooldownUntil.get()) throw ItunesRateLimitedException()
                val wait = lastItunesAt.get() + ITUNES_MIN_INTERVAL_MS - currentNow
                if (wait > 0) delay(wait)
                lastItunesAt.set(System.currentTimeMillis())
                itunes.searchArtist(term = primary)
            }

            val genre = ItunesGenreMapper.pickGenre(primary, response.results)
            genreCache[key] = genre.orEmpty()
            Result.success(genre)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ItunesRateLimitedException) {
            Result.failure(e)
        } catch (e: HttpException) {
            if (e.code() == 403 || e.code() == 429) {
                // Límite temporal de iTunes: descansamos brevemente sin detener ni marcar artistas como sin género
                itunesCooldownUntil.set(System.currentTimeMillis() + ITUNES_COOLDOWN_MS)
                Result.failure(ItunesRateLimitedException())
            } else {
                Result.failure(e)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Carátula frontal (500 px) de la edición o, si no tiene, la del grupo de ediciones. null si no
     * hay ninguna.
     */
    override suspend fun cover(suggestion: MetadataSuggestion): Result<ByteArray?> = withContext(io) {
        catching {
            val urls = listOfNotNull(
                suggestion.releaseId?.let { "$CAA/release/$it/front-500" },
                suggestion.releaseGroupId?.let { "$CAA/release-group/$it/front-500" },
            )
            urls.firstNotNullOfOrNull { url ->
                client.newCall(
                    Request.Builder().url(url).header("Accept", "image/*")
                        .header("User-Agent", "Musika/${BuildConfig.VERSION_NAME} (Android music player)").build(),
                ).execute().use { r ->
                    if (r.isSuccessful) r.body.bytes().takeIf { it.size in 1..MAX_COVER_BYTES } else null
                }
            }
        }
    }

    private inline fun <T> catching(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private companion object {
        const val CAA = "https://coverartarchive.org"
        const val MAX_COVER_BYTES = 8 * 1024 * 1024
        /** Pausa suave para no disparar el rate-limit de iTunes (~20-30 req/min en ráfagas largas). */
        const val ITUNES_MIN_INTERVAL_MS = 250L
        const val ITUNES_COOLDOWN_MS = 30_000L
    }
}
