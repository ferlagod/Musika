package com.ferlagod.musika.data.repository

import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.BuildConfig
import com.ferlagod.musika.data.remote.MusicBrainzMapping
import com.ferlagod.musika.data.remote.MusicBrainzRecordingsApi
import com.ferlagod.musika.domain.model.MetadataSuggestion
import com.ferlagod.musika.domain.repository.MetadataRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Busca etiquetas en MusicBrainz y carátulas en Cover Art Archive (ambos abiertos y sin clave). Solo
 * propone: el editor de etiquetas enseña lo encontrado y el usuario decide si lo aplica.
 */
@Singleton
class MetadataLookupRepository @Inject constructor(
    private val api: MusicBrainzRecordingsApi,
    /** Cliente base: el de metadatos fuerza `Accept: application/json` y aquí se piden imágenes. */
    private val client: OkHttpClient,
    @IoDispatcher private val io: CoroutineDispatcher,
) : MetadataRepository {
    override suspend fun search(title: String, artist: String?, album: String?): Result<List<MetadataSuggestion>> = withContext(io) {
        catching {
            var found = api.searchRecordings(MusicBrainzMapping.query(title, artist, album)).recordings
            // Con el álbum la búsqueda es muy estricta: si no hay nada, se repite sin él
            if (found.isEmpty() && !album.isNullOrBlank()) {
                found = api.searchRecordings(MusicBrainzMapping.query(title, artist, null)).recordings
            }
            MusicBrainzMapping.suggestions(found)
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
                client.newCall(Request.Builder().url(url).header("Accept", "image/*")
                    .header("User-Agent", "Musika/${BuildConfig.VERSION_NAME} (Android music player)").build()).execute().use { r ->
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
    }
}
