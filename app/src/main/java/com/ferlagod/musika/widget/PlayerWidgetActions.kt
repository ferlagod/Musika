package com.ferlagod.musika.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.repository.FavoritesRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun playback(): PlaybackController
    fun favorites(): FavoritesRepository
}

/** Botones de los widgets. Pasan por el mismo [PlaybackController] que la app. */
class PlayerWidgetAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val entry = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
        val playback = entry.playback()
        // Con la app cerrada, el servicio tarda un instante en arrancar y recuperar la cola activa
        withTimeoutOrNull(4_000) { playback.state.first { it.isConnected && it.queueSize > 0 } }
        when (parameters[COMMAND]) {
            TOGGLE -> playback.togglePlayPause()
            NEXT -> playback.skipToNext()
            PREVIOUS -> playback.skipToPrevious()
            LIKE -> playback.state.value.currentTrackId?.let { entry.favorites().toggle(it) }
        }
    }

    companion object {
        val COMMAND = ActionParameters.Key<String>("command")
        const val TOGGLE = "toggle"
        const val NEXT = "next"
        const val PREVIOUS = "previous"
        const val LIKE = "like"
    }
}
