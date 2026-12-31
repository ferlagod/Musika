package com.ferlagod.musika.core.di

import com.ferlagod.musika.data.remote.DeezerApi
import com.ferlagod.musika.BuildConfig
import com.ferlagod.musika.data.remote.ItunesApi
import com.ferlagod.musika.data.remote.LastFmApi
import com.ferlagod.musika.data.remote.ListenBrainzLabsApi
import com.ferlagod.musika.data.remote.MusicBrainzApi
import com.ferlagod.musika.data.remote.MusicBrainzRecordingsApi
import com.ferlagod.musika.data.remote.LrclibApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

/** Cliente para las APIs de metadatos, con un User-Agent propio (MusicBrainz lo exige). */
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class MetadataClient

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    /** Cliente base compartido (conexiones y caché de DNS); cada uso le añade su configuración. */
    @Provides @Singleton
    fun provideOkHttp(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    @Provides @Singleton @MetadataClient
    fun provideMetadataClient(base: OkHttpClient): OkHttpClient = base.newBuilder()
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", "Musika/${BuildConfig.VERSION_NAME} (Android music player)")
                    .header("Accept", "application/json")
                    .build(),
            )
        }
        .addInterceptor(com.ferlagod.musika.data.remote.MusicBrainzRateLimiter())
        .build()

    private fun retrofit(baseUrl: String, client: OkHttpClient, json: Json): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    @Provides @Singleton
    fun provideLastFm(@MetadataClient client: OkHttpClient, json: Json): LastFmApi =
        retrofit(LastFmApi.BASE_URL, client, json).create(LastFmApi::class.java)

    @Provides @Singleton
    fun provideMusicBrainz(@MetadataClient client: OkHttpClient, json: Json): MusicBrainzApi =
        retrofit(MusicBrainzApi.BASE_URL, client, json).create(MusicBrainzApi::class.java)

    @Provides @Singleton
    fun provideMusicBrainzRecordings(@MetadataClient client: OkHttpClient, json: Json): MusicBrainzRecordingsApi =
        retrofit(MusicBrainzApi.BASE_URL, client, json).create(MusicBrainzRecordingsApi::class.java)

    @Provides @Singleton
    fun provideLrclib(@MetadataClient client: OkHttpClient, json: Json): LrclibApi =
        retrofit(LrclibApi.BASE_URL, client, json).create(LrclibApi::class.java)

    @Provides @Singleton
    fun provideListenBrainzLabs(@MetadataClient client: OkHttpClient, json: Json): ListenBrainzLabsApi =
        retrofit(ListenBrainzLabsApi.BASE_URL, client, json).create(ListenBrainzLabsApi::class.java)

    /** Con esperas cortas: si Deezer no contesta, hay reserva (MusicBrainz y ListenBrainz). */
    @Provides @Singleton
    fun provideDeezer(@MetadataClient client: OkHttpClient, json: Json): DeezerApi =
        retrofit(DeezerApi.BASE_URL, client.newBuilder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build(), json)
            .create(DeezerApi::class.java)

    @Provides @Singleton
    fun provideItunes(base: OkHttpClient, json: Json): ItunesApi {
        val fastClient = base.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("Accept", "application/json")
                        .build(),
                )
            }
            .build()
        return retrofit(ItunesApi.BASE_URL, fastClient, json).create(ItunesApi::class.java)
    }
}

@Module
@InstallIn(SingletonComponent::class)
object WorkModule {
    @Provides @Singleton
    fun provideWorkManager(@dagger.hilt.android.qualifiers.ApplicationContext context: android.content.Context): androidx.work.WorkManager =
        androidx.work.WorkManager.getInstance(context)
}
