package com.ferlagod.musika.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import com.ferlagod.musika.core.di.ApplicationScope
import com.ferlagod.musika.data.playback.LongTrackPositions
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.PlaybackQueue
import com.ferlagod.musika.domain.playback.PlayTracksResult
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.PlayHistoryRepository
import com.ferlagod.musika.domain.repository.QueueRepository
import com.ferlagod.musika.domain.usecase.QueueGaps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Mantiene sincronizados el reproductor y las colas de Room.
 *
 * - La cola activa es un espejo del reproductor: cualquier cambio en su lista (venga de la UI,
 *   de Android Auto o de la notificación) se persiste aquí, con un pequeño debounce.
 * - La pista y el milisegundo se guardan al pausar, al cambiar de pista, al buscar, cada 10 s
 *   reproduciendo y al destruirse el servicio.
 * - Cambiar de cola guarda primero el estado de la actual y luego carga la nueva donde se quedó.
 *
 * Todo se ejecuta en el hilo principal (el del reproductor); el [Mutex] serializa las operaciones
 * que intercalan accesos a Room.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class QueuePlaybackManager @Inject constructor(
    private val queues: QueueRepository,
    private val library: LibraryRepository,
    private val history: PlayHistoryRepository,
    private val longTrackPositions: LongTrackPositions,
    @ApplicationScope private val appScope: CoroutineScope,
) {
    private lateinit var player: ExoPlayer
    private lateinit var scope: CoroutineScope

    private val mutex = Mutex()
    private var loadedQueueId: Long? = null
    /**
     * La cola cargada tiene pistas guardadas pero ninguna se encontró (sin permiso o biblioteca
     * aún vacía). Mientras sea así no se sobrescribe: si se reproduce otra cosa va a una cola nueva.
     */
    private var loadedUnresolved = false
    /**
     * Pistas de la cola cargada que ahora no se encuentran (p. ej. tarjeta SD sin montar). No están
     * en el reproductor, pero se siguen guardando en su sitio y vuelven cuando aparecen.
     */
    private var gaps: QueueGaps? = null
    private var persistItemsJob: Job? = null
    private var tickerJob: Job? = null
    private val listenTracker = ListenTracker()
    /** Errores seguidos sin que nada llegue a sonar: evita saltar sin fin si todo falla (SD expulsada...). */
    private var consecutiveErrors = 0
    /**
     * Orden aleatorio guardado de la cola que se está cargando: se aplica en cuanto el reproductor
     * tiene esas pistas (a veces las carga Media3, p. ej. desde Android Auto).
     */
    private var pendingShuffle: PendingShuffle? = null

    private class PendingShuffle(val trackIds: List<Long>, val order: List<Int>)

    fun attach(player: ExoPlayer, scope: CoroutineScope) {
        this.player = player
        this.scope = scope
        // Aún vacío: a partir de aquí cada lista nueva empieza por la pista elegida
        player.setShuffleOrder(StartFirstShuffleOrder())
        player.addListener(listener)
        // La primera emisión restaura la cola activa al arrancar; las siguientes reflejan cambios
        // hechos fuera del servicio (p. ej. la UI borra la cola activa).
        scope.launch {
            // Con la biblioteca ya leída: si los ids han cambiado, la cola ya está enlazada de nuevo
            library.getAllTracks()
            queues.observeActiveQueueId().collect { id -> syncWithActiveQueue(id) }
        }
        // Cuando la biblioteca vuelve a estar disponible o cambian etiquetas, se sincroniza la cola
        scope.launch {
            library.observeAllTracks().collectLatest { tracks ->
                if (tracks.isNotEmpty()) {
                    retryUnresolved()
                    restoreReturned(tracks)
                    refreshMetadata(tracks)
                }
            }
        }
    }

    /**
     * Tras editar etiquetas o completar metadatos en lote, actualiza las pistas ya cargadas en el
     * reproductor sin interrumpir la reproducción ni saturar Binder/MediaSession con cientos de
     * llamadas individuales a `replaceMediaItem` (que provocaban ANR en colas grandes).
     */
    private suspend fun refreshMetadata(tracks: List<LocalTrack>) {
        val count = player.mediaItemCount
        if (count == 0) return
        val currentItems = List(count) { player.getMediaItemAt(it) }
        val diff = withContext(Dispatchers.Default) {
            val byId = tracks.associateBy { it.id }
            var firstChanged = -1
            var lastChanged = -1
            var changedCount = 0
            val updated = ArrayList<MediaItem>(count)
            for (i in 0 until count) {
                val old = currentItems[i]
                val track = MediaIds.trackIdOf(old.mediaId)?.let(byId::get)
                val fresh = track?.toMediaItem(old.mediaId)
                if (fresh != null && !fresh.mediaMetadata.sameTags(old.mediaMetadata)) {
                    if (firstChanged < 0) firstChanged = i
                    lastChanged = i
                    changedCount++
                    updated.add(fresh)
                } else {
                    updated.add(old)
                }
            }
            if (changedCount == 0) null else Triple(firstChanged, lastChanged, updated)
        } ?: return

        val (firstChanged, lastChanged, updated) = diff
        // Confirmar que la cola no cambió mientras calculábamos en segundo plano
        if (player.mediaItemCount != count) return
        if (firstChanged == lastChanged) {
            player.replaceMediaItem(firstChanged, updated[firstChanged])
        } else {
            // Una sola operación atómica de Timeline/MediaSession en lugar de cientos en bucle
            player.replaceMediaItems(firstChanged, lastChanged + 1, updated.subList(firstChanged, lastChanged + 1))
        }
    }

    private fun MediaMetadata.sameTags(o: MediaMetadata) =
        title == o.title && artist == o.artist && albumTitle == o.albumTitle &&
            albumArtist == o.albumArtist && genre == o.genre && trackNumber == o.trackNumber &&
            discNumber == o.discNumber && releaseYear == o.releaseYear &&
            // La URI lleva la fecha de modificación: si cambia, la carátula se editó
            artworkUri == o.artworkUri

    private suspend fun retryUnresolved() {
        val prepared = mutex.withLock {
            if (!loadedUnresolved) return
            val queue = loadedQueueId?.let { queues.getQueue(it) } ?: return
            resolve(queue).takeIf { it.mediaItems.isNotEmpty() }?.also { loadedUnresolved = false }
        } ?: return
        applyToPlayer(prepared)
    }

    /** Devuelve a la cola las pistas que faltaban y vuelven a estar, sin cortar lo que suena. */
    private suspend fun restoreReturned(tracks: List<LocalTrack>) = mutex.withLock {
        val g = gaps ?: return@withLock
        if (loadedUnresolved || player.mediaItemCount == 0) return@withLock
        val byId = tracks.associateBy { it.id }
        val back = g.missing.filterTo(HashSet()) { it in byId }
        if (back.isEmpty()) return@withLock
        // Solo las que han vuelto: insertando en orden, cada posición de la lista final ya es la buena
        val merged = QueueGaps(g.original.filter { it !in g.missing || it in back }, back).merge(playerTrackIds())
        val known = merged.positions.toHashSet()
        gaps = (g.missing - back).takeIf { it.isNotEmpty() }?.let { QueueGaps(g.original, it) }
        merged.ids.forEachIndexed { i, id ->
            if (i !in known) player.addMediaItem(i, byId.getValue(id).toMediaItem())
        }
    }

    /** La lista del reproductor se va a sustituir por otra: las que faltaban ya no pintan nada. */
    fun onListReplaced() {
        gaps = null
    }

    // ---------------------------------------------------------------- Operaciones públicas

    /** Cambia a [queueId] y aplica el resultado al reproductor. */
    suspend fun activate(queueId: Long, play: Boolean): Boolean {
        val prepared = prepareActivation(queueId) ?: return false
        applyToPlayer(prepared)
        if (play) player.play()
        return true
    }

    /**
     * Guarda la cola actual, marca [queueId] como activa y devuelve lo que hay que cargar. Lo usa
     * también `onSetMediaItems` cuando Android Auto elige una cola: allí es Media3 quien carga.
     */
    suspend fun prepareActivation(queueId: Long): MediaItemsWithStartPosition? = mutex.withLock {
        if (queueId == loadedQueueId) {
            // Media3 volverá a cargar estas mismas pistas: se conserva el orden aleatorio en curso
            if (player.shuffleModeEnabled) {
                pendingShuffle = PendingShuffle(playerTrackIds(), StartFirstShuffleOrder.playOrder(player.currentTimeline))
            }
            return@withLock currentAsStartPosition()
        }
        persistAllLocked()
        val queue = queues.getQueue(queueId) ?: return@withLock null
        loadedQueueId = queueId
        queues.setActiveQueue(queueId)
        player.repeatMode = queue.repeatMode.toPlayer()
        player.shuffleModeEnabled = queue.shuffleEnabled
        resolve(queue).also { loadedUnresolved = queue.trackIds.isNotEmpty() && it.mediaItems.isEmpty() }
    }

    suspend fun playInNewQueue(trackIds: List<Long>, startIndex: Int): PlayTracksResult {
        if (trackIds.isEmpty()) return PlayTracksResult.EMPTY
        val prepared = mutex.withLock {
            persistAllLocked()
            val id = queues.createQueue(trackIds = trackIds, startIndex = startIndex)
                ?: return PlayTracksResult.QUEUE_LIMIT_REACHED
            loadedQueueId = id
            loadedUnresolved = false
            queues.setActiveQueue(id)
            player.repeatMode = Player.REPEAT_MODE_OFF
            player.shuffleModeEnabled = false
            resolve(queues.getQueue(id) ?: return PlayTracksResult.EMPTY)
        }
        applyToPlayer(prepared)
        player.play()
        return PlayTracksResult.SUCCESS
    }

    /** Para la reanudación del sistema (Android 13+ tras reiniciar, botón de auriculares...). */
    suspend fun resumptionItems(): MediaItemsWithStartPosition {
        library.getAllTracks()
        val queue = queues.getActiveQueue()
        return queue?.let { resolve(it) } ?: MediaItemsWithStartPosition(emptyList(), 0, 0)
    }

    /** Guarda la posición sin depender del ciclo de vida del servicio (se llama al destruirlo). */
    fun savePositionDetached() {
        val qid = loadedQueueId ?: return
        if (player.mediaItemCount == 0) return
        val index = savedIndex()
        val pos = player.currentPosition
        val dur = player.duration
        val trackId = player.currentMediaItem?.mediaId?.let(MediaIds::trackIdOf)
        appScope.launch {
            queues.savePlaybackState(qid, index, pos)
            if (trackId != null && dur > 0) longTrackPositions.save(trackId, pos, dur)
        }
    }

    fun release() {
        listenTracker.onStop()
        savePositionDetached()
        player.removeListener(listener)
    }

    // ---------------------------------------------------------------- Internos

    private suspend fun syncWithActiveQueue(activeId: Long?) {
        val prepared = mutex.withLock {
            if (activeId == loadedQueueId) return
            if (activeId == null) {
                loadedQueueId = null
                loadedUnresolved = false
                gaps = null
                null
            } else {
                // La cola anterior puede haber sido borrada: replaceTracks no hace nada en ese caso
                persistAllLocked()
                val queue = queues.getQueue(activeId) ?: return
                loadedQueueId = activeId
                player.repeatMode = queue.repeatMode.toPlayer()
                player.shuffleModeEnabled = queue.shuffleEnabled
                // Activa pero vacía (se vació y se cerró la app antes de cambiar): a la anterior
                if (queue.isEmpty) fallBackFromEmptyQueueLocked()?.let { return@withLock it }
                resolve(queue).also { loadedUnresolved = queue.trackIds.isNotEmpty() && it.mediaItems.isEmpty() }
            }
        }
        if (prepared == null) {
            player.stop()
            player.clearMediaItems()
        } else {
            applyToPlayer(prepared)
        }
    }

    private fun applyToPlayer(p: MediaItemsWithStartPosition) {
        if (p.mediaItems.isEmpty()) {
            player.stop()
            player.clearMediaItems()
            return
        }
        player.setMediaItems(p.mediaItems, p.startIndex, p.startPositionMs)
        player.prepare()
    }

    /**
     * Convierte una cola guardada en elementos reproducibles. Las pistas que ya no existen se
     * descartan y el índice se recalcula para seguir apuntando a la misma canción.
     */
    private suspend fun resolve(queue: PlaybackQueue): MediaItemsWithStartPosition {
        val tracks = library.getTracksByIds(queue.trackIds)
        val existing = tracks.mapTo(HashSet()) { it.id }
        val keptBefore = queue.trackIds.take(queue.currentIndex).count { it in existing }
        val currentExists = queue.currentTrackId in existing
        val index = keptBefore.coerceAtMost((tracks.size - 1).coerceAtLeast(0))
        val position = if (currentExists) queue.positionMs else 0L
        gaps = QueueGaps.of(queue.trackIds, existing)
        pendingShuffle = savedShuffleOrder(queue, existing)?.let { PendingShuffle(tracks.map { it.id }, it) }
        return MediaItemsWithStartPosition(tracks.map { it.toMediaItem() }, index, position)
    }

    /**
     * El orden aleatorio guardado, adaptado a las pistas que siguen existiendo; null si la cola no
     * va en aleatorio o el orden no corresponde a su lista.
     */
    private fun savedShuffleOrder(queue: PlaybackQueue, existing: Set<Long>): List<Int>? {
        val order = queue.shuffleOrder ?: return null
        if (!queue.shuffleEnabled) return null
        val n = queue.trackIds.size
        if (order.size != n || order.any { it !in 0 until n } || order.toSet().size != n) return null
        var kept = 0
        val newIndex = IntArray(n) { i -> if (queue.trackIds[i] in existing) kept++ else -1 }
        return order.map { newIndex[it] }.filter { it >= 0 }
    }

    /** Aplica el orden aleatorio guardado si el reproductor ya tiene las pistas de esa cola. */
    private fun applyPendingShuffle() {
        val pending = pendingShuffle ?: return
        if (playerTrackIds() != pending.trackIds) return
        pendingShuffle = null
        if (player.shuffleModeEnabled && pending.order.size == player.mediaItemCount) {
            player.setShuffleOrder(StartFirstShuffleOrder(pending.order.toIntArray()))
        }
    }

    private fun currentAsStartPosition() = MediaItemsWithStartPosition(
        (0 until player.mediaItemCount).map { player.getMediaItemAt(it) },
        player.currentMediaItemIndex,
        player.currentPosition,
    )

    private fun playerTrackIds(): List<Long> =
        (0 until player.mediaItemCount).mapNotNull { MediaIds.trackIdOf(player.getMediaItemAt(it).mediaId) }

    /** Posición de la pista actual en la cola guardada, que incluye las que faltan. */
    private fun savedIndex(): Int {
        val index = player.currentMediaItemIndex
        return gaps?.merge(playerTrackIds())?.indexOf(index) ?: index
    }

    /** Guarda lista + posición de la cola cargada. Debe llamarse con el mutex tomado. */
    private suspend fun persistAllLocked() {
        persistItemsJob?.cancel()
        val ids = playerTrackIds()
        val qid = loadedQueueId
        if (qid != null && loadedUnresolved) {
            if (ids.isEmpty()) return
            // No se pisa la cola que no se pudo cargar: lo nuevo va a una cola propia
            val id = queues.createQueue(trackIds = ids, startIndex = player.currentMediaItemIndex) ?: return
            loadedQueueId = id
            loadedUnresolved = false
            gaps = null
            queues.setActiveQueue(id)
            return
        }
        if (qid == null) {
            // Se reprodujo algo sin ninguna cola (primera vez, o desde Android Auto): se crea una
            if (ids.isEmpty()) return
            val id = queues.createQueue(trackIds = ids, startIndex = player.currentMediaItemIndex) ?: return
            loadedQueueId = id
            queues.setActiveQueue(id)
            return
        }
        // Se guardan también las que ahora no se encuentran: si no, se perderían de la cola
        val full = (gaps ?: QueueGaps(ids, emptySet())).merge(ids)
        val order = if (player.shuffleModeEnabled) full.shuffleOrder(StartFirstShuffleOrder.playOrder(player.currentTimeline)) else null
        queues.replaceTracks(qid, full.ids, full.indexOf(player.currentMediaItemIndex), player.currentPosition)
        // Con aleatorio se guarda también el orden, para reanudar sin repetir ni saltarse canciones
        queues.saveShuffleOrder(qid, order)
    }

    private fun schedulePersistItems() {
        persistItemsJob?.cancel()
        persistItemsJob = scope.launch {
            delay(400)
            val fallback = mutex.withLock {
                // Desvincula este job antes de persistir: persistAllLocked() cancela
                // persistItemsJob y, si siguiera apuntando aquí, se cancelaría a sí mismo
                // y Room revertiría la transacción
                if (persistItemsJob == coroutineContext[Job]) persistItemsJob = null
                persistAllLocked()
                // Se quitó la última canción (p. ej. con «No me gusta»): vuelve la cola anterior
                if (player.mediaItemCount == 0 && !loadedUnresolved) fallBackFromEmptyQueueLocked() else null
            }
            // En la canción y el milisegundo donde se dejó; si estaba sonando, sigue sonando
            fallback?.let(::applyToPlayer)
        }
    }

    /**
     * La cola cargada se ha quedado vacía: se reactiva la usada más recientemente (la anterior)
     * y se eliminan las colas vacías, que no sirven para nada y ocupan hueco. Devuelve lo que hay
     * que cargar, o null si no queda ninguna otra cola con canciones. Con el mutex tomado.
     */
    private suspend fun fallBackFromEmptyQueueLocked(): MediaItemsWithStartPosition? {
        val all = queues.observeQueues().first()
        val previous = all.filter { !it.isEmpty && it.id != loadedQueueId }
            .maxByOrNull { it.updatedAtEpochMs } ?: return null
        loadedQueueId = previous.id
        // Primero se activa la anterior y después se borran las vacías: si se borrase antes la
        // activa, el repositorio activaría la primera cola un instante y se cargaría esa
        queues.setActiveQueue(previous.id)
        all.filter { it.isEmpty }.forEach { queues.deleteQueue(it.id) }
        player.repeatMode = previous.repeatMode.toPlayer()
        player.shuffleModeEnabled = previous.shuffleEnabled
        return resolve(previous).also { loadedUnresolved = it.mediaItems.isEmpty() }
    }

    /** [progress]: guardado periódico, que no obliga a releer las colas a quien las observa. */
    private fun savePosition(progress: Boolean = false) {
        val qid = loadedQueueId ?: return
        if (player.mediaItemCount == 0) return
        val index = savedIndex()
        val pos = player.currentPosition
        val dur = player.duration
        val trackId = player.currentMediaItem?.mediaId?.let(MediaIds::trackIdOf)
        scope.launch {
            if (progress) queues.saveProgress(qid, index, pos) else queues.savePlaybackState(qid, index, pos)
            if (trackId != null && dur > 0) longTrackPositions.save(trackId, pos, dur)
        }
    }

    private fun restoreLongTrackIfNeeded(item: MediaItem?) {
        val trackId = item?.mediaId?.let(MediaIds::trackIdOf) ?: return
        val duration = item.mediaMetadata.durationMs ?: player.duration
        if (!LongTrackPositions.isLongTrack(duration)) return
        if (player.currentPosition > 3_000L) return
        scope.launch {
            val saved = longTrackPositions.get(trackId) ?: return@launch
            if (player.currentMediaItem?.mediaId == item.mediaId && player.currentPosition <= 3_000L && saved in 1L until duration) {
                player.seekTo(saved)
            }
        }
    }

    private fun saveModes() {
        val qid = loadedQueueId ?: return
        val repeat = repeatModeFromPlayer(player.repeatMode)
        val shuffle = player.shuffleModeEnabled
        scope.launch { queues.setModes(qid, repeat, shuffle) }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                delay(10_000)
                savePosition(progress = true)
                listenTracker.checkThreshold()
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                applyPendingShuffle()
                schedulePersistItems()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            listenTracker.onTransition(mediaItem, byUser = reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
            savePosition()
            restoreLongTrackIfNeeded(mediaItem)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) consecutiveErrors = 0
            listenTracker.onIsPlayingChanged(isPlaying)
            if (isPlaying) {
                startTicker()
            } else {
                tickerJob?.cancel()
                savePosition()
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) savePosition()
        }

        override fun onRepeatModeChanged(repeatMode: Int) = saveModes()
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            saveModes()
            // Activado a mano: orden nuevo que empieza por la canción actual (el que tenía
            // ExoPlayer la dejaba en un punto cualquiera). Al cargar una cola no: ya trae el suyo.
            if (shuffleModeEnabled && !mutex.isLocked && player.mediaItemCount > 0) {
                player.setShuffleOrder(
                    StartFirstShuffleOrder(StartFirstShuffleOrder.startingWith(player.mediaItemCount, player.currentMediaItemIndex)),
                )
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // Archivo borrado o ilegible: se salta a la siguiente en vez de quedarse parado
            Log.w(TAG, "Error de reproducción en ${player.currentMediaItem?.mediaId}", error)
            consecutiveErrors++
            // Con «repetir todo» siempre hay siguiente: tras recorrer la cola entera fallando, se para
            if (consecutiveErrors < player.mediaItemCount.coerceAtMost(MAX_CONSECUTIVE_ERRORS) && player.hasNextMediaItem()) {
                // prepare() respeta si estaba sonando o en pausa: una cola recién restaurada con la
                // primera pista dañada no debe ponerse a sonar sola
                player.seekToNextMediaItem()
                player.prepare()
            }
        }
    }

    /**
     * Cuenta como escucha una reproducción de al menos la mitad de la pista (máximo 4 min),
     * el mismo criterio que usa Last.fm. Alimenta el historial de «más escuchados».
     */
    private inner class ListenTracker {
        private var trackId: Long? = null
        private var durationMs = 0L
        private var accumulatedMs = 0L
        private var playingSince: Long? = null
        private var recorded = false

        fun onIsPlayingChanged(isPlaying: Boolean) {
            if (trackId == null) reset(player.currentMediaItem)
            if (isPlaying) playingSince = SystemClock.elapsedRealtime() else flush()
        }

        fun onTransition(item: MediaItem?, byUser: Boolean) {
            flush()
            maybeRecord()
            if (byUser) maybeRecordSkip()
            reset(item)
            if (player.isPlaying) playingSince = SystemClock.elapsedRealtime()
        }

        fun checkThreshold() {
            flush()
            if (player.isPlaying) playingSince = SystemClock.elapsedRealtime()
            maybeRecord()
        }

        fun onStop() {
            flush()
            maybeRecord()
        }

        private fun flush() {
            playingSince?.let { accumulatedMs += SystemClock.elapsedRealtime() - it }
            playingSince = null
        }

        private fun maybeRecord() {
            val id = trackId ?: return
            if (recorded) return
            val duration = durationMs.takeIf { it > 0 } ?: player.duration.takeIf { it > 0 } ?: return
            val threshold = minOf(duration / 2, 4 * 60_000L)
            if (accumulatedMs >= threshold) {
                recorded = true
                val listened = accumulatedMs
                appScope.launch { history.recordPlay(id, listened) }
            }
        }

        /**
         * Pasar a otra canción a mano tras unos segundos y antes de medio minuto cuenta como salto.
         * Los primeros segundos no: pasar varias seguidas buscando una concreta no es rechazo.
         */
        private fun maybeRecordSkip() {
            val id = trackId ?: return
            if (recorded) return
            val duration = durationMs.takeIf { it > 0 } ?: return
            if (duration < MIN_SKIPPABLE_MS || accumulatedMs !in SKIP_MIN_MS until SKIP_MAX_MS) return
            val listened = accumulatedMs
            appScope.launch { history.recordSkip(id, listened) }
        }

        private fun reset(item: MediaItem?) {
            trackId = item?.mediaId?.let(MediaIds::trackIdOf)
            durationMs = item?.mediaMetadata?.durationMs ?: 0L
            accumulatedMs = 0L
            playingSince = null
            recorded = false
        }
    }

    private companion object {
        const val SKIP_MIN_MS = 3_000L
        const val SKIP_MAX_MS = 30_000L
        const val MIN_SKIPPABLE_MS = 60_000L
        const val TAG = "QueuePlaybackManager"
        const val MAX_CONSECUTIVE_ERRORS = 20
    }
}
