package com.ferlagod.musika

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import com.ferlagod.musika.data.download.DownloadRepairWorker
import com.ferlagod.musika.ui.artwork.TrackArtworkFetcher
import com.ferlagod.musika.ui.artwork.TrackArtworkKeyer
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * Inicializa Hilt, entrega a WorkManager la factoría de Hilt (los Workers `@HiltWorker` reciben
 * dependencias; el inicializador por defecto está desactivado en el manifest) y configura Coil
 * para leer las carátulas incrustadas en los archivos.
 */
@HiltAndroidApp
class MusikaApp : Application(), Configuration.Provider, SingletonImageLoader.Factory {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    override fun onCreate() {
        super.onCreate()
        DownloadRepairWorker.scheduleIfNeeded(this)
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(TrackArtworkKeyer())
                add(TrackArtworkFetcher.Factory(context))
            }
            .crossfade(true)
            .build()
}
