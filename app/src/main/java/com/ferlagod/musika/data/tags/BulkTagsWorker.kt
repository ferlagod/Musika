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
import kotlinx.coroutines.delay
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
 *   las no encontradas sin reescanear el resto ([KEY_ONLY_NOT_FOUND]).
 * - Ante el límite temporal de iTunes espera y repite la canción en vez de darla por perdida.
 * - A las canciones sin artista les prueba los nombres de sus carpetas, exigiendo coincidencia.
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

    /** Carátulas ya encontradas (heredadas o descargadas) en esta pasada, por álbum normalizado. */
    private val covers = HashMap<String, ByteArray>()

    /** Álbumes sin carátula en ninguna otra pista local: no se vuelven a abrir sus compañeras. */
    private val localCoverMisses = HashSet<String>()

    /** Álbumes que iTunes ya no encontró por artista + nombre (búsqueda de disco, no de canción). */
    private val itunesCoverMisses = HashSet<String>()

    /**
     * Canciones de cada álbum que MusicBrainz no pudo emparejar. Una sola canción con título raro
     * no condena al resto del disco; pero tras [MAX_ALBUM_MISSES] fallos se deja de preguntar.
     */
    private val albumSearchMisses = HashMap<String, Int>()

    /** Géneros ya consultados en red durante esta pasada, por clave de artista; null = no encontrado. */
    private val artistGenres = HashMap<String, String?>()

    /** Algo de la canción actual se quedó sin consultar por el límite temporal de iTunes. */
    private var rateLimitedHere = false

    /** Índice local de géneros, años, grafías y pistas compañeras de álbum (0 ms, 0 red). */
    private lateinit var localIndex: MetadataFill.LocalLibraryIndex

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(BulkTagsProgress())

    override suspend fun doWork(): Result {
        DownloadNotifications.ensureChannel(applicationContext)
        if (inputData.getBoolean(KEY_FIX_GENRES, false)) return fixGenreCodes()
        val onlyNotFound = inputData.getBoolean(KEY_ONLY_NOT_FOUND, false)
        val checked = memory.load()
        val all = library.getAllTracks()
        // Olvida canciones que ya no existen: si no, inflarían para siempre el contador de «sin encontrar»
        checked.keys.retainAll(all.mapTo(HashSet()) { it.id })
        val tracks = all
            .filter { !onlyNotFound || checked[it.id]?.status == TagScanMemory.Status.NOT_FOUND }
            .map { it to albumGroup(it) }
            .sortedWith(compareBy({ it.second }, { it.first.id }))
            .map { it.first }
        localIndex = MetadataFill.LocalLibraryIndex(all)
        var progress = BulkTagsProgress(total = tracks.size)
        publish(progress, force = true)
        var consecutiveErrors = 0
        var rateLimitStreak = 0
        var unsaved = 0
        fun remember(track: LocalTrack, status: TagScanMemory.Status) {
            checked[track.id] = TagScanMemory.Entry(track.dateModifiedEpochSec, TagScanMemory.CURRENT_VERSION, status)
            if (++unsaved >= SAVE_EVERY) { memory.save(checked); unsaved = 0 }
        }
        try {
            for (track in tracks) {
                val prev = checked[track.id]
                // Revisada con la versión actual y sin cambios desde entonces: ni se abre
                if (!onlyNotFound && prev != null && prev.modified == track.dateModifiedEpochSec && prev.version >= TagScanMemory.CURRENT_VERSION) {
                    progress = progress.recordAlready()
                    publish(progress)
                    continue
                }
                // Revisada antes (v1/v2) como COMPLETA y ya tiene género válido en MediaStore:
                // la promocionamos a v3 en 0 ms sin abrir el archivo
                val prevComplete = !onlyNotFound && prev != null &&
                    prev.modified == track.dateModifiedEpochSec &&
                    prev.status == TagScanMemory.Status.COMPLETE
                if (prevComplete && MetadataFill.cleanGenre(track.genre) != null) {
                    remember(track, TagScanMemory.Status.COMPLETE)
                    progress = progress.recordAlready()
                    publish(progress)
                    continue
                }

                // Ante el límite temporal de iTunes se espera a que pase y se repite la misma canción:
                // sin esto, un solo 429 marcaba como «pendientes» cientos de canciones en segundos
                var outcome = runTrack(track, prevComplete)
                var waits = 0
                while (outcome == Outcome.RateLimited && waits < MAX_RATE_LIMIT_WAITS && rateLimitStreak < MAX_RATE_LIMIT_STREAK) {
                    waits++
                    delay(RATE_LIMIT_WAIT_MS)
                    outcome = runTrack(track, prevComplete)
                }
                rateLimitStreak = if (outcome == Outcome.RateLimited) rateLimitStreak + 1 else 0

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
                        remember(track, TagScanMemory.Status.COMPLETE)
                        progress = progress.recordAlready()
                        consecutiveErrors = 0
                    }
                    Outcome.NotFound -> {
                        remember(track, TagScanMemory.Status.NOT_FOUND)
                        progress = progress.recordNotFound()
                        consecutiveErrors = 0
                    }
                    Outcome.Unreadable -> {
                        // Archivo dañado o sin audio: no se arregla reintentando; si cambia de fecha se vuelve a mirar
                        remember(track, TagScanMemory.Status.UNREADABLE)
                        progress = progress.recordUnreadable()
                        consecutiveErrors = 0
                    }
                    Outcome.NoAccess -> {
                        // Sin memorizar: en cuanto se elija una carpeta que la incluya, la siguiente pasada la recoge
                        progress = progress.recordNoAccess()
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
            memory.saveLastRun(progress)
            if (progress.found > 0) {
                withContext(NonCancellable) { runCatching { library.refresh() } }
            }
        }
        return Result.success(progress.toData())
    }

    /**
     * Reescribe como texto los géneros guardados como código numérico de ID3 («(137)» → «Heavy
     * Metal»). Mismo nombre, nada más cambia; solo abre los MP3 y no necesita red.
     */
    private suspend fun fixGenreCodes(): Result {
        val tracks = library.getAllTracks().filter { it.displayName.endsWith(".mp3", ignoreCase = true) }
        var progress = BulkTagsProgress(total = tracks.size, fixingGenres = true)
        publish(progress, force = true)
        try {
            for (track in tracks) {
                progress = try {
                    val text = tags.genreCodeAsText(track)
                    if (text == null) {
                        progress.recordAlready()
                    } else {
                        tags.write(track, TagEdit(fields = mapOf(TagField.GENRE to text)))
                        progress.recordFilled(genre = true)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: SecurityException) {
                    progress.recordNoAccess()
                } catch (e: Exception) {
                    Log.w(TAG_LOG, "No se pudo corregir el género de ${track.displayName}: ${e.message}")
                    progress.recordUnreadable()
                }
                publish(progress, force = progress.found > 0 && progress.done % 20 == 0)
            }
        } finally {
            memory.saveLastRun(progress)
            if (progress.found > 0) {
                withContext(NonCancellable) { runCatching { library.refresh() } }
            }
        }
        return Result.success(progress.toData())
    }

    private suspend fun runTrack(track: LocalTrack, prevComplete: Boolean): Outcome {
        rateLimitedHere = false
        return try {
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
    }

    /** Sin nada que escribir: «sin encontrar», salvo que el límite de iTunes impidiera mirarlo todo. */
    private fun nothingFound(): Outcome = if (rateLimitedHere) Outcome.RateLimited else Outcome.NotFound

    /** Como [resolveGenre], pero un límite temporal de iTunes no aborta la canción: solo se anota. */
    private suspend fun resolveGenreOrNull(albumKey: Long, artist: String): String? = try {
        resolveGenre(albumKey, artist)
    } catch (_: ItunesRateLimitedException) {
        rateLimitedHere = true
        null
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
        if (current.artist.isBlank()) return processWithoutArtist(track, current)
        val localYear = if (current.year == null && current.album != null) localIndex.yearFor(track.albumKey) else null

        if (!current.incomplete) {
            val fields = buildMap {
                if (localYear != null) put(TagField.YEAR, localYear)
                if (current.needsGenre) {
                    resolveGenreOrNull(track.albumKey, current.albumArtist ?: current.artist)
                        ?.let { put(TagField.GENRE, it) }
                }
            }
            if (fields.isEmpty()) return if (!current.needsGenre) Outcome.Complete else nothingFound()
            tags.write(track, TagEdit(fields = fields))
            return filledOutcome(fields, coverWritten = false)
        }

        val fallbackGenre = if (current.needsGenre) {
            resolveGenreOrNull(track.albumKey, current.albumArtist ?: current.artist)
        } else {
            null
        }
        val localFields = buildMap {
            if (localYear != null) put(TagField.YEAR, localYear)
            if (fallbackGenre != null) put(TagField.GENRE, fallbackGenre)
        }

        val albumKey = current.album?.let {
            "${MusicMatching.artistKey(current.albumArtist ?: current.artist)}|${MusicMatching.baseTitle(it)}"
        }

        // Con álbum, lo que falta es la carátula (si no, la canción no estaría incompleta)
        if (albumKey != null) {
            // 1. Herencia local de carátula desde otra pista del mismo álbum (0 ms de red)
            if (albumKey !in covers && albumKey !in localCoverMisses) {
                val localArt = inheritLocalAlbumArtwork(track)
                if (localArt != null) covers[albumKey] = localArt else localCoverMisses += albumKey
            }

            // 2. Rápido: portada de iTunes 600×600 por artista + álbum, sin esperar a MusicBrainz
            if (albumKey !in covers && albumKey !in itunesCoverMisses) {
                val result = metadata.albumCover(current.albumArtist ?: current.artist, current.album)
                val fastCover = result.getOrNull()
                when {
                    fastCover != null -> covers[albumKey] = fastCover
                    // Limitado o sin red no significa «no existe»: solo se recuerda una respuesta vacía real
                    result.exceptionOrNull() is ItunesRateLimitedException -> rateLimitedHere = true
                    result.isSuccess -> itunesCoverMisses += albumKey
                }
            }

            // 3. Carátula ya en caché (heredada o descargada): se escribe sin preguntar a MusicBrainz
            covers[albumKey]?.let { bytes ->
                val artEdit = artwork(bytes) ?: ArtworkEdit.Keep
                val edit = TagEdit(fields = localFields, artwork = artEdit)
                if (edit.isEmpty) return nothingFound()
                tags.write(track, edit)
                return filledOutcome(localFields, coverWritten = artEdit is ArtworkEdit.Replace)
            }

            // Varias canciones del disco sin pareja en MusicBrainz: no insistimos con el resto
            if ((albumSearchMisses[albumKey] ?: 0) >= MAX_ALBUM_MISSES) return writeLocal(track, localFields)
        }

        if (!current.searchable) return writeLocal(track, localFields)

        // 4. Búsqueda completa en MusicBrainz (con respaldo automático a iTunes Search dentro del repositorio)
        val plan = searchPlan(current)
        val cover = plan.coverFrom?.let { release -> coverFor(release, albumKey ?: keyOf(release)) }
        if (albumKey != null && cover == null) albumSearchMisses[albumKey] = (albumSearchMisses[albumKey] ?: 0) + 1

        val fields = buildMap {
            putAll(plan.fields)
            if (current.year == null && TagField.YEAR !in this && localYear != null) put(TagField.YEAR, localYear)
            if (current.needsGenre && TagField.GENRE !in this && fallbackGenre != null) put(TagField.GENRE, fallbackGenre)
        }
        val artEdit = cover?.let(::artwork) ?: ArtworkEdit.Keep
        val edit = TagEdit(fields = fields, artwork = artEdit)
        if (edit.isEmpty) return nothingFound()
        tags.write(track, edit)
        return filledOutcome(fields, coverWritten = artEdit is ArtworkEdit.Replace)
    }

    /**
     * Canción sin artista en las etiquetas (sale como «Artista desconocido»). Se prueba con los
     * nombres de sus carpetas (`Music/Ska-P/This Is Ska-P/`) y solo se acepta una grabación cuyo
     * artista coincida con una de ellas, mismo título y duración parecida. Entonces se rellena
     * también el artista; si ninguna carpeta encaja, no se toca nada.
     */
    private suspend fun processWithoutArtist(track: LocalTrack, current: MetadataFill.Current): Outcome {
        if (current.title.isBlank()) return Outcome.NotFound
        for (candidate in MetadataFill.artistsFromPath(track.relativePath)) {
            val probe = current.copy(artist = candidate)
            val suggestions = search(probe)
            val match = MetadataFill.matching(probe, suggestions).firstOrNull() ?: continue
            val plan = MetadataFill.plan(probe, suggestions, localIndex.existingGenres)
            val cover = plan.coverFrom?.let { coverFor(it, keyOf(it)) }
            val fields = buildMap {
                put(TagField.ARTIST, match.artist)
                putAll(plan.fields)
                if (current.needsGenre && TagField.GENRE !in this) {
                    resolveGenreOrNull(track.albumKey, match.artist)?.let { put(TagField.GENRE, it) }
                }
            }
            val artEdit = cover?.let(::artwork) ?: ArtworkEdit.Keep
            tags.write(track, TagEdit(fields = fields, artwork = artEdit))
            return filledOutcome(fields, coverWritten = artEdit is ArtworkEdit.Replace)
        }
        return Outcome.NotFound
    }

    /** Escribe solo lo heredado de la biblioteca (año del álbum, género del artista), si hay algo. */
    private suspend fun writeLocal(track: LocalTrack, fields: Map<TagField, String>): Outcome {
        if (fields.isEmpty()) return nothingFound()
        tags.write(track, TagEdit(fields = fields))
        return filledOutcome(fields, coverWritten = false)
    }

    /**
     * Plan a partir de MusicBrainz y, si ninguna de sus propuestas es la misma grabación, una
     * segunda opinión en iTunes (sus fichas suelen tener otra grafía del título o del disco).
     */
    private suspend fun searchPlan(current: MetadataFill.Current): MetadataFill.Plan {
        val suggestions = search(current)
        val plan = MetadataFill.plan(current, suggestions, localIndex.existingGenres)
        if (!plan.isEmpty) return plan
        // Si el repositorio ya cayó en iTunes (MusicBrainz sin resultados), no repetimos la misma consulta
        if (suggestions.isNotEmpty() && suggestions.all { it.recordingId.startsWith("itunes-") }) return plan
        val alternative = metadata.searchAlternative(current.title, current.artist).getOrElse { e ->
            if (e is ItunesRateLimitedException) rateLimitedHere = true
            return plan
        }
        return MetadataFill.plan(current, alternative, localIndex.existingGenres)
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
        covers[key]?.let { return it }
        val bytes = metadata.cover(release).getOrThrow() ?: return null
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
        // Al cancelar, WorkManager borra el progreso al instante, antes de que corra el finally
        memory.saveLastRun(progress)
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
            context.getString(if (progress.fixingGenres) R.string.tags_fix_genres_title else R.string.tags_bulk_title),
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
        /** Algo más que el enfriamiento de iTunes tras un 403/429 (30 s). */
        private const val RATE_LIMIT_WAIT_MS = 31_000L
        private const val MAX_RATE_LIMIT_WAITS = 2
        /** Canciones seguidas que siguen limitadas tras esperar: iTunes nos bloquea de verdad, no se espera más. */
        private const val MAX_RATE_LIMIT_STREAK = 3
        private const val MAX_ALBUM_MISSES = 3
        private const val SAVE_EVERY = 100
        private const val MAX_COVER_PX = 800
        private const val MAX_RAW_JPEG_BYTES = 250 * 1024
        private const val COVER_JPEG_QUALITY = 88

        private fun BulkTagsProgress.toData(stoppedOffline: Boolean = false) = workDataOf(
            KEY_TOTAL to total, KEY_DONE to done, KEY_FOUND to found,
            KEY_ALREADY to already, KEY_NOT_FOUND to notFound, KEY_RATE_LIMITED to rateLimited,
            KEY_ERRORS to errors, KEY_NO_ACCESS to noAccess, KEY_UNREADABLE to unreadable, KEY_FIX_GENRES to fixingGenres, KEY_COVERS to coversFilled, KEY_GENRES to genresFilled,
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
        const val KEY_NO_ACCESS = "no_access"
        const val KEY_UNREADABLE = "unreadable"
        /** Entrada y salida: pasada de corregir géneros guardados como código. */
        const val KEY_FIX_GENRES = "fix_genres"
        /** Entrada: revisar solo las canciones recordadas como «sin encontrar». */
        const val KEY_ONLY_NOT_FOUND = "only_not_found"
    }
}
