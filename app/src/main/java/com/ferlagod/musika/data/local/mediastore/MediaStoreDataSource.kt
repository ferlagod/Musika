package com.ferlagod.musika.data.local.mediastore

import com.ferlagod.musika.R
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import com.ferlagod.musika.domain.model.LocalTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lee las pistas de música de MediaStore. Sin permiso de lectura devuelve una lista vacía en lugar
 * de fallar: la UI pide el permiso y luego llama a `LibraryRepository.refresh()`.
 */
@Singleton
class MediaStoreDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val resolver: ContentResolver get() = context.contentResolver

    private val collection: Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

    /** Emite cada vez que cambia algo en el audio de MediaStore. */
    fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(collection, true, observer)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }

    fun queryTracks(onlyMusicFolder: Boolean = true): List<LocalTrack> = try {
        val genresById = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) queryLegacyGenres() else emptyMap()
        resolver.query(collection, projection(), selection(onlyMusicFolder), null, SORT)?.use { c ->
            readTracks(c, genresById, onlyMusicFolder)
        } ?: emptyList()
    } catch (e: SecurityException) {
        Log.w(TAG, "Sin permiso para leer MediaStore", e)
        emptyList()
    }

    /**
     * Con [onlyMusicFolder] activo, solo música de la carpeta `Music/` de cada volumen (evita
     * audios de WhatsApp, grabaciones, tonos...). Si el usuario lo desactiva, lee todas las
     * carpetas de audio y puede ocultar las que quiera desde Carpetas excluidas.
     */
    private fun selection(onlyMusicFolder: Boolean): String =
        if (onlyMusicFolder && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "$SELECTION AND ${MediaStore.Audio.Media.RELATIVE_PATH} LIKE '$MUSIC_DIR/%'"
        } else {
            SELECTION
        }

    private fun isInMusicFolder(relPath: String): Boolean = relPath.startsWith("$MUSIC_DIR/", ignoreCase = true)

    private fun projection(): Array<String> = buildList {
        add(MediaStore.Audio.Media._ID)
        add(MediaStore.Audio.Media.TITLE)
        add(MediaStore.Audio.Media.ARTIST)
        add(MediaStore.Audio.Media.ALBUM)
        add(COLUMN_ALBUM_ARTIST)
        add(MediaStore.Audio.Media.ALBUM_ID)
        add(MediaStore.Audio.Media.ARTIST_ID)
        add(MediaStore.Audio.Media.TRACK)
        add(MediaStore.Audio.Media.YEAR)
        add(MediaStore.Audio.Media.DURATION)
        add(MediaStore.Audio.Media.SIZE)
        add(MediaStore.Audio.Media.MIME_TYPE)
        add(MediaStore.Audio.Media.DISPLAY_NAME)
        add(MediaStore.Audio.Media.DATE_ADDED)
        add(MediaStore.Audio.Media.DATE_MODIFIED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(MediaStore.Audio.Media.RELATIVE_PATH)
            add(MediaStore.Audio.Media.VOLUME_NAME)
        } else {
            @Suppress("DEPRECATION")
            add(MediaStore.Audio.Media.DATA)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            add(MediaStore.Audio.Media.GENRE)
            add(MediaStore.Audio.Media.DISC_NUMBER)
        }
    }.toTypedArray()

    private fun readTracks(c: Cursor, legacyGenres: Map<Long, String>, onlyMusicFolder: Boolean): List<LocalTrack> {
        val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val iTitle = c.getColumnIndex(MediaStore.Audio.Media.TITLE)
        val iArtist = c.getColumnIndex(MediaStore.Audio.Media.ARTIST)
        val iAlbum = c.getColumnIndex(MediaStore.Audio.Media.ALBUM)
        val iAlbumArtist = c.getColumnIndex(COLUMN_ALBUM_ARTIST)
        val iAlbumId = c.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
        val iArtistId = c.getColumnIndex(MediaStore.Audio.Media.ARTIST_ID)
        val iTrack = c.getColumnIndex(MediaStore.Audio.Media.TRACK)
        val iYear = c.getColumnIndex(MediaStore.Audio.Media.YEAR)
        val iDuration = c.getColumnIndex(MediaStore.Audio.Media.DURATION)
        val iSize = c.getColumnIndex(MediaStore.Audio.Media.SIZE)
        val iMime = c.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
        val iName = c.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
        val iAdded = c.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
        val iModified = c.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
        val iRelPath = c.getColumnIndex("relative_path")
        val iVolume = c.getColumnIndex("volume_name")
        val iData = c.getColumnIndex("_data")
        val iGenre = c.getColumnIndex("genre")
        val iDisc = c.getColumnIndex("disc_number")

        val unknownArtist = context.getString(R.string.unknown_artist)
        val unknownAlbum = context.getString(R.string.unknown_album)
        val tracks = ArrayList<LocalTrack>(c.count)
        while (c.moveToNext()) {
            val id = c.getLong(iId)
            val displayName = c.str(iName) ?: continue
            val (volume, relPath) = if (iRelPath >= 0) {
                (c.str(iVolume) ?: MediaStore.VOLUME_EXTERNAL_PRIMARY) to (c.str(iRelPath) ?: "")
            } else {
                MediaPaths.fromAbsolutePath(c.str(iData).orEmpty())
            }
            if (onlyMusicFolder && !isInMusicFolder(relPath)) continue
            // TRACK codifica disco*1000 + pista en muchos dispositivos
            val rawTrack = c.intOrNull(iTrack)
            val discFromTrack = rawTrack?.takeIf { it >= 1000 }?.div(1000)
            val trackNumber = rawTrack?.rem(1000)?.takeIf { it > 0 }
            val disc = c.str(iDisc)?.substringBefore('/')?.trim()?.toIntOrNull() ?: discFromTrack

            tracks += LocalTrack(
                id = id,
                contentUri = ContentUris.withAppendedId(collection, id).toString(),
                title = c.str(iTitle)?.takeIf { it.isNotBlank() } ?: displayName.substringBeforeLast('.'),
                artist = c.str(iArtist).cleanTag() ?: unknownArtist,
                album = c.str(iAlbum).cleanTag() ?: unknownAlbum,
                albumArtist = c.str(iAlbumArtist).cleanTag(),
                albumId = c.longOrNull(iAlbumId) ?: 0L,
                artistId = c.longOrNull(iArtistId) ?: 0L,
                genre = (c.str(iGenre) ?: legacyGenres[id]).cleanTag(),
                trackNumber = trackNumber,
                discNumber = disc?.takeIf { it > 0 },
                year = c.intOrNull(iYear)?.takeIf { it > 0 },
                durationMs = c.longOrNull(iDuration) ?: 0L,
                sizeBytes = c.longOrNull(iSize) ?: 0L,
                mimeType = c.str(iMime) ?: "audio/*",
                displayName = displayName,
                relativePath = relPath,
                volumeName = volume,
                dateAddedEpochSec = c.longOrNull(iAdded) ?: 0L,
                dateModifiedEpochSec = c.longOrNull(iModified) ?: 0L,
            )
        }
        return tracks
    }

    /** Android 8-10 no expone GENRE en la tabla de audio: se cruza con la tabla de géneros. */
    @Suppress("DEPRECATION")
    private fun queryLegacyGenres(): Map<Long, String> {
        val result = HashMap<Long, String>()
        resolver.query(
            MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME),
            null, null, null,
        )?.use { g ->
            while (g.moveToNext()) {
                val genreId = g.getLong(0)
                val name = g.getString(1) ?: continue
                resolver.query(
                    MediaStore.Audio.Genres.Members.getContentUri("external", genreId),
                    arrayOf(MediaStore.Audio.Genres.Members.AUDIO_ID),
                    null, null, null,
                )?.use { m -> while (m.moveToNext()) result.putIfAbsent(m.getLong(0), name) }
            }
        }
        return result
    }

    private fun Cursor.str(i: Int): String? = if (i >= 0 && !isNull(i)) getString(i) else null
    private fun Cursor.intOrNull(i: Int): Int? = if (i >= 0 && !isNull(i)) getInt(i) else null
    private fun Cursor.longOrNull(i: Int): Long? = if (i >= 0 && !isNull(i)) getLong(i) else null
    private fun String?.cleanTag(): String? = this?.trim()?.takeIf { it.isNotEmpty() && it != "<unknown>" }

    companion object {
        private const val TAG = "MediaStoreDataSource"
        private const val COLUMN_ALBUM_ARTIST = "album_artist"
        private const val SELECTION = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        /** Carpeta de música de cada volumen (`Environment.DIRECTORY_MUSIC`). */
        private const val MUSIC_DIR = "Music"
        private const val SORT = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
    }
}

/** Conversión de rutas absolutas (Android 8-9) al par volumen + ruta relativa de Android 10+. */
object MediaPaths {
    private val primaryPrefixes = listOf("/storage/emulated/0/", "/sdcard/")
    private val secondary = Regex("^/storage/([^/]+)/(.*)$")

    fun fromAbsolutePath(path: String): Pair<String, String> {
        val dir = path.substringBeforeLast('/', "") + "/"
        primaryPrefixes.firstOrNull { dir.startsWith(it) }?.let {
            return "external_primary" to dir.removePrefix(it)
        }
        secondary.find(dir)?.let { m ->
            return m.groupValues[1].lowercase() to m.groupValues[2]
        }
        return "external_primary" to dir.trimStart('/')
    }
}
