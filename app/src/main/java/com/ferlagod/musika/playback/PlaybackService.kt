package com.ferlagod.musika.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.ferlagod.musika.MainActivity
import com.ferlagod.musika.R
import com.ferlagod.musika.data.library.TrackDeleter
import com.ferlagod.musika.domain.model.DislikeAction
import com.ferlagod.musika.domain.playback.PlayTracksResult
import com.ferlagod.musika.domain.repository.FavoritesRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.first
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Servicio de reproducción en segundo plano. Expone una MediaLibrarySession: la usan la UI de la
 * app, la notificación multimedia, la pantalla de bloqueo, los auriculares y Android Auto.
 */
@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {

    @Inject lateinit var queueManager: QueuePlaybackManager
    @Inject lateinit var browseTree: LibraryBrowseTree
    @Inject lateinit var effects: AudioEffectsController
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var favorites: FavoritesRepository
    @Inject lateinit var deleter: TrackDeleter
    @Inject lateinit var sound: SoundController
    @Inject lateinit var widgets: com.ferlagod.musika.widget.WidgetUpdater

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaLibrarySession? = null
    private var crossfade: CrossfadeController? = null
    private var smoothPlayer: SmoothFadePlayer? = null
    private var likedIds: Set<Long> = emptySet()

    override fun onCreate() {
        super.onCreate()
        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(attributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        // Sesión de audio fija: la comparten el ecualizador y el reproductor del fundido
        val audioSessionId = getSystemService(android.media.AudioManager::class.java).generateAudioSessionId()
        player.audioSessionId = audioSessionId
        effects.attach(audioSessionId, scope)
        crossfade = CrossfadeController(this, player, attributes, audioSessionId, settings.transitions, scope)
            .also { it.start() }
        // Velocidad, tono, saltar silencios, ReplayGain y perfiles por salida de audio
        sound.attach(player, crossfade!!, scope)

        queueManager.attach(player, scope)
        widgets.attach(player, scope)

        // Notificación: icono propio en la barra de estado (y en la píldora/Now Bar de One UI) y un
        // canal con nombre legible en los ajustes del sistema
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelName(R.string.notification_channel_playback)
                .build()
                .also { it.setSmallIcon(R.drawable.ic_stat_musika) },
        )

        // Tocar la notificación (o la píldora de One UI) abre directamente el reproductor
        val openPlayer = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .setAction(MainActivity.ACTION_OPEN_PLAYER)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val cf = crossfade!!
        val sessionPlayer = SmoothFadePlayer(
            exo = player,
            scope = scope,
            isEnabled = { cf.smoothPlayPause },
            targetGain = { cf.trackGain },
            isCrossfading = { cf.isCrossfading },
        ).also { smoothPlayer = it }
        session = MediaLibrarySession.Builder(this, sessionPlayer, LibraryCallback())
            .setSessionActivity(openPlayer)
            .build()
            .also { it.setMediaButtonPreferences(modeButtons(player)) }
        // Los iconos de los botones reflejan el estado actual, venga el cambio de donde venga
        player.addListener(object : Player.Listener {
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = refreshModeButtons()
            override fun onRepeatModeChanged(repeatMode: Int) = refreshModeButtons()
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = refreshModeButtons()
        })
        scope.launch {
            favorites.observeLikedIds().collect { ids ->
                likedIds = ids
                refreshModeButtons()
            }
        }
    }

    private var lastButtons: List<CommandButton>? = null

    /** Solo publica si algo cambió: cada publicación reconstruye la notificación. */
    private fun refreshModeButtons() {
        val session = session ?: return
        val buttons = modeButtons(session.player)
        if (buttons == lastButtons) return
        lastButtons = buttons
        session.setMediaButtonPreferences(buttons)
    }

    private fun currentTrackId(player: Player): Long? =
        player.currentMediaItem?.mediaId?.let(MediaIds::trackIdOf)

    /**
     * Botones extra junto a anterior/reproducir/siguiente. La notificación y la pantalla de bloqueo
     * muestran los dos primeros («No me gusta» a la izquierda y «Me gusta» a la derecha, como
     * YouTube Music); Android Auto, también aleatorio y repetir.
     */
    private fun modeButtons(player: Player): List<CommandButton> = listOfNotNull(
        currentTrackId(player)?.let {
            CommandButton.Builder(CommandButton.ICON_THUMB_DOWN_UNFILLED)
                .setDisplayName(getString(R.string.action_dislike))
                .setSessionCommand(PlaybackCommands.DISLIKE)
                .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW)
                .build()
        },
        currentTrackId(player)?.let { id ->
            val liked = id in likedIds
            CommandButton.Builder(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                .setDisplayName(getString(if (liked) R.string.action_unlike else R.string.action_like))
                .setSessionCommand(PlaybackCommands.TOGGLE_FAVORITE)
                .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
                .build()
        },
        CommandButton.Builder(if (player.shuffleModeEnabled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
            .setDisplayName(getString(R.string.action_shuffle))
            .setSessionCommand(PlaybackCommands.TOGGLE_SHUFFLE)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build(),
        CommandButton.Builder(
            when (player.repeatMode) {
                Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE
                Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL
                else -> CommandButton.ICON_REPEAT_OFF
            },
        )
            .setDisplayName(getString(R.string.action_repeat))
            .setSessionCommand(PlaybackCommands.CYCLE_REPEAT)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build(),
    )

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        queueManager.savePositionDetached()
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        widgets.release()
        sound.release()
        smoothPlayer?.cancelFade()
        smoothPlayer = null
        crossfade?.release()
        crossfade = null
        effects.release()
        session?.run {
            queueManager.release()
            (player as? SmoothFadePlayer)?.wrappedPlayer?.release() ?: player.release()
            release()
        }
        session = null
        scope.cancel()
        super.onDestroy()
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .apply {
                    PlaybackCommands.PUBLIC.forEach { add(it) }
                    if (isAllowedToEdit(session, controller)) PlaybackCommands.RESTRICTED.forEach { add(it) }
                }
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(commands)
                .build()
        }

        /**
         * El servicio es público (Android Auto, relojes, asistentes...), pero borrar canciones o
         * cambiar colas y favoritas queda para Musika, el sistema (notificación, pantalla de bloqueo,
         * apps con acceso a notificaciones) y Android Auto.
         */
        private fun isAllowedToEdit(session: MediaSession, controller: MediaSession.ControllerInfo): Boolean =
            controller.uid == Process.myUid() ||
                controller.isTrusted ||
                session.isMediaNotificationController(controller) ||
                session.isAutomotiveController(controller) ||
                session.isAutoCompanionController(controller) ||
                // Antes de Android 9 el sistema no dice quién llama
                Build.VERSION.SDK_INT < Build.VERSION_CODES.P

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> = scope.future {
            when (customCommand.customAction) {
                PlaybackCommands.ACTIVATE_QUEUE.customAction -> {
                    val ok = queueManager.activate(
                        queueId = args.getLong(PlaybackCommands.KEY_QUEUE_ID),
                        play = args.getBoolean(PlaybackCommands.KEY_PLAY),
                    )
                    if (ok) SessionResult(SessionResult.RESULT_SUCCESS) else SessionResult(SessionError.ERROR_BAD_VALUE)
                }
                PlaybackCommands.PLAY_IN_NEW_QUEUE.customAction -> {
                    val result = queueManager.playInNewQueue(
                        trackIds = args.getLongArray(PlaybackCommands.KEY_TRACK_IDS)?.toList().orEmpty(),
                        startIndex = args.getInt(PlaybackCommands.KEY_START_INDEX),
                    )
                    SessionResult(
                        SessionResult.RESULT_SUCCESS,
                        Bundle().apply { putString(PlaybackCommands.KEY_RESULT, result.name) },
                    )
                }
                PlaybackCommands.TOGGLE_SHUFFLE.customAction -> {
                    session.player.shuffleModeEnabled = !session.player.shuffleModeEnabled
                    SessionResult(SessionResult.RESULT_SUCCESS)
                }
                PlaybackCommands.TOGGLE_FAVORITE.customAction -> {
                    // El botón se actualiza solo al cambiar la lista de favoritas
                    currentTrackId(session.player)?.let { favorites.toggle(it) }
                    SessionResult(SessionResult.RESULT_SUCCESS)
                }
                PlaybackCommands.DISLIKE.customAction -> {
                    val player = session.player
                    val id = currentTrackId(player)
                    if (id != null) {
                        // Primero fuera del reproductor (suelta el archivo y pasa a la siguiente),
                        // incluidas otras apariciones en la cola; después, a borrar
                        val mediaId = player.currentMediaItem?.mediaId
                        for (i in player.mediaItemCount - 1 downTo 0) {
                            if (player.getMediaItemAt(i).mediaId == mediaId) player.removeMediaItem(i)
                        }
                        if (id in likedIds) favorites.setLiked(listOf(id), false)
                        if (settings.settings.first().dislikeAction == DislikeAction.DELETE) {
                            deleter.dislike(id)
                        }
                    }
                    SessionResult(SessionResult.RESULT_SUCCESS)
                }
                PlaybackCommands.CYCLE_REPEAT.customAction -> {
                    session.player.repeatMode = when (session.player.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                    SessionResult(SessionResult.RESULT_SUCCESS)
                }
                else -> SessionResult(SessionError.ERROR_NOT_SUPPORTED)
            }
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            // «Reproducido recientemente» del sistema: solo la cola para reanudar
            if (params?.isRecent == true) {
                return Futures.immediateFuture(LibraryResult.ofItem(browseTree.recentRoot(), params))
            }
            val rootParams = LibraryParams.Builder()
                .setOffline(params?.isOffline ?: false)
                .setExtras(browseTree.rootExtras())
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(browseTree.root(), rootParams))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            LibraryResult.ofItemList(browseTree.children(parentId, page, pageSize), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
            browseTree.item(mediaId)?.let { LibraryResult.ofItem(it, null) }
                ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> = scope.future {
            val count = browseTree.search(query).size
            session.notifySearchResultChanged(browser, query, count, params)
            LibraryResult.ofVoid()
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            val all = browseTree.searchItems(query)
            val from = (page.toLong() * pageSize).coerceAtMost(all.size.toLong()).toInt()
            val items = if (pageSize <= 0) all else all.subList(from, minOf(all.size, from + pageSize))
            LibraryResult.ofItemList(items, params)
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = scope.future {
            browseTree.resolveForAdd(mediaItems).toMutableList()
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaItemsWithStartPosition> = scope.future {
            // Elegir una cola en Android Auto = activarla y reanudar donde se quedó
            val single = mediaItems.singleOrNull()
            val queueId = single?.mediaId?.let(MediaIds::queueIdOf)
            val searchQuery = single?.requestMetadata?.searchQuery
            if (single != null && single.mediaId.isEmpty() && searchQuery != null) {
                // Voz: «pon X en Musika». Sin texto, se reanuda la última cola.
                if (searchQuery.isBlank()) {
                    queueManager.resumptionItems()
                } else {
                    queueManager.onListReplaced()
                    browseTree.playFromSearch(searchQuery, single.requestMetadata.extras)
                        ?: MediaItemsWithStartPosition(emptyList(), 0, 0)
                }
            } else if (queueId != null) {
                queueManager.prepareActivation(queueId) ?: MediaItemsWithStartPosition(emptyList(), 0, 0)
            } else {
                queueManager.onListReplaced()
                browseTree.resolveForPlayback(mediaItems, startIndex, startPositionMs)
            }
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaItemsWithStartPosition> = scope.future {
            queueManager.resumptionItems()
        }
    }

    companion object {
        /** Para que la UI interprete la respuesta de [PlaybackCommands.PLAY_IN_NEW_QUEUE]. */
        fun parseResult(extras: Bundle): PlayTracksResult =
            extras.getString(PlaybackCommands.KEY_RESULT)
                ?.let { runCatching { PlayTracksResult.valueOf(it) }.getOrNull() }
                ?: PlayTracksResult.NOT_CONNECTED
    }
}
