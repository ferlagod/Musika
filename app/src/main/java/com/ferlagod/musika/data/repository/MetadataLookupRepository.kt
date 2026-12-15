package com.ferlagod.musika.data.repository

import com.ferlagod.musika.BuildConfig
import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.data.discover.MusicMatching
import com.ferlagod.musika.data.remote.ItunesApi
import com.ferlagod.musika.data.remote.ItunesGenreMapper
import com.ferlagod.musika.data.remote.ItunesRateLimitedException
import com.ferlagod.musika.data.remote.ItunesSong
import com.ferlagod.musika.data.remote.ItunesSongMapper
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
 * Busca etiquetas en MusicBrainz, carátulas en Cover Art Archive y usa iTunes Search como fuente
 * rápida para géneros por artista y respaldo HD (600×600) de portadas, álbum y año.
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
        var mbFailure: Exception? = null
        val mbSuggestions = try {
            var found = api.searchRecordings(MusicBrainzMapping.query(title, artist, album)).recordings
            // Con el álbum la búsqueda es muy estricta: si no hay nada, se repite sin él
            if (found.isEmpty() && !album.isNullOrBlank()) {
                found = api.searchRecordings(MusicBrainzMapping.query(title, artist, null)).recordings
            }
            MusicBrainzMapping.suggestions(found)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mbFailure = e
            emptyList()
        }

        if (mbSuggestions.isNotEmpty()) {
            // MusicBrainz rara vez incluye tags en grabaciones: completamos género en 1 llamada rápida por artista
            val enriched = if (mbSuggestions.any { it.genre == null }) {
                val queryArtist = artist?.trim()?.takeIf { it.isNotEmpty() }
                    ?: mbSuggestions.firstOrNull { it.artist.isNotBlank() }?.artist
                val fallbackGenre = queryArtist?.let { artistGenre(it).getOrNull() }
                if (fallbackGenre != null) {
                    mbSuggestions.map { s -> if (s.genre == null) s.copy(genre = fallbackGenre) else s }
                } else {
                    mbSuggestions
                }
            } else {
                mbSuggestions
            }
            return@withContext Result.success(enriched)
        }

        // Respaldo rápido en iTunes Search cuando MusicBrainz no encontró nada o falló (503, timeout...)
        val itunesResults = itunesSongs(title, artist)
        itunesResults.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return@withContext Result.success(it) }

        when {
            mbFailure != null -> Result.failure(mbFailure)
            // Sin resultados por límite temporal de iTunes: que quien llama lo sepa y reintente más tarde
            itunesResults.exceptionOrNull() is ItunesRateLimitedException -> Result.failure(ItunesRateLimitedException())
            else -> Result.success(emptyList())
        }
    }

    override suspend fun searchAlternative(title: String, artist: String): Result<List<MetadataSuggestion>> =
        withContext(io) { itunesSongs(title, artist) }

    private suspend fun itunesSongs(title: String, artist: String?): Result<List<MetadataSuggestion>> {
        val term = listOfNotNull(
            artist?.trim()?.takeIf { it.isNotEmpty() },
            title.trim().takeIf { it.isNotEmpty() },
        ).joinToString(" ")
        if (term.isEmpty()) return Result.success(emptyList())
        return runItunes { itunes.searchSongs(term = term).results }.map { ItunesSongMapper.suggestions(it) }
    }

    override suspend fun artistGenre(artist: String): Result<String?> = withContext(io) {
        val primary = ArtistNames.split(artist).firstOrNull()?.trim().orEmpty()
        val key = MusicMatching.artistKey(primary)
        if (key.isEmpty()) return@withContext Result.success(null)

        genreCache[key]?.let { cached ->
            return@withContext Result.success(cached.ifEmpty { null })
        }

        runItunes { itunes.searchArtist(term = primary).results }.map { results ->
            val genre = ItunesGenreMapper.pickGenre(primary, results)
            genreCache[key] = genre.orEmpty()
            genre
        }
    }

    override suspend fun albumCover(artist: String, album: String): Result<ByteArray?> = withContext(io) {
        val primary = ArtistNames.split(artist).firstOrNull()?.trim().orEmpty()
        val cleanAlbum = album.trim()
        if (primary.isEmpty() || cleanAlbum.isEmpty()) return@withContext Result.success(null)

        val songsResult: Result<List<ItunesSong>> = runItunes { itunes.searchSongs(term = "$primary $cleanAlbum", limit = 8).results }
        val songs = songsResult.getOrElse { return@withContext Result.failure(it) }
        val url = ItunesSongMapper.albumCoverUrl(primary, cleanAlbum, songs) ?: return@withContext Result.success(null)
        catching { downloadImage(url) }
    }

    /**
     * Carátula frontal: primero URL directa si viene de iTunes, luego Cover Art Archive (edición y
     * grupo de ediciones) y finalmente respaldo automático en iTunes por artista + álbum.
     */
    override suspend fun cover(suggestion: MetadataSuggestion): Result<ByteArray?> = withContext(io) {
        catching {
            val urls = buildList {
                suggestion.coverUrl?.let(::add)
                suggestion.releaseId?.let { add("$CAA/release/$it/front-500") }
                suggestion.releaseGroupId?.let { add("$CAA/release-group/$it/front-500") }
            }
            val direct = urls.firstNotNullOfOrNull(::downloadImage)
            if (direct != null) return@catching direct

            // Respaldo HD en iTunes si Cover Art Archive no tiene portada para este disco
            val artist = (suggestion.albumArtist ?: suggestion.artist).trim()
            val album = suggestion.album?.trim()
            if (artist.isNotEmpty() && !album.isNullOrEmpty() && suggestion.coverUrl == null) {
                albumCover(artist, album).getOrNull()
            } else {
                null
            }
        }
    }

    private fun downloadImage(url: String): ByteArray? =
        client.newCall(
            Request.Builder().url(url).header("Accept", "image/*")
                .header("User-Agent", "Musika/${BuildConfig.VERSION_NAME} (Android music player)").build(),
        ).execute().use { r ->
            if (r.isSuccessful) r.body.bytes().takeIf { it.size in 1..MAX_COVER_BYTES } else null
        }

    private suspend fun <T> runItunes(call: suspend () -> T): Result<T> {
        val now = System.currentTimeMillis()
        if (now < itunesCooldownUntil.get()) {
            return Result.failure(ItunesRateLimitedException())
        }
        return try {
            val result = itunesMutex.withLock {
                val currentNow = System.currentTimeMillis()
                if (currentNow < itunesCooldownUntil.get()) throw ItunesRateLimitedException()
                val wait = lastItunesAt.get() + ITUNES_MIN_INTERVAL_MS - currentNow
                if (wait > 0) delay(wait)
                lastItunesAt.set(System.currentTimeMillis())
                call()
            }
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ItunesRateLimitedException) {
            Result.failure(e)
        } catch (e: HttpException) {
            if (e.code() == 403 || e.code() == 429) {
                itunesCooldownUntil.set(System.currentTimeMillis() + ITUNES_COOLDOWN_MS)
                Result.failure(ItunesRateLimitedException())
            } else {
                Result.failure(e)
            }
        } catch (e: Exception) {
            Result.failure(e)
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
        const val ITUNES_MIN_INTERVAL_MS = 250L
        const val ITUNES_COOLDOWN_MS = 30_000L
    }
}
