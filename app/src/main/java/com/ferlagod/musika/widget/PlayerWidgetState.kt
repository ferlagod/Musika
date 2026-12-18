package com.ferlagod.musika.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState

/** Lo que muestran los widgets: la pista actual y el estado del reproductor. */
data class WidgetSnapshot(
    val hasTrack: Boolean,
    val title: String,
    val artist: String,
    val queueName: String?,
    val isPlaying: Boolean,
    val liked: Boolean,
    /** URI de [com.ferlagod.musika.playback.ArtworkProvider] (cambia al editar la carátula). */
    val artworkUri: String?,
)

/**
 * Sincronización de los widgets: el servicio publica cada cambio con [push]; los widgets lo leen de
 * su estado de Glance (persistente, así sobreviven a que el sistema cierre la app).
 */
object PlayerWidgetSync {
    private val HAS_TRACK = booleanPreferencesKey("has_track")
    private val TITLE = stringPreferencesKey("title")
    private val ARTIST = stringPreferencesKey("artist")
    private val QUEUE = stringPreferencesKey("queue")
    private val PLAYING = booleanPreferencesKey("playing")
    private val LIKED = booleanPreferencesKey("liked")
    private val ART = stringPreferencesKey("art")

    /**
     * Última instantánea del reproductor en este proceso, aunque no hubiera widgets: la usa un
     * widget recién añadido para mostrar ya la canción actual.
     */
    @Volatile var last: WidgetSnapshot? = null

    suspend fun push(context: Context, snapshot: WidgetSnapshot) {
        last = snapshot
        val manager = GlanceAppWidgetManager(context)
        listOf(CompactPlayerWidget(), ExpandedPlayerWidget()).forEach { widget ->
            manager.getGlanceIds(widget.javaClass).forEach { id ->
                updateAppWidgetState(context, id) { prefs -> prefs.write(snapshot) }
                widget.update(context, id)
            }
        }
    }

    /** ¿Hay algún widget en la pantalla de inicio? Sin ninguno no se hace trabajo. */
    suspend fun hasWidgets(context: Context): Boolean {
        val manager = GlanceAppWidgetManager(context)
        return manager.getGlanceIds(CompactPlayerWidget::class.java).isNotEmpty() ||
            manager.getGlanceIds(ExpandedPlayerWidget::class.java).isNotEmpty()
    }

    private fun MutablePreferences.write(s: WidgetSnapshot): MutablePreferences = apply {
        this[HAS_TRACK] = s.hasTrack
        this[TITLE] = s.title
        this[ARTIST] = s.artist
        if (s.queueName == null) remove(QUEUE) else this[QUEUE] = s.queueName
        this[PLAYING] = s.isPlaying
        this[LIKED] = s.liked
        if (s.artworkUri == null) remove(ART) else this[ART] = s.artworkUri
    }

    fun read(prefs: Preferences): WidgetSnapshot? {
        if (prefs[HAS_TRACK] == null) return last
        return WidgetSnapshot(
            hasTrack = prefs[HAS_TRACK] ?: false,
            title = prefs[TITLE].orEmpty(),
            artist = prefs[ARTIST].orEmpty(),
            queueName = prefs[QUEUE],
            isPlaying = prefs[PLAYING] ?: false,
            liked = prefs[LIKED] ?: false,
            artworkUri = prefs[ART],
        )
    }

    /** Carátula reducida a [sizePx] (los widgets viajan en un Binder con límite de tamaño). */
    fun loadArtwork(context: Context, uri: String?, sizePx: Int): Bitmap? {
        uri ?: return null
        return runCatching {
            val resolver = context.contentResolver
            val parsed = Uri.parse(uri)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= sizePx) sample *= 2
            resolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        }.getOrNull()
    }
}
