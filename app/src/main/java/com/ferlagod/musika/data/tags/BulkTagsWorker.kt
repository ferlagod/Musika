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
 * carátula de las canciones a las que les falta, con MusicBrainz y Cover Art Archive. Lo encontrado
 * se escribe dentro del propio archivo de audio, así lo ve cualquier reproductor. Nunca sobrescribe
 * un dato que ya existe (ver [MetadataFill]).
 *
 * Para no tardar horas en bibliotecas grandes:
 * - Solo se busca en internet si falta lo importante, el álbum o la carátula ([MetadataFill.Current.incomplete]).
 * - Las canciones ya revisadas se saltan sin abrir el archivo mientras no cambie ([TagScanMemory]).
 * - Se recorren agrupadas por disco: una sola búsqueda de carátula por álbum, encontrada o no.
 * MusicBrainz pide como mucho una petición por segundo: va de una en una.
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

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(BulkLyricsProgress())

    override suspend fun doWork(): Result {
        DownloadNotifications.ensureChannel(applicationContext)
        val checked = memory.load()
        val tracks = library.getAllTracks().sortedWith(compareBy({ albumGroup(it) }, { it.id }))
        var progress = BulkLyricsProgress(total = tracks.size)
        publish(progress, force = true)
        var consecutiveErrors = 0
        var unsaved = 0
        try {
            for (track in tracks) {
                // Revisada antes y sin cambios desde entonces: ni se abre
                if (checked[track.id] == track.dateModifiedEpochSec) {
                    progress = progress.record(BulkLyricsProgress.Outcome.ALREADY)
                    publish(progress)
                    continue
                }
                val outcome = try {
                    process(track)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SecurityException) {
                    Log.w(TAG_LOG, "Sin permiso para escribir ${track.displayName}")
                    Outcome.NO_ACCESS
                } catch (e: Exception) {
                    Log.w(TAG_LOG, "Error con ${track.displayName}", e)
                    Outcome.ERROR
                }
                // Los fallos de red y de permiso se reintentan en la próxima pasada. Las rellenadas
                // cambian de fecha al escribirlas: se vuelven a mirar una vez y quedan como completas
                if (outcome == Outcome.COMPLETE || outcome == Outcome.NOT_FOUND || outcome == Outcome.UNREADABLE) {
                    checked[track.id] = track.dateModifiedEpochSec
                    if (++unsaved >= SAVE_EVERY) { memory.save(checked); unsaved = 0 }
                }
                progress = progress.record(outcome.progress)
                // Solo los fallos de red cuentan para detenerse; un archivo sin permiso no
                consecutiveErrors = if (outcome == Outcome.ERROR) consecutiveErrors + 1 else 0
                publish(progress, force = true)
                if (consecutiveErrors >= MAX_CONSECUTIVE_ERRORS) {
                    return Result.failure(progress.toData(stoppedOffline = true))
                }
            }
        } finally {
            // También al cancelar: lo revisado hasta ahí no se repite
            memory.save(checked)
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
        UNREADABLE(BulkLyricsProgress.Outcome.NOT_FOUND),
        ERROR(BulkLyricsProgress.Outcome.ERROR),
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
        if (!current.incomplete) return Outcome.COMPLETE
        if (!current.searchable) return Outcome.NOT_FOUND

        val albumKey = current.album?.let { "${MusicMatching.artistKey(current.albumArtist ?: current.artist)}|${MusicMatching.baseTitle(it)}" }
        // Tiene álbum, así que solo le falta la carátula: si ya se buscó la de su disco, se reutiliza
        // (o se da por no encontrada) sin volver a preguntar a MusicBrainz
        if (albumKey != null && covers.containsKey(albumKey)) {
            val bytes = covers[albumKey] ?: return Outcome.NOT_FOUND
            tags.write(track, TagEdit(artwork = artwork(bytes) ?: return Outcome.NOT_FOUND))
            return Outcome.FILLED
        }

        val suggestions = search(current)
        val plan = MetadataFill.plan(current, suggestions)
        val cover = plan.coverFrom?.let { release -> coverFor(release, albumKey ?: keyOf(release)) }
        // Disco sin carátula encontrable: el resto de sus canciones no vuelve a buscarla
        if (albumKey != null && !current.hasArtwork && !covers.containsKey(albumKey)) covers[albumKey] = cover
        if (plan.isEmpty) return Outcome.NOT_FOUND

        val edit = TagEdit(fields = plan.fields, artwork = cover?.let(::artwork) ?: ArtworkEdit.Keep)
        if (edit.isEmpty) return Outcome.NOT_FOUND
        tags.write(track, edit)
        return Outcome.FILLED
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
