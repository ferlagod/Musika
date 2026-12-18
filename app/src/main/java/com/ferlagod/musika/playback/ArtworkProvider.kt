package com.ferlagod.musika.playback

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Size
import com.ferlagod.musika.BuildConfig
import com.ferlagod.musika.domain.model.LocalTrack
import java.io.File
import java.io.FileNotFoundException

/**
 * Sirve las carátulas incrustadas como JPEG pequeños: `content://<app>.artwork/track/<id>?v=<fecha>`.
 *
 * Android Auto (y la notificación/SystemUI) cargan la carátula a partir de la URI del MediaItem desde
 * otro proceso. Las URIs `albumart` de MediaStore fallan ahí (no tienen permiso de lectura de audio
 * y muchas pistas solo tienen la imagen incrustada), así que la extraemos aquí.
 *
 * Solo lectura y solo imágenes: no expone audio ni metadatos. El parámetro `v` (fecha de
 * modificación del archivo) cambia al editar las etiquetas, lo que invalida la caché.
 */
class ArtworkProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Solo lectura")
        val segments = uri.pathSegments
        if (segments.size != 2 || segments[0] != PATH_TRACK) throw FileNotFoundException(uri.toString())
        val id = segments[1].toLongOrNull() ?: throw FileNotFoundException(uri.toString())
        val version = uri.getQueryParameter(PARAM_VERSION)?.toLongOrNull() ?: 0L
        val file = cachedArtwork(id, version) ?: throw FileNotFoundException("Sin carátula: $id")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "image/jpeg"

    private fun cachedArtwork(id: Long, version: Long): File? {
        val context = context ?: return null
        val dir = File(context.cacheDir, CACHE_DIR).apply { mkdirs() }
        val file = File(dir, "${id}_$version.jpg")
        if (file.exists()) return file.takeIf { it.length() > 0 }
        // Marca de «sin carátula» para no reintentar en cada desplazamiento de la lista. Caduca: una
        // descarga recién publicada puede pedirse antes de que MediaStore lea su carátula
        val missing = File(dir, "${id}_$version.none")
        if (missing.exists()) {
            if (System.currentTimeMillis() - missing.lastModified() < MISSING_TTL_MS) return null
            missing.delete()
        }

        val trackUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
        // loadThumbnail toma el tamaño como orientación y puede devolver más: se ajusta aquí
        val bitmap = runCatching { loadBitmap(trackUri)?.let(::fit) }.getOrNull()
        if (bitmap == null) {
            missing.createNewFile()
            return null
        }
        // Nombre temporal único: dos peticiones simultáneas de la misma carátula no se pisan
        val tmp = File.createTempFile("art", ".tmp", dir)
        tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        if (!tmp.renameTo(file)) tmp.delete()
        trimCache(dir)
        return file
    }

    private fun loadBitmap(trackUri: Uri): Bitmap? {
        val resolver = context?.contentResolver ?: return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return resolver.loadThumbnail(trackUri, Size(SIZE_PX, SIZE_PX), null)
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, trackUri)
            val bytes = retriever.embeddedPicture ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= SIZE_PX) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        } finally {
            retriever.release()
        }
    }

    private fun fit(bitmap: Bitmap): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= SIZE_PX) return bitmap
        val scale = SIZE_PX.toFloat() / longest
        return Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
    }

    /** Deja como mucho [MAX_FILES] archivos, borrando los más antiguos. */
    private fun trimCache(dir: File) {
        val files = dir.listFiles() ?: return
        if (files.size <= MAX_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_FILES).forEach { it.delete() }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        const val AUTHORITY = "${BuildConfig.APPLICATION_ID}.artwork"
        private const val PATH_TRACK = "track"
        private const val PARAM_VERSION = "v"
        private const val CACHE_DIR = "auto_artwork"
        /** Tamaño suficiente para la cuadrícula y la pantalla de reproducción del coche, y rápido de cargar. */
        private const val SIZE_PX = 480
        private const val MAX_FILES = 600
        /** Tiempo que se recuerda que una pista no tiene carátula antes de volver a mirarlo. */
        private const val MISSING_TTL_MS = 10 * 60_000L

        fun uriFor(track: LocalTrack): Uri = Uri.Builder()
            .scheme("content")
            .authority(AUTHORITY)
            .appendPath(PATH_TRACK)
            .appendPath(track.id.toString())
            .appendQueryParameter(PARAM_VERSION, track.dateModifiedEpochSec.toString())
            .build()
    }
}
