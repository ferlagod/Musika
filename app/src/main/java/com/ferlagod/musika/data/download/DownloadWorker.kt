package com.ferlagod.musika.data.download

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.ferlagod.musika.R
import com.ferlagod.musika.data.discover.MusicMatching
import com.ferlagod.musika.data.local.db.dao.DownloadTaskDao
import com.ferlagod.musika.data.local.db.entity.DownloadTaskEntity
import com.ferlagod.musika.data.remote.HtmlEntities
import com.ferlagod.musika.data.remote.youtube.NewPipeDownloader
import com.ferlagod.musika.data.remote.youtube.YouTubeMusicSource
import com.ferlagod.musika.domain.model.DownloadStatus
import com.ferlagod.musika.domain.model.TrackMetadata
import com.ferlagod.musika.domain.repository.LibraryRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.File
import java.io.IOException

/**
 * Descarga una pista: busca la fuente en YouTube Music (si no venía dada), extrae el audio,
 * lo descarga por bloques, lo reempaqueta a MP4, lo etiqueta con carátula y lo publica en
 * `Music/<Artista>/`. Cada etapa queda reflejada en la fila de `download_tasks`.
 */
@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val dao: DownloadTaskDao,
    private val youtube: YouTubeMusicSource,
    private val storage: DownloadStorage,
    private val downloader: NewPipeDownloader,
    private val library: LibraryRepository,
) : CoroutineWorker(context, params) {

    private val taskId: String get() = inputData.getString(KEY_TASK_ID).orEmpty()
    private var title: String = ""

    override suspend fun getForegroundInfo(): ForegroundInfo =
        foregroundInfo(applicationContext.getString(R.string.download_state_queued), null)

    override suspend fun doWork(): Result {
        val task = dao.get(taskId) ?: return Result.failure()
        if (task.status == DownloadStatus.CANCELLED || task.status == DownloadStatus.COMPLETED) return Result.success()
        title = "${task.artist} – ${task.title}"
        DownloadNotifications.ensureChannel(applicationContext)
        return gate.withPermit { download(task) }
    }

    private suspend fun download(task: DownloadTaskEntity): Result {
        val id = task.id
        val work = mutableListOf<File>()
        try {
            // 1. Fuente de audio
            var source = task.resolvedSourceUrl
            var fallbackArtwork: String? = null
            if (source == null) {
                stage(DownloadStatus.SEARCHING_SOURCE, R.string.download_state_searching)
                val candidates = youtube.searchSongs("${task.artist} ${task.title}", limit = 10)
                val best = MusicMatching.bestSource(candidates, task.title, task.artist, task.durationMs)
                    ?: return fail(id, applicationContext.getString(R.string.download_error_no_source))
                source = best.sourceUrl!!
                fallbackArtwork = best.artworkUrl
                dao.setResolvedSource(id, source, now())
            }
            // 2. Descarga por bloques. YouTube rechaza a veces la URL del audio (403, corte): se pide
            // una nueva y se reintenta aquí mismo, sin gastar los reintentos de WorkManager (que
            // esperan 30 s cada uno y, en lotes, acababan dejando descargas como fallidas)
            stage(DownloadStatus.RESOLVING_METADATA, R.string.download_state_resolving)
            var audio = youtube.resolveAudio(source)
            var raw = File(storage.workDir, "$id.${audio.extension}").also { work += it }
            for (attempt in 1..STREAM_ATTEMPTS) {
                stage(DownloadStatus.DOWNLOADING, R.string.download_state_downloading)
                try {
                    downloadRanged(audio.streamUrl, raw)
                    break
                } catch (e: IOException) {
                    if (attempt == STREAM_ATTEMPTS || e is ContentNotAvailableException) throw e
                    Log.w(TAG_LOG, "Descarga de $id cortada (intento $attempt), se pide otra URL", e)
                    delay(STREAM_RETRY_DELAY_MS * attempt)
                    stage(DownloadStatus.RESOLVING_METADATA, R.string.download_state_resolving)
                    audio = youtube.resolveAudio(source)
                    raw.delete()
                    raw = File(storage.workDir, "$id.${audio.extension}").also { if (it !in work) work += it }
                }
            }

            // 3. MP4 normal + etiquetas
            stage(DownloadStatus.TAGGING, R.string.download_state_tagging)
            // Entidades HTML que llegan a veces de YouTube («L&apos;Enfant Sauvage»)
            val meta = metadataOf(
                task, album = audio.album, year = audio.year, durationMs = audio.durationMs,
                artworkUrl = fallbackArtwork ?: audio.thumbnailUrl,
            )
            val artwork = storage.fetchArtwork(meta.artworkUrl)
            var final = raw
            var mime = audio.mimeType
            var tagged = false
            // Reempaquetar y etiquetar carga el archivo en memoria: con varias descargas a la vez se
            // hace de una en una (antes, en lotes, alguna se quedaba sin título, artista ni carátula)
            postProcess.withLock {
                for (attempt in 1..TAG_ATTEMPTS) {
                    var candidate = raw
                    if (audio.extension == "m4a") {
                        val remuxed = File(storage.workDir, "$id-final.m4a").also { if (it !in work) work += it }
                        val mux = File(storage.workDir, "$id-mux.m4a").also { if (it !in work) work += it }
                        val ok = runCatching {
                            AudioRemuxer.remuxToMp4(raw, mux)
                            val bytes = mux.readBytes()
                            mux.delete()
                            remuxed.outputStream().buffered().use { Mp4Normalizer.normalizeTo(bytes, it) }
                        }.onFailure { Log.w(TAG_LOG, "No se pudo reempaquetar $id (intento $attempt)", it) }.isSuccess
                        if (ok) candidate = remuxed
                        mime = "audio/mp4"
                    }
                    final = candidate
                    tagged = storage.tag(candidate, meta, artwork) && storage.hasTags(candidate, meta, artwork != null)
                    if (tagged) break
                    Log.w(TAG_LOG, "Etiquetas no guardadas en ${candidate.name} (intento $attempt)")
                }
            }

            // 4. Publicar en la biblioteca
            stage(DownloadStatus.SCANNING, R.string.download_state_saving)
            val name = DownloadStorage.fileName(meta.artist, meta.title, audio.extension)
            val folder = storage.artistFolder(ArtistFolders.artistFor(meta.artist, meta.albumArtist))
            val uri = storage.publish(final, name, mime, folder)
            dao.setOutputUri(id, uri.toString(), now())
            storage.scan(uri, name, folder)
            runCatching { library.refresh() }
            // Se publica igualmente (el audio está bien), pero se avisa en Descargas: así se ve qué
            // canciones hay que completar con el editor o con «Completar etiquetas»
            val warning = if (tagged) null else applicationContext.getString(R.string.download_untagged)
            dao.updateStatus(id, DownloadStatus.COMPLETED, warning, now())
            return Result.success()
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                val byUser = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && stopReason == WorkInfo.STOP_REASON_CANCELLED_BY_APP
                val current = dao.status(id)
                if (current != DownloadStatus.CANCELLED) {
                    dao.updateStatus(id, if (byUser) DownloadStatus.CANCELLED else DownloadStatus.QUEUED, null, now())
                }
            }
            throw e
        } catch (e: Exception) {
            val retriable = e is IOException && e !is ContentNotAvailableException && runAttemptCount < MAX_RETRIES
            Log.w(TAG_LOG, "Descarga $id fallida (intento ${runAttemptCount + 1}, reintentable: $retriable)", e)
            return if (retriable) {
                dao.updateStatus(id, DownloadStatus.QUEUED, e.message, now())
                Result.retry()
            } else {
                fail(id, describe(e))
            }
        } finally {
            work.forEach { it.delete() }
        }
    }

    /**
     * YouTube limita la velocidad de las peticiones grandes sin `Range`; por bloques va a velocidad
     * normal y permite informar del progreso.
     */
    private suspend fun downloadRanged(url: String, target: File) = withContext(Dispatchers.IO) {
        val client = downloader.client
        var total: Long? = null
        var position = 0L
        var lastReport = 0L
        val buffer = ByteArray(64 * 1024)
        target.outputStream().buffered().use { out ->
            while (total == null || position < total!!) {
                currentCoroutineContext().ensureActive()
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", NewPipeDownloader.USER_AGENT)
                    .header("Range", "bytes=$position-${position + CHUNK - 1}")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.code == 416 && position > 0) {
                        total = position
                        return@use
                    }
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    if (total == null) {
                        total = parseTotal(response.header("Content-Range"))
                            ?: response.body.contentLength().takeIf { response.code == 200 && it > 0 }
                    }
                    var readThisRequest = 0L
                    response.body.byteStream().use { input ->
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            position += n
                            readThisRequest += n
                            val t = System.currentTimeMillis()
                            if (t - lastReport > PROGRESS_INTERVAL_MS) {
                                lastReport = t
                                currentCoroutineContext().ensureActive()
                                reportProgress(position, total)
                            }
                        }
                    }
                    // Servidor sin soporte de Range (todo de una vez) o bloque final más corto.
                    if (response.code == 200 || (total == null && readThisRequest < CHUNK)) total = position
                    if (readThisRequest == 0L) throw IOException("Descarga interrumpida")
                }
            }
        }
        reportProgress(position, total)
    }

    private suspend fun reportProgress(done: Long, total: Long?) {
        dao.updateProgress(taskId, done, total, now())
        val percent = total?.takeIf { it > 0 }?.let { (done * 100 / it).toInt() }
        setProgress(workDataOf(KEY_PROGRESS to (percent ?: -1)))
        val text = applicationContext.getString(R.string.download_state_downloading) + (percent?.let { " · $it %" } ?: "")
        setForegroundSafe(text, percent)
    }

    private suspend fun stage(status: DownloadStatus, textRes: Int) {
        dao.updateStatus(taskId, status, null, now())
        setForegroundSafe(applicationContext.getString(textRes), null)
    }

    private suspend fun fail(id: String, message: String): Result {
        dao.updateStatus(id, DownloadStatus.FAILED, message, now())
        return Result.failure()
    }

    private fun describe(e: Exception): String = when (e) {
        is ReCaptchaException -> applicationContext.getString(R.string.download_error_captcha)
        is ContentNotAvailableException -> applicationContext.getString(R.string.download_error_unavailable)
        is IOException -> applicationContext.getString(R.string.download_error_network)
        else -> e.message ?: e.javaClass.simpleName
    }

    /** En segundo plano Android puede no permitir el servicio en primer plano; la descarga sigue igual. */
    private suspend fun setForegroundSafe(text: String, percent: Int?) {
        try {
            setForeground(foregroundInfo(text, percent))
        } catch (_: IllegalStateException) {
        } catch (_: SecurityException) {
        }
    }

    private fun foregroundInfo(text: String, percent: Int?): ForegroundInfo {
        val notification = DownloadNotifications.progress(
            applicationContext,
            title.ifEmpty { applicationContext.getString(R.string.downloads_title) },
            text,
            percent,
            WorkManager.getInstance(applicationContext).createCancelPendingIntent(id),
        )
        val notificationId = DownloadNotifications.notificationId(taskId)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    private fun now() = System.currentTimeMillis()

    companion object {
        const val KEY_TASK_ID = "task_id"
        const val KEY_PROGRESS = "progress"
        const val TAG = "download"
        private const val TAG_LOG = "DownloadWorker"
        fun uniqueName(taskId: String) = "download-$taskId"

        private const val CHUNK = 4L * 1024 * 1024
        private const val PROGRESS_INTERVAL_MS = 500L
        private const val MAX_RETRIES = 2

        /** Como mucho dos descargas a la vez, para no saturar la red ni a YouTube. */
        private val gate = Semaphore(2)

        /** Reempaquetado y etiquetado: de uno en uno, que cargan el archivo entero en memoria. */
        private val postProcess = Mutex()
        private const val TAG_ATTEMPTS = 2
        private const val STREAM_ATTEMPTS = 3
        private const val STREAM_RETRY_DELAY_MS = 1_500L

        /** Metadatos que se escriben en el archivo: los de la tarea, completados con los de la fuente. */
        fun metadataOf(
            task: DownloadTaskEntity,
            album: String? = null,
            year: Int? = null,
            durationMs: Long? = null,
            artworkUrl: String? = null,
        ) = TrackMetadata(
            title = HtmlEntities.decode(task.title), artist = HtmlEntities.decode(task.artist),
            album = (task.album ?: album)?.let(HtmlEntities::decode),
            albumArtist = task.albumArtist?.let(HtmlEntities::decode),
            year = task.year ?: year, trackNumber = task.trackNumber, discNumber = task.discNumber, genre = task.genre,
            durationMs = task.durationMs ?: durationMs, isrc = task.isrc,
            artworkUrl = task.artworkUrl ?: artworkUrl,
        )

        /** `bytes 0-1023/4567` → 4567. */
        fun parseTotal(contentRange: String?): Long? =
            contentRange?.substringAfterLast('/', "")?.trim()?.toLongOrNull()
    }
}
