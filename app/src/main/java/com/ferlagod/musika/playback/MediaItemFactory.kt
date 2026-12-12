package com.ferlagod.musika.playback

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.RepeatMode

/**
 * Elemento reproducible con URI y metadatos completos. La carátula la sirve [ArtworkProvider] para
 * que Android Auto y la notificación puedan leerla. [extras] sirve para agruparla en Android Auto.
 */
fun LocalTrack.toMediaItem(mediaId: String = MediaIds.track(id), extras: Bundle? = null): MediaItem =
    MediaItem.Builder()
        .setMediaId(mediaId)
        .setUri(contentUri.toUri())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setAlbumArtist(albumArtist)
                .setGenre(genre)
                .setTrackNumber(trackNumber)
                .setDiscNumber(discNumber)
                .setReleaseYear(year)
                .setDurationMs(durationMs.takeIf { it > 0 })
                .setArtworkUri(ArtworkProvider.uriFor(this))
                .setExtras(extras)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build(),
        )
        .build()

/** Carpeta navegable (o elemento reproducible sin URI, como una cola) del árbol de Android Auto. */
fun browsableItem(
    mediaId: String,
    title: String,
    subtitle: String? = null,
    mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
    artworkUri: String? = null,
    playable: Boolean = false,
    browsable: Boolean = true,
    extras: Bundle? = null,
): MediaItem = MediaItem.Builder()
    .setMediaId(mediaId)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setArtworkUri(artworkUri?.toUri())
            .setIsBrowsable(browsable)
            .setIsPlayable(playable)
            .setMediaType(mediaType)
            .setExtras(extras)
            .build(),
    )
    .build()

/** Elemento «ligero» que envía la UI: el servicio lo completa en `onSetMediaItems`/`onAddMediaItems`. */
fun trackRequest(trackId: Long): MediaItem = MediaItem.Builder().setMediaId(MediaIds.track(trackId)).build()

fun RepeatMode.toPlayer(): Int = when (this) {
    RepeatMode.OFF -> Player.REPEAT_MODE_OFF
    RepeatMode.ONE -> Player.REPEAT_MODE_ONE
    RepeatMode.ALL -> Player.REPEAT_MODE_ALL
}

fun repeatModeFromPlayer(mode: Int): RepeatMode = when (mode) {
    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
    else -> RepeatMode.OFF
}
