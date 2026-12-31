package com.ferlagod.musika.playback

import android.os.Bundle
import androidx.media3.session.SessionCommand

/** Comandos propios entre la UI (MediaController) y el servicio. */
object PlaybackCommands {
    private const val PREFIX = "com.ferlagod.musika.command."

    /** Args: [KEY_QUEUE_ID], [KEY_PLAY]. */
    val ACTIVATE_QUEUE = SessionCommand("${PREFIX}ACTIVATE_QUEUE", Bundle.EMPTY)

    /** Args: [KEY_TRACK_IDS], [KEY_START_INDEX]. Respuesta: [KEY_RESULT] con un `PlayTracksResult`. */
    val PLAY_IN_NEW_QUEUE = SessionCommand("${PREFIX}PLAY_IN_NEW_QUEUE", Bundle.EMPTY)

    /** Botones de Android Auto y la notificación: activar/desactivar aleatorio y alternar repetición. */
    val TOGGLE_SHUFFLE = SessionCommand("${PREFIX}TOGGLE_SHUFFLE", Bundle.EMPTY)
    val CYCLE_REPEAT = SessionCommand("${PREFIX}CYCLE_REPEAT", Bundle.EMPTY)

    /** Botón de la notificación y Android Auto: «Me gusta» de la pista actual. */
    val TOGGLE_FAVORITE = SessionCommand("${PREFIX}TOGGLE_FAVORITE", Bundle.EMPTY)

    /** «No me gusta»: quita la pista actual de la cola y borra su archivo. */
    val DISLIKE = SessionCommand("${PREFIX}DISLIKE", Bundle.EMPTY)

    /** Los puede usar cualquier app que controle la reproducción. */
    val PUBLIC = listOf(TOGGLE_SHUFFLE, CYCLE_REPEAT)

    /** Cambian datos del usuario o borran archivos: solo Musika, el sistema y Android Auto. */
    val RESTRICTED = listOf(ACTIVATE_QUEUE, PLAY_IN_NEW_QUEUE, TOGGLE_FAVORITE, DISLIKE)

    const val KEY_QUEUE_ID = "queue_id"
    const val KEY_PLAY = "play"
    const val KEY_TRACK_IDS = "track_ids"
    const val KEY_START_INDEX = "start_index"
    const val KEY_RESULT = "result"
}
