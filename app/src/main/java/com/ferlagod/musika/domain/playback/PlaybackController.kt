package com.ferlagod.musika.domain.playback

import com.ferlagod.musika.domain.model.RepeatMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Control del reproductor desde la capa de presentación. La implementación habla con el
 * servicio Media3 a través de un MediaController; los ViewModels solo conocen esta interfaz.
 */
interface PlaybackController {
    val state: StateFlow<PlaybackState>

    /** Posición actual cada ~500 ms mientras se recolecta (para barras de progreso y letras). */
    fun positionUpdates(): Flow<Long>
    /** Posición exacta en este instante (para marcar tiempos en el editor de letras). */
    fun currentPositionMs(): Long

    fun play()
    fun pause()
    fun togglePlayPause()
    fun skipToNext()
    fun skipToPrevious()
    fun skipToIndex(index: Int)
    fun seekTo(positionMs: Long)
    fun setRepeatMode(mode: RepeatMode)
    fun setShuffleEnabled(enabled: Boolean)

    /** Velocidad (0,5x–2x) y tono (1 = original). El servicio los recuerda entre sesiones. */
    fun setSpeedAndPitch(speed: Float, pitch: Float)

    /** Repetición A-B de la pista actual; se borra sola al cambiar de pista. */
    val abRepeat: StateFlow<AbRepeat>
    /** Marca A (primera vez) o B (segunda) en la posición actual; con el tramo completo, empieza otro. */
    fun markAbPoint()
    fun clearAbRepeat()

    /**
     * Reproduce [trackIds] empezando en [startIndex]. Con [inNewQueue] crea una cola nueva y la
     * activa (la cola anterior conserva su pista y posición); si no, sustituye la cola activa.
     */
    suspend fun playTracks(trackIds: List<Long>, startIndex: Int, inNewQueue: Boolean): PlayTracksResult

    /**
     * «Aleatorio» de una lista: la cola activa pasa a ser [trackIds] barajadas, en ese orden y con
     * el modo aleatorio del reproductor apagado. Así el orden es la propia cola guardada: se
     * reanuda igual tras reiniciar o conectar Android Auto, y quitar canciones no repite ninguna.
     */
    suspend fun playShuffled(trackIds: List<Long>): PlayTracksResult

    /** Cambia a otra cola y reanuda en la pista y el milisegundo donde se quedó. */
    suspend fun activateQueue(queueId: Long, play: Boolean): Boolean

    /** Añade al final de la cola activa, o justo después de la pista actual con [next]. */
    fun enqueue(trackIds: List<Long>, next: Boolean)

    /** Edición de la cola activa (el servicio persiste el resultado). */
    fun moveQueueItem(from: Int, to: Int)
    fun removeQueueItem(index: Int)

    /** «No me gusta»: quita la pista actual de la cola y borra su archivo (lo hace el servicio). */
    fun dislikeCurrent()

    /**
     * Suelta el archivo que está sonando para poder reescribirlo (editor de etiquetas) y
     * devuelve si estaba reproduciendo. Después hay que llamar a [reloadAfterFileEdit].
     */
    fun releaseForFileEdit(): Boolean
    /** Vuelve a abrir la pista actual en la misma posición tras modificar su archivo. */
    fun reloadAfterFileEdit(play: Boolean)
}

data class PlaybackState(
    val isConnected: Boolean = false,
    val currentTrackId: Long? = null,
    val title: String? = null,
    val artist: String? = null,
    val artworkUri: String? = null,
    val currentIndex: Int = 0,
    val queueSize: Int = 0,
    val isPlaying: Boolean = false,
    /**
     * El botón debe mostrar «pausa»: el usuario quiere que suene aunque esté cargando o esperando el
     * foco de audio. Usar esto para el icono (con [isPlaying] parpadea durante la carga).
     */
    val showPause: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    /**
     * Pistas que sonarían con «anterior» / «siguiente», teniendo en cuenta aleatorio y repetir
     * (null si no hay). Las usa el carrusel de carátulas para previsualizarlas.
     */
    val previousIndex: Int? = null,
    val previousTrackId: Long? = null,
    val nextIndex: Int? = null,
    val nextTrackId: Long? = null,
    /** Formato real que decodifica el reproductor (null hasta que se conoce). */
    val audioFormat: AudioFormatInfo? = null,
    val speed: Float = 1f,
    val pitch: Float = 1f,
)

/** Datos técnicos del audio que suena, tal como los lee el reproductor. */
data class AudioFormatInfo(
    val mimeType: String?,
    val sampleRateHz: Int?,
    val bitDepth: Int?,
    val bitrate: Int?,
)

enum class PlayTracksResult { SUCCESS, QUEUE_LIMIT_REACHED, NOT_CONNECTED, EMPTY }
