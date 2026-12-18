package com.ferlagod.musika.widget

import android.util.Log
import kotlinx.coroutines.CancellationException
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import com.ferlagod.musika.core.di.ApplicationScope
import com.ferlagod.musika.domain.repository.FavoritesRepository
import com.ferlagod.musika.domain.repository.QueueRepository
import com.ferlagod.musika.playback.MediaIds
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Mantiene los widgets al día desde el servicio de reproducción: pista, carátula, cola activa,
 * reproducción/pausa y «Me gusta». Solo publica cuando algo visible cambia, y nada si no hay widgets.
 */
@OptIn(UnstableApi::class)
@Singleton
class WidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val queues: QueueRepository,
    private val favorites: FavoritesRepository,
    @ApplicationScope private val appScope: CoroutineScope,
) {
    private var player: Player? = null
    private var job: Job? = null
    private val ticks = MutableStateFlow(0)

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_MEDIA_METADATA_CHANGED, Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_TIMELINE_CHANGED,
                )
            ) ticks.value++
        }
    }

    fun attach(player: Player, scope: CoroutineScope) {
        this.player = player
        player.addListener(listener)
        val queueName = combine(queues.observeQueues(), queues.observeActiveQueueId()) { list, id -> list.firstOrNull { it.id == id }?.name }
        job = scope.launch {
            combine(ticks, favorites.observeLikedIds(), queueName) { _, liked, queue -> snapshot(player, liked, queue) }
                .distinctUntilChanged()
                .collectLatest { snapshot ->
                    delay(DEBOUNCE_MS) // ráfagas de eventos al cambiar de pista: una sola publicación
                    // Un fallo al pintar los widgets nunca debe tumbar el servicio (ni la música)
                    try {
                        withContext(Dispatchers.Default) {
                            if (PlayerWidgetSync.hasWidgets(context)) {
                                PlayerWidgetSync.push(context, snapshot)
                            } else {
                                // Sin widgets se guarda igual: uno recién colocado muestra ya la canción actual
                                PlayerWidgetSync.last = snapshot
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("WidgetUpdater", "No se pudieron actualizar los widgets", e)
                    }
                }
        }
    }

    /** Al cerrarse el servicio, los widgets pasan a «pausa» (siguen mostrando la última pista). */
    fun release() {
        job?.cancel()
        player?.removeListener(listener)
        player = null
        val last = PlayerWidgetSync.last ?: return
        appScope.launch(Dispatchers.Default) {
            runCatching { if (PlayerWidgetSync.hasWidgets(context)) PlayerWidgetSync.push(context, last.copy(isPlaying = false)) }
        }
    }

    private fun snapshot(p: Player, liked: Set<Long>, queueName: String?): WidgetSnapshot {
        val item = p.currentMediaItem
        val meta = p.mediaMetadata
        val trackId = item?.mediaId?.let(MediaIds::trackIdOf)
        return WidgetSnapshot(
            hasTrack = item != null,
            title = meta.title?.toString().orEmpty(),
            artist = meta.artist?.toString().orEmpty(),
            queueName = queueName,
            isPlaying = item != null && !Util.shouldShowPlayButton(p),
            liked = trackId != null && trackId in liked,
            artworkUri = meta.artworkUri?.toString(),
        )
    }

    private companion object {
        const val DEBOUNCE_MS = 150L
    }
}
