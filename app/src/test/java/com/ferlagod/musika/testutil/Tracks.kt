package com.ferlagod.musika.testutil

import com.ferlagod.musika.domain.model.LocalTrack

/** Pista de prueba con valores por defecto razonables. */
fun testTrack(
    id: Long,
    title: String = "T$id",
    artist: String = "Artista",
    album: String = "Disco",
    year: Int? = null,
    durationMs: Long = 180_000,
    path: String = "Music/",
    volume: String = "external_primary",
    displayName: String = "$title.mp3",
    added: Long = 0,
    modified: Long = 0,
    trackNo: Int? = null,
    genre: String? = null,
) = LocalTrack(
    id = id, contentUri = "content://x/$id", title = title, artist = artist, album = album,
    albumArtist = null, albumId = 1, artistId = artist.hashCode().toLong(), genre = genre,
    trackNumber = trackNo, discNumber = null, year = year, durationMs = durationMs, sizeBytes = 1,
    mimeType = "audio/mpeg", displayName = displayName, relativePath = path, volumeName = volume,
    dateAddedEpochSec = added, dateModifiedEpochSec = modified,
)
