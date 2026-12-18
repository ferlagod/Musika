package com.ferlagod.musika.data.library

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import androidx.core.net.toUri
import com.ferlagod.musika.core.di.ApplicationScope
import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.repository.LibraryRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton

/** Por qué un archivo se considera dañado. */
enum class DamageReason {
    /** MediaStore lo tiene, pero el archivo ya no existe o no se puede abrir. */
    MISSING,
    /** El archivo pesa 0 bytes. */
    EMPTY,
    /** Ni Android ni el extractor encuentran audio que leer. */
    NO_AUDIO,
    /** Empieza bien, pero el final del audio no se puede leer (descarga o copia interrumpida). */
    TRUNCATED,
}

sealed interface DamagedScanState {
    data object Idle : DamagedScanState
    data class Running(val done: Int, val total: Int) : DamagedScanState
    /** Última búsqueda terminada: cuántas canciones se revisaron. */
    data class Finished(val checked: Int) : DamagedScanState
}

/**
 * Búsqueda activa de archivos dañados, lanzada por el usuario desde «Archivos dañados».
 *
 * Es conservadora a propósito, porque lo encontrado se propone borrar: solo se revisan formatos
 * que Android sabe leer (un APE o un WMA que Android no abre puede estar perfecto y usarse con
 * otra app) y cada archivo lleva su motivo para que se pueda revisar antes de borrar nada.
 *
 * El resultado se guarda en disco: sigue ahí al volver a la pantalla o tras reiniciar la app.
 * Corre en el ámbito de la aplicación, así que no se pierde si se sale de la pantalla.
 */
@Singleton
class DamagedFileScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val library: LibraryRepository,
    @ApplicationScope private val appScope: CoroutineScope,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val resultsFile get() = File(context.filesDir, "damaged_scan.txt")

    private val _found = MutableStateFlow(load())
    /** Pistas encontradas en la última búsqueda, con su motivo. */
    val found: StateFlow<Map<Long, DamageReason>> = _found.asStateFlow()

    private val _state = MutableStateFlow<DamagedScanState>(DamagedScanState.Idle)
    val state: StateFlow<DamagedScanState> = _state.asStateFlow()

    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = appScope.launch {
            val tracks = library.getAllTracks()
            _state.value = DamagedScanState.Running(0, tracks.size)
            val found = HashMap<Long, DamageReason>()
            try {
                tracks.forEachIndexed { i, track ->
                    yield() // cancelable entre archivos
                    check(track)?.let { found[track.id] = it }
                    if (i % PROGRESS_EVERY == 0 || i == tracks.lastIndex) {
                        _state.value = DamagedScanState.Running(i + 1, tracks.size)
                    }
                }
                _found.value = found
                save(found)
                _state.value = DamagedScanState.Finished(tracks.size)
            } catch (e: CancellationException) {
                _state.value = DamagedScanState.Idle
                throw e
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    /** Tras enviarlas a la papelera, para que dejen de aparecer. */
    fun forget(ids: Set<Long>) {
        if (ids.isEmpty()) return
        _found.update { it - ids }
        save(_found.value)
    }

    /** Revisa un archivo; null si está bien o si su formato no se puede comprobar con fiabilidad. */
    suspend fun check(track: LocalTrack): DamageReason? = withContext(io) {
        val pfd = try {
            context.contentResolver.openFileDescriptor(track.contentUri.toUri(), "r")
        } catch (e: FileNotFoundException) {
            return@withContext DamageReason.MISSING
        } catch (e: SecurityException) {
            return@withContext null // sin permiso no se puede saber
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo abrir ${track.displayName}", e)
            return@withContext null
        } ?: return@withContext DamageReason.MISSING
        pfd.use { fd ->
            if (fd.statSize == 0L) return@withContext DamageReason.EMPTY
            if (track.extension !in CHECKABLE) return@withContext null
            val extractor = MediaExtractor()
            try {
                try {
                    extractor.setDataSource(fd.fileDescriptor)
                } catch (e: Exception) {
                    // Android tampoco le sacó duración: no es un formato raro, es que no hay audio
                    return@withContext if (track.durationMs <= 0) DamageReason.NO_AUDIO else null
                }
                val audio = (0 until extractor.trackCount).firstOrNull {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                } ?: return@withContext DamageReason.NO_AUDIO
                extractor.selectTrack(audio)
                val buffer = ByteBuffer.allocate(SAMPLE_BUFFER)
                if (extractor.readSampleData(buffer, 0) < 0) return@withContext DamageReason.NO_AUDIO
                // Final: se salta al 90 % y se intenta leer. Solo en pistas con duración conocida
                // y no muy cortas, donde ese salto es fiable
                val format = extractor.getTrackFormat(audio)
                val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else -1L
                if (durationUs >= MIN_DURATION_FOR_END_CHECK_US) {
                    extractor.seekTo(durationUs * 9 / 10, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    if (extractor.sampleTime < 0 || extractor.readSampleData(buffer, 0) < 0) {
                        return@withContext DamageReason.TRUNCATED
                    }
                }
                null
            } catch (e: Exception) {
                Log.w(TAG, "Error al revisar ${track.displayName}", e)
                null
            } finally {
                extractor.release()
            }
        }
    }

    private val LocalTrack.extension get() = displayName.substringAfterLast('.', "").lowercase()

    private fun load(): Map<Long, DamageReason> = runCatching {
        if (!resultsFile.exists()) return emptyMap()
        resultsFile.readLines().mapNotNull { line ->
            val (id, reason) = line.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
            val r = DamageReason.entries.firstOrNull { it.name == reason } ?: return@mapNotNull null
            id.toLongOrNull()?.let { it to r }
        }.toMap()
    }.getOrDefault(emptyMap())

    private fun save(found: Map<Long, DamageReason>) {
        runCatching { resultsFile.writeText(found.entries.joinToString("\n") { "${it.key}:${it.value.name}" }) }
            .onFailure { Log.w(TAG, "No se pudo guardar el resultado", it) }
    }

    private companion object {
        const val TAG = "DamagedFileScanner"
        const val PROGRESS_EVERY = 10
        const val SAMPLE_BUFFER = 512 * 1024
        const val MIN_DURATION_FOR_END_CHECK_US = 20_000_000L

        /** Formatos que Android lee de serie: en ellos, no poder leer el audio sí es un daño real. */
        val CHECKABLE = setOf("mp3", "m4a", "mp4", "aac", "flac", "ogg", "oga", "opus", "wav", "amr", "3gp", "mka", "mkv", "webm")
    }
}
