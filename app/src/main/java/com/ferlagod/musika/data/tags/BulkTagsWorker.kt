package com.ferlagod.musika.data.tags

import android.content.Context
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.ferlagod.musika.R
import com.ferlagod.musika.data.discover.MusicMatching
import com.ferlagod.musika.data.download.DownloadNotifications
import com.ferlagod.musika.data.remote.ItunesRateLimitedException
import com.ferlagod.musika.domain.model.ArtworkEdit
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.MetadataSuggestion
import com.ferlagod.musika.domain.model.TagEdit
import com.ferlagod.musika.domain.model.TagField
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.MetadataRepository
import com.ferlagod.musika.domain.repository.TagRepository
import com.ferlagod.musika.domain.tags.BulkTagsProgress
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * Recorre la biblioteca y completa las etiquetas vacías (álbum, año, género, nº de pista...) y la
 * carátula de las canciones a las que les falta. Lo encontrado se escribe dentro del propio archivo
 * de audio, así lo ve cualquier reproductor. Nunca sobrescribe un dato que ya existe (ver [MetadataFill]).
 *
 * Rápido y liviano incluso en bibliotecas de miles de canciones:
 * - Hereda en local (0 ms, 0 red) carátula, año y género de otras pistas del mismo álbum o artista.
 * - Normaliza los géneros para respetar las grafías que ya existen en la biblioteca.
 * - Resuelve géneros con 1 sola petición rápida por artista (iTunes Search) y usa iTunes 600×600
 *   como respaldo rápido para carátulas, álbumes y años antes/después de MusicBrainz/CAA.
 * - Optimiza portadas descargadas (máx. 800 px JPEG 88%) para no inflar los archivos.
 * - Recuerda separadamente completas y no encontradas ([TagScanMemory]) para poder reintentar solo
 *   las no encontradas sin reescanear el resto.
 */
@HiltWorker
class BulkTagsWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val library: LibraryRepository,
    private val tags: TagRepository,
    private val metadata: MetadataRepository,
    private val memory: TagScanMemory,
) : CoroutineWorker(context, params) {

    /** Carátulas ya buscadas/heredadas en esta pasada, por álbum normalizado; null = no hay. */
    private val covers = HashMap<String, ByteArray?>()

    /** Géneros ya consultados en red durante esta pasada, por clave de artista; null = no encontrado. */
    private val artistGenres = HashMap<String, String?>()

    /** Índice local de géneros, años, grafías y pistas compañeras de álbum (0 ms, 0 red). */
    private lateinit var localIndex: MetadataFill.LocalLibraryIndex

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(BulkTagsProgress())

    override suspend fun doWork(): Result {
        DownloadNotifications.ensureChannel(applicationContext)
        val checked = memory.load()
        val tracks = library.getAllTracks()
            .map { it to albumGroup(it) }
            .sortedWith(compareBy({ it.second }, { it.first.id }))
            .map { it.first }
        localIndex = MetadataFill.LocalLibraryIndex(tracks)
        var progress = BulkTagsProgress(total = tracks.size)
        publish(progress, force = true)
        var consecutiveErrors = 0
        var unsaved = 0
        try {
            for (track in tracks) {
                val prev = checked[track.id]
                // Revisada con la versión actual y sin cambios desde entonces: ni se abre
                if (prev != null && prev.modified == track.dateModifiedEpochSec && prev.version >= TagScanMemory.CURRENT_VERSION) {
                    progress = progress.recordAlready()
                    publish(progress)
                    continue
                }
                // Revisada antes (v1/v2) como COMPLETA y ya tiene género válido en MediaStore:
                // la promocionamos a v3 en 0 ms sin abrir el archivo
                val prevComplete = prev != null &&
                    prev.modified == track.dateModifiedEpochSec &&
                    prev.status == TagScanMemory.Status.COMPLETE
                if (prevComplete && MetadataFill.cleanGenre(track.genre) != null) {
                    checked[track.id] = TagScanMemory.Entry(
                        track.dateModifiedEpochSec,
                        TagScanMemory.CURRENT_VERSION,
                        TagScanMemory.Status.COMPLETE,
                    )
                    if (++unsaved >= SAVE_EVERY) { memory.save(checked); unsaved = 0 }
                    progress = progress.recordAlready()
                    publish(progress)
                    continue
                }

                val outcome = try {
                    if (prevComplete) fillGenreOnly(track) else process(track)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SecurityException) {
                    Log.w(TAG_LOG, "Sin permiso para escribir ${track.displayName}")
                    Outcome.NoAccess
                } catch (_: ItunesRateLimitedException) {
                    Outcome.RateLimited
                } catch (e: Exception) {
                    Log.w(TAG_LOG, "Error con ${track.displayName}", e)
                    Outcome.Error
                }

                when (outcome) {
                    is Outcome.Filled -> {
                        // Las rellenadas cambian de fecha al escribirse: en la próxima pasada se confirman y quedan como COMPLETE
                        progress = progress.recordFilled(
                            cover = outcome.cover,
                            genre = outcome.genre,
                            album = outcome.album,
                            year = outcome.year,
                        )
                        consecutiveErrors = 0
                    }
                    Outcome.Complete -> {
                        checked[track.id] = TagScanMemory.Entry(
                            track.dateModifiedEpochSec,
                            TagScanMemory.CURRENT_VERSION,
                            TagScanMemory.Status.COMPLETE,
                        )
                        if (++unsaved >= SAVE_EVERY) { memory.save(checked); unsaved = 0 }
                        progress = progress.recordAlready()
                        consecutiveErrors = 0
                    }
                    Outcome.NotFound, Outcome.NoAccess, Outcome.Unreadable -> {
                        checked[track.id] = TagScanMemory.Entry(
                            track.dateModifiedEpochSec,
                            TagScanMemory.CURRENT_VERSION,
                            TagScanMemory.Status.NOT_FOUND,
                        )
                        if (++unsaved >= SAVE_EVERY) { memory.save(checked); unsaved = 0 }
                        progress = progress.recordNotFound()
                        consecutiveErrors = 0
                    }
                    Outcome.RateLimited -> {
                        // No la marcamos en memoria para que la siguiente pasada la recoja sin perderla
                        progress = progress.recordRateLimited()
                        consecutiveErrors = 0
                    }
                    Outcome.Error -> {
                        progress = progress.recordError()
                        consecutiveErrors++
                    }
                }

                publish(progress, force = outcome is Outcome.Filled || outcome is Outcome.Error)
                if (consecutiveErrors >= MAX_CONSECUTIVE_ERRORS) {
                    return Result.failure(progress.toData(stoppedOffline = true))
                }
            }
        } finally {
            // También al cancelar: lo revisado hasta ahí no se repite y refrescamos en segundo plano
            memory.save(checked)
            if (progress.found > 0) {
                withContext(NonCancellable) { runCatching { library.refresh() } }
            }
        }
        return Result.success(progress.toData())
    }

    /** Clave de disco para recorrer juntas las canciones del mismo álbum. */
    private fun albumGroup(t: LocalTrack): String =
        "${MusicMatching.artistKey(t.albumArtist ?: t.artist)}|${MusicMatching.baseTitle(t.album)}"

    private sealed interface Outcome {
        data class Filled(
            val cover: Boolean = false,
            val genre: Boolean = false,
            val album: Boolean = false,
            val year: Boolean = false,
        ) : Outcome
        data object Complete : Outcome
        data object NotFound : Outcome
        data object NoAccess : Outcome
        data object RateLimited : Outcome
        data object Unreadable : Outcome
        data object Error : Outcome
    }

    /**
     * Vía rápida para canciones ya completas en álbum/carátula a las que solo les falta el género:
     * no consulta MusicBrainz ni abre el archivo si no existe género para el artista.
     */
    private suspend fun fillGenreOnly(track: LocalTrack): Outcome {
        val artist = MetadataFill.clean(track.groupingArtist) ?: MetadataFill.clean(track.artist) ?: return Outcome.NotFound
        val genre = resolveGenre(track.albumKey, artist) ?: return Outcome.NotFound
        val read = readTagsOrNull(track) ?: return Outcome.Unreadable
        if (MetadataFill.cleanGenre(read.values[TagField.GENRE]) != null) return Outcome.Complete
        tags.write(track, TagEdit(fields = mapOf(TagField.GENRE to genre)))
        return Outcome.Filled(genre = true)
    }

    private suspend fun process(track: LocalTrack): Outcome {
        val read = readTagsOrNull(track) ?: return Outcome.Unreadable
        val current = MetadataFill.Current.of(read, track.durationMs)
        val localYear = if (current.year == null && current.album != null) localIndex.yearFor(track.albumKey) else null

        if (!current.incomplete) {
            val fields = buildMap {
                if (localYear != null) put(TagField.YEAR, localYear)
                if (current.needsGenre && current.artistSearchable) {
                    resolveGenre(track.albumKey, current.albumArtist ?: current.artist)
                        ?.let { put(TagField.GENRE, it) }
                }
            }
            if (fields.isEmpty()) return if (!current.needsGenre) Outcome.Complete else Outcome.NotFound
            tags.write(track, TagEdit(fields = fields))
            return filledOutcome(fields, coverWritten = false)
        }

        val fallbackGenre = if (current.needsGenre && current.artistSearchable) {
            try {
                resolveGenre(track.albumKey, current.albumArtist ?: current.artist)
            } catch (_: ItunesRateLimitedException) {
                null
            }
        } else {
            null
        }

        val albumKey = current.album?.let {
            "${MusicMatching.artistKey(current.albumArtist ?: current.artist)}|${MusicMatching.baseTitle(it)}"
        }

        // 1. Herencia local de carátula desde otra pista del mismo álbum (0 ms de red)
        if (!current.hasArtwork && albumKey != null && !covers.containsKey(albumKey)) {
            val localArt = inheritLocalAlbumArtwork(track)
            if (localArt != null) covers[albumKey] = localArt
        }

        // 2. Si tiene álbum y la carátula ya está en caché (heredada o ya descargada): sin MusicBrainz
        if (albumKey != null && covers.containsKey(albumKey)) {
            val artEdit = covers[albumKey]?.let(::artwork) ?: ArtworkEdit.Keep
            val fields = buildMap {
                if (localYear != null) put(TagField.YEAR, localYear)
                if (fallbackGenre != null) put(TagField.GENRE, fallbackGenre)
            }
            val edit = TagEdit(fields = fields, artwork = artEdit)
            if (edit.isEmpty) return Outcome.NotFound
            tags.write(track, edit)
            return filledOutcome(fields, coverWritten = artEdit is ArtworkEdit.Replace)
        }

        // 3. Si YA tiene álbum y solo le falta la carátula, probamos primero iTunes 600×600 (rápido, sin esperar a MusicBrainz)
        if (!current.hasArtwork && current.album != null && albumKey != null && current.artistSearchable) {
            val fastCover = try {
                metadata.albumCover(current.albumArtist ?: current.artist, current.album).getOrNull()
            } catch (_: ItunesRateLimitedException) {
                null
            }
            if (fastCover != null) {
                covers[albumKey] = fastCover
                val artEdit = artwork(fastCover)
                val fields = buildMap {
                    if (localYear != null) put(TagField.YEAR, localYear)
                    if (fallbackGenre != null) put(TagField.GENRE, fallbackGenre)
                }
                val edit = TagEdit(fields = fields, artwork = artEdit ?: ArtworkEdit.Keep)
                if (!edit.isEmpty) {
                    tags.write(track, edit)
                    return filledOutcome(fields, coverWritten = artEdit != null)
                }
            }
        }

        if (!current.searchable) {
            val fields = buildMap {
                if (localYear != null) put(TagField.YEAR, localYear)
                if (fallbackGenre != null) put(TagField.GENRE, fallbackGenre)
            }
            if (fields.isEmpty()) return Outcome.NotFound
            tags.write(track, TagEdit(fields = fields))
            return filledOutcome(fields, coverWritten = false)
        }

        // 4. Búsqueda completa en MusicBrainz (con respaldo automático a iTunes Search dentro del repositorio)
        val suggestions = search(current)
        val plan = MetadataFill.plan(current, suggestions, localIndex.existingGenres)
        val cover = plan.coverFrom?.let { release -> coverFor(release, albumKey ?: keyOf(release)) }
        if (albumKey != null && !current.hasArtwork && !covers.containsKey(albumKey)) covers[albumKey] = cover

        val fields = buildMap {
            putAll(plan.fields)
            if (current.year == null && TagField.YEAR !in this && localYear != null) put(TagField.YEAR, localYear)
            if (current.needsGenre && TagField.GENRE !in this && fallbackGenre != null) put(TagField.GENRE, fallbackGenre)
        }
        val artEdit = cover?.let(::artwork) ?: ArtworkEdit.Keep
        val edit = TagEdit(fields = fields, artwork = artEdit)
        if (edit.isEmpty) return Outcome.NotFound
        tags.write(track, edit)
        return filledOutcome(fields, coverWritten = artEdit is ArtworkEdit.Replace)
    }

    private fun filledOutcome(fields: Map<TagField, String>, coverWritten: Boolean) = Outcome.Filled(
        cover = coverWritten,
        genre = TagField.GENRE in fields,
        album = TagField.ALBUM in fields,
        year = TagField.YEAR in fields,
    )

    private suspend fun readTagsOrNull(track: LocalTrack) = try {
        tags.read(track)
    } catch (e: CancellationException) {
        throw e
    } catch (e: SecurityException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG_LOG, "No se pueden leer las etiquetas de ${track.displayName}: ${e.message}")
        null
    }

    /** Busca una carátula ya incrustada en otra pista local del mismo álbum (0 peticiones de red). */
    private suspend fun inheritLocalAlbumArtwork(track: LocalTrack): ByteArray? {
        for (peer in localIndex.albumPeers(track.albumKey, excludeTrackId = track.id)) {
            val bytes = runCatching { tags.readArtwork(peer) }.getOrNull()
            if (bytes != null) return bytes
        }
        return null
    }

    /**
     * Género rápido y normalizado para una canción:
     * 1. Herencia local del mismo álbum o del mismo artista (0 ms, 0 red).
     * 2. Caché de sesión por artista (0 ms, 0 red).
     * 3. 1 sola consulta rápida a iTunes Search por artista único, unificada con tus géneros locales.
     */
    private suspend fun resolveGenre(albumKey: Long, artist: String): String? {
        localIndex.genreFor(albumKey, artist)?.let { return it }
        val key = MusicMatching.artistKey(artist)
        if (key.isEmpty()) return null
        if (artistGenres.containsKey(key)) return artistGenres[key]
        val fetched = metadata.artistGenre(artist).getOrThrow()
        val normalized = MetadataFill.GenreNormalizer.normalize(fetched, localIndex.existingGenres)
        artistGenres[key] = normalized
        return normalized
    }

    /** El ritmo y los reintentos ante 503 los pone [com.ferlagod.musika.data.remote.MusicBrainzRateLimiter]. */
    private suspend fun search(current: MetadataFill.Current): List<MetadataSuggestion> =
        metadata.search(current.title, current.artist, current.album).getOrThrow()

    private suspend fun coverFor(release: MetadataSuggestion, key: String): ByteArray? {
        if (covers.containsKey(key)) return covers[key]
        val bytes = metadata.cover(release).getOrThrow()
        covers[key] = bytes
        return bytes
    }

    private fun keyOf(s: MetadataSuggestion) =
        "${MusicMatching.artistKey(s.albumArtist ?: s.artist)}|${MusicMatching.baseTitle(s.album.orEmpty())}"

    /**
     * Valida y optimiza la portada antes de incrustarla: si ya es un JPEG compacto (≤ 800 px y
     * ≤ 250 KB) se usa tal cual; si es más grande o es un PNG pesado, se escala a máx. 800 px y
     * se comprime a JPEG 88% para ahorrar espacio y acelerar la carga.
     */
    private fun artwork(bytes: ByteArray): ArtworkEdit.Replace? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        val mime = bounds.outMimeType ?: "image/jpeg"
        val isJpeg = mime.equals("image/jpeg", ignoreCase = true) || mime.equals("image/jpg", ignoreCase = true)
        if (isJpeg && max(w, h) <= MAX_COVER_PX && bytes.size <= MAX_RAW_JPEG_BYTES) {
            return ArtworkEdit.Replace(bytes, "image/jpeg", w, h)
        }
        var sample = 1
        while (max(w, h) / (sample * 2) >= MAX_COVER_PX) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return ArtworkEdit.Replace(bytes, mime, w, h)
        val scale = MAX_COVER_PX.toFloat() / max(decoded.width, decoded.height)
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt(), (decoded.height * scale).toInt(), true)
        } else {
            decoded
        }
        val compressed = ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, COVER_JPEG_QUALITY, out)
            out.toByteArray()
        }
        val finalW = scaled.width
        val finalH = scaled.height
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()
        return ArtworkEdit.Replace(compressed, "image/jpeg", finalW, finalH)
    }

    /** Las saltadas sin abrir se publican de 100 en 100: son miles y cada aviso escribe en disco. */
    private suspend fun publish(progress: BulkTagsProgress, force: Boolean = false) {
        if (!force && progress.done % 100 != 0 && progress.done != progress.total) return
        setProgress(progress.toData())
        if (progress.done % NOTIFY_EVERY == 0 || progress.done == progress.total) {
            runCatching { setForeground(foregroundInfo(progress)) }
        }
    }

    private fun foregroundInfo(progress: BulkTagsProgress): ForegroundInfo {
        val context = applicationContext
        val text = if (progress.total == 0) {
            context.getString(R.string.lyrics_bulk_preparing)
        } else {
            context.getString(R.string.tags_bulk_progress, progress.done, progress.total, progress.found)
        }
        val notification = DownloadNotifications.progress(
            context,
            context.getString(R.string.tags_bulk_title),
            text,
            progress.percent.takeIf { progress.total > 0 },
            WorkManager.getInstance(context).createCancelPendingIntent(id),
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val UNIQUE_NAME = "bulk-tags"
        private const val TAG_LOG = "BulkTags"
        private const val NOTIFICATION_ID = 9_102
        private const val NOTIFY_EVERY = 5
        private const val MAX_CONSECUTIVE_ERRORS = 8
        private const val SAVE_EVERY = 100
        private const val MAX_COVER_PX = 800
        private const val MAX_RAW_JPEG_BYTES = 250 * 1024
        private const val COVER_JPEG_QUALITY = 88

        private fun BulkTagsProgress.toData(stoppedOffline: Boolean = false) = workDataOf(
            KEY_TOTAL to total, KEY_DONE to done, KEY_FOUND to found,
            KEY_ALREADY to already, KEY_NOT_FOUND to notFound, KEY_RATE_LIMITED to rateLimited,
            KEY_ERRORS to errors, KEY_COVERS to coversFilled, KEY_GENRES to genresFilled,
            KEY_ALBUMS to albumsFilled, KEY_YEARS to yearsFilled, KEY_OFFLINE to stoppedOffline,
        )

        const val KEY_TOTAL = "total"
        const val KEY_DONE = "done"
        const val KEY_FOUND = "found"
        const val KEY_ALREADY = "already"
        const val KEY_NOT_FOUND = "not_found"
        const val KEY_RATE_LIMITED = "rate_limited"
        const val KEY_ERRORS = "errors"
        const val KEY_COVERS = "covers"
        const val KEY_GENRES = "genres"
        const val KEY_ALBUMS = "albums"
        const val KEY_YEARS = "years"
        const val KEY_OFFLINE = "offline"
    }
}
