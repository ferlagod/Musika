package com.ferlagod.musika.data.tags

import android.content.Context
import android.content.pm.ServiceInfo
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
import com.ferlagod.musika.domain.lyrics.BulkLyricsProgress
import com.ferlagod.musika.domain.model.ArtworkEdit
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.MetadataSuggestion
import com.ferlagod.musika.domain.model.TagEdit
import com.ferlagod.musika.domain.model.TagField
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.MetadataRepository
import com.ferlagod.musika.domain.repository.TagRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

/**
 * Recorre la biblioteca y completa las etiquetas vacías (álbum, año, género, nº de pista...) y la
 * carátula de las canciones a las que les falta. Lo encontrado se escribe dentro del propio archivo
 * de audio, así lo ve cualquier reproductor. Nunca sobrescribe un dato que ya existe (ver [MetadataFill]).
 *
 * Diseñado para ser rápido y ligero incluso en bibliotecas grandes:
 * - MusicBrainz (1 req/s) solo se consulta cuando falta álbum o carátula ([MetadataFill.Current.incomplete]).
 * - El género musical se resuelve primero heredándolo en 0 ms del mismo álbum/artista local y, si
 *   no existe en la biblioteca, con 1 sola petición rápida por artista (iTunes Search) cacheada para
 *   todas sus canciones.
 * - Las canciones ya revisadas se saltan sin abrir el archivo mientras no cambien ([TagScanMemory]).
 * - Las carátulas se buscan como máximo una vez por álbum.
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

    /** Carátulas ya buscadas en esta pasada, por álbum (nombre + artista normalizados); null = no hay. */
    private val covers = HashMap<String, ByteArray?>()

    /** Géneros ya consultados en red durante esta pasada, por clave de artista; null = no encontrado. */
    private val artistGenres = HashMap<String, String?>()

    /** Índice de géneros ya existentes en la biblioteca local (0 ms, 0 red). */
    private lateinit var localGenres: MetadataFill.LocalGenreIndex

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(BulkLyricsProgress())

    override suspend fun doWork(): Result {
        DownloadNotifications.ensureChannel(applicationContext)
        val checked = memory.load()
        val tracks = library.getAllTracks().sortedWith(compareBy({ albumGroup(it) }, { it.id }))
        localGenres = MetadataFill.LocalGenreIndex(tracks)
        var progress = BulkLyricsProgress(total = tracks.size)
        publish(progress, force = true)
        var consecutiveErrors = 0
        var unsaved = 0
        try {
            for (track in tracks) {
                val prev = checked[track.id]
                // Revisada con la versión actual y sin cambios desde entonces: ni se abre
                if (prev != null && prev.modified == track.dateModifiedEpochSec && prev.version >= TagScanMemory.CURRENT_VERSION) {
                    progress = progress.record(BulkLyricsProgress.Outcome.ALREADY)
                    publish(progress)
                    continue
                }
                // Revisada antes (v1: ya tenía álbum/carátula revisados) y MediaStore ya muestra género:
                // la promocionamos a v2 en 0 ms sin abrir el archivo
                val v1OnlyNeedsGenre = prev != null && prev.modified == track.dateModifiedEpochSec
                if (v1OnlyNeedsGenre && MetadataFill.clean(track.genre) != null) {
                    checked[track.id] = TagScanMemory.Entry(track.dateModifiedEpochSec, TagScanMemory.CURRENT_VERSION)
                    if (++unsaved >= SAVE_EVERY) { memory.save(checked); unsaved = 0 }
                    progress = progress.record(BulkLyricsProgress.Outcome.ALREADY)
                    publish(progress)
                    continue
                }

                val outcome = try {
                    if (v1OnlyNeedsGenre) fillGenreOnly(track) else process(track)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SecurityException) {
                    Log.w(TAG_LOG, "Sin permiso para escribir ${track.displayName}")
                    Outcome.NO_ACCESS
                } catch (_: ItunesRateLimitedException) {
                    Outcome.RATE_LIMITED
                } catch (e: Exception) {
                    Log.w(TAG_LOG, "Error con ${track.displayName}", e)
                    Outcome.ERROR
                }
                // Los fallos de red y de permiso se reintentan en la próxima pasada. Las rellenadas
                // cambian de fecha al escribirlas: se vuelven a mirar una vez y quedan como completas
                if (outcome == Outcome.COMPLETE || outcome == Outcome.NOT_FOUND || outcome == Outcome.UNREADABLE) {
                    checked[track.id] = TagScanMemory.Entry(track.dateModifiedEpochSec, TagScanMemory.CURRENT_VERSION)
                    if (++unsaved >= SAVE_EVERY) { memory.save(checked); unsaved = 0 }
                }
                progress = progress.record(outcome.progress)
                // Solo los fallos de red cuentan para detenerse; un archivo sin permiso no
                consecutiveErrors = if (outcome == Outcome.ERROR) consecutiveErrors + 1 else 0
                publish(progress, force = outcome == Outcome.FILLED || outcome == Outcome.ERROR)
                if (consecutiveErrors >= MAX_CONSECUTIVE_ERRORS) {
                    return Result.failure(progress.toData(stoppedOffline = true))
                }
            }
        } finally {
            // También al cancelar: lo revisado hasta ahí no se repite
            memory.save(checked)
            if (progress.found > 0) runCatching { library.refresh() }
        }
        return Result.success(progress.toData())
    }

    /** Clave de disco para recorrer juntas las canciones del mismo álbum. */
    private fun albumGroup(t: LocalTrack): String =
        "${MusicMatching.artistKey(t.albumArtist ?: t.artist)}|${MusicMatching.baseTitle(t.album)}"

    private enum class Outcome(val progress: BulkLyricsProgress.Outcome) {
        FILLED(BulkLyricsProgress.Outcome.FOUND),
        COMPLETE(BulkLyricsProgress.Outcome.ALREADY),
        NOT_FOUND(BulkLyricsProgress.Outcome.NOT_FOUND),
        NO_ACCESS(BulkLyricsProgress.Outcome.NOT_FOUND),
        RATE_LIMITED(BulkLyricsProgress.Outcome.NOT_FOUND),
        UNREADABLE(BulkLyricsProgress.Outcome.NOT_FOUND),
        ERROR(BulkLyricsProgress.Outcome.ERROR),
    }

    /**
     * Vía rápida para canciones ya revisadas antes (v1) a las que solo les falta el género:
     * no consulta MusicBrainz ni abre el archivo si no existe género para el artista.
     */
    private suspend fun fillGenreOnly(track: LocalTrack): Outcome {
        val artist = MetadataFill.clean(track.groupingArtist) ?: MetadataFill.clean(track.artist) ?: return Outcome.NOT_FOUND
        val genre = resolveGenre(track.albumKey, artist) ?: return Outcome.NOT_FOUND
        val read = try {
            tags.read(track)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG_LOG, "No se pueden leer las etiquetas de ${track.displayName}: ${e.message}")
            return Outcome.UNREADABLE
        }
        // Nunca sobrescribir un género que ya exista en las etiquetas reales del archivo
        if (MetadataFill.clean(read.values[TagField.GENRE]) != null) return Outcome.COMPLETE
        tags.write(track, TagEdit(fields = mapOf(TagField.GENRE to genre)))
        return Outcome.FILLED
    }

    private suspend fun process(track: LocalTrack): Outcome {
        // Un archivo que el lector de etiquetas no entiende (cabecera rara, formato dañado...) es un
        // problema de ese archivo, no de la conexión: se salta sin contar para detener la pasada
        val read = try {
            tags.read(track)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG_LOG, "No se pueden leer las etiquetas de ${track.displayName}: ${e.message}")
            return Outcome.UNREADABLE
        }
        val current = MetadataFill.Current.of(read, track.durationMs)
        if (!current.incomplete) {
            if (!current.needsGenre) return Outcome.COMPLETE
            if (!current.artistSearchable) return Outcome.NOT_FOUND
            // Ya tiene álbum y carátula: resolvemos solo el género rápido por artista sin tocar MusicBrainz
            val genre = resolveGenre(track.albumKey, current.albumArtist ?: current.artist) ?: return Outcome.NOT_FOUND
            tags.write(track, TagEdit(fields = mapOf(TagField.GENRE to genre)))
            return Outcome.FILLED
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

        if (!current.searchable) {
            if (fallbackGenre != null) {
                tags.write(track, TagEdit(fields = mapOf(TagField.GENRE to fallbackGenre)))
                return Outcome.FILLED
            }
            return Outcome.NOT_FOUND
        }

        val albumKey = current.album?.let { "${MusicMatching.artistKey(current.albumArtist ?: current.artist)}|${MusicMatching.baseTitle(it)}" }
        // Tiene álbum, así que solo le falta la carátula (y quizá género): si ya se buscó la carátula
        // de su disco, se reutiliza sin volver a preguntar a MusicBrainz
        if (albumKey != null && covers.containsKey(albumKey)) {
            val artEdit = covers[albumKey]?.let(::artwork) ?: ArtworkEdit.Keep
            val fields = if (fallbackGenre != null) mapOf(TagField.GENRE to fallbackGenre) else emptyMap()
            val edit = TagEdit(fields = fields, artwork = artEdit)
            if (edit.isEmpty) return Outcome.NOT_FOUND
            tags.write(track, edit)
            return Outcome.FILLED
        }

        val suggestions = search(current)
        val plan = MetadataFill.plan(current, suggestions)
        val cover = plan.coverFrom?.let { release -> coverFor(release, albumKey ?: keyOf(release)) }
        // Disco sin carátula encontrable: el resto de sus canciones no vuelve a buscarla
        if (albumKey != null && !current.hasArtwork && !covers.containsKey(albumKey)) covers[albumKey] = cover

        val fields = if (current.needsGenre && TagField.GENRE !in plan.fields && fallbackGenre != null) {
            plan.fields + (TagField.GENRE to fallbackGenre)
        } else {
            plan.fields
        }
        val edit = TagEdit(fields = fields, artwork = cover?.let(::artwork) ?: ArtworkEdit.Keep)
        if (edit.isEmpty) return Outcome.NOT_FOUND
        tags.write(track, edit)
        return Outcome.FILLED
    }

    /**
     * Género rápido para una canción:
     * 1. Herencia local del mismo álbum o del mismo artista (0 ms, 0 red).
     * 2. Caché de sesión por artista (0 ms, 0 red).
     * 3. 1 sola consulta rápida a iTunes Search por artista único.
     */
    private suspend fun resolveGenre(albumKey: Long, artist: String): String? {
        localGenres.genreFor(albumKey, artist)?.let { return it }
        val key = MusicMatching.artistKey(artist)
        if (key.isEmpty()) return null
        if (artistGenres.containsKey(key)) return artistGenres[key]
        val fetched = metadata.artistGenre(artist).getOrThrow()
        artistGenres[key] = fetched
        return fetched
    }

    /** El ritmo y los reintentos ante 503 los pone [com.ferlagod.musika.data.remote.MusicBrainzRateLimiter]. */
    private suspend fun search(current: MetadataFill.Current): List<MetadataSuggestion> =
        metadata.search(current.title, current.artist, current.album).getOrThrow()

    private suspend fun coverFor(release: MetadataSuggestion, key: String): ByteArray? {
        if (covers.containsKey(key)) return covers[key]
        // Un fallo de red se propaga (cuenta como error y se reintenta otro día); solo se recuerda
        // como «sin carátula» lo que Cover Art Archive no tiene de verdad
        val bytes = metadata.cover(release).getOrThrow()
        covers[key] = bytes
        return bytes
    }

    private fun keyOf(s: MetadataSuggestion) =
        "${MusicMatching.artistKey(s.albumArtist ?: s.artist)}|${MusicMatching.baseTitle(s.album.orEmpty())}"

    private fun artwork(bytes: ByteArray): ArtworkEdit.Replace? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val mime = bounds.outMimeType ?: "image/jpeg"
        return ArtworkEdit.Replace(bytes, mime, bounds.outWidth, bounds.outHeight)
    }

    /** Las saltadas sin abrir se publican de 100 en 100: son miles y cada aviso escribe en disco. */
    private suspend fun publish(progress: BulkLyricsProgress, force: Boolean = false) {
        if (!force && progress.done % 100 != 0 && progress.done != progress.total) return
        setProgress(progress.toData())
        if (progress.done % NOTIFY_EVERY == 0 || progress.done == progress.total) {
            runCatching { setForeground(foregroundInfo(progress)) }
        }
    }

    private fun foregroundInfo(progress: BulkLyricsProgress): ForegroundInfo {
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
        /** Cada cuántas canciones revisadas se guarda la memoria (por si el sistema mata el proceso). */
        private const val SAVE_EVERY = 25

        private fun BulkLyricsProgress.toData(stoppedOffline: Boolean = false) = workDataOf(
            KEY_TOTAL to total, KEY_DONE to done, KEY_FOUND to found,
            KEY_ALREADY to already, KEY_NOT_FOUND to notFound, KEY_ERRORS to errors,
            KEY_OFFLINE to stoppedOffline,
        )

        const val KEY_TOTAL = "total"
        const val KEY_DONE = "done"
        const val KEY_FOUND = "found"
        const val KEY_ALREADY = "already"
        const val KEY_NOT_FOUND = "not_found"
        const val KEY_ERRORS = "errors"
        const val KEY_OFFLINE = "offline"
    }
}
