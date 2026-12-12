package com.ferlagod.musika.ui.artwork

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Size
import androidx.core.net.toUri
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.size.pxOrElse
import java.io.FileNotFoundException

/** Petición de carátula: la imagen incrustada en el archivo de audio [trackUri]. */
data class TrackArtwork(val trackUri: String)

/**
 * Carga la carátula incrustada. En Android 10+ usa `ContentResolver.loadThumbnail` (MediaStore la
 * extrae y la cachea); antes, `MediaMetadataRetriever`. Sin carátula, falla y Coil pinta el
 * marcador de posición.
 */
class TrackArtworkFetcher(
    private val data: TrackArtwork,
    private val options: Options,
    private val context: Context,
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val target = maxOf(options.size.width.pxOrElse { DEFAULT_SIZE }, options.size.height.pxOrElse { DEFAULT_SIZE })
            .coerceIn(64, 1024)
        val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.loadThumbnail(data.trackUri.toUri(), Size(target, target), null)
        } else {
            legacyEmbedded(target)
        } ?: throw FileNotFoundException("Sin carátula: ${data.trackUri}")
        return ImageFetchResult(bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }

    private fun legacyEmbedded(target: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, data.trackUri.toUri())
            val bytes = retriever.embeddedPicture ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= target) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        } finally {
            retriever.release()
        }
    }

    class Factory(private val context: Context) : Fetcher.Factory<TrackArtwork> {
        override fun create(data: TrackArtwork, options: Options, imageLoader: ImageLoader): Fetcher =
            TrackArtworkFetcher(data, options, context)
    }

    private companion object {
        const val DEFAULT_SIZE = 512
    }
}

class TrackArtworkKeyer : Keyer<TrackArtwork> {
    override fun key(data: TrackArtwork, options: Options): String = "art:${data.trackUri}"
}

/** Olvida las carátulas en memoria de estas pistas (tras cambiarlas en el editor de etiquetas). */
fun invalidateArtwork(context: android.content.Context, trackUris: Collection<String>) {
    val cache = coil3.SingletonImageLoader.get(context).memoryCache ?: return
    val keys = trackUris.mapTo(HashSet()) { "art:$it" }
    cache.keys.filter { it.key in keys }.forEach { cache.remove(it) }
}
