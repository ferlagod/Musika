package com.ferlagod.musika.core.di

import android.content.Context
import androidx.room.Room
import com.ferlagod.musika.data.local.db.MusikaDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): MusikaDatabase =
        Room.databaseBuilder(context, MusikaDatabase::class.java, MusikaDatabase.NAME)
            .addMigrations(*com.ferlagod.musika.data.local.db.Migrations.ALL)
            .build()

    @Provides fun provideQueueDao(db: MusikaDatabase) = db.queueDao()
    @Provides fun providePlayEventDao(db: MusikaDatabase) = db.playEventDao()
    @Provides fun provideDiscoveredItemDao(db: MusikaDatabase) = db.discoveredItemDao()
    @Provides fun provideDownloadTaskDao(db: MusikaDatabase) = db.downloadTaskDao()
    @Provides fun provideEqProfileDao(db: MusikaDatabase) = db.eqProfileDao()
    @Provides fun provideArtistImageDao(db: MusikaDatabase) = db.artistImageDao()
    @Provides fun provideLikedTrackDao(db: MusikaDatabase) = db.likedTrackDao()
    @Provides fun providePlaylistDao(db: MusikaDatabase) = db.playlistDao()
    @Provides fun provideSmartPlaylistDao(db: MusikaDatabase) = db.smartPlaylistDao()
    @Provides fun provideLyricsCacheDao(db: MusikaDatabase) = db.lyricsCacheDao()
    @Provides fun provideDiscoverFeedbackDao(db: MusikaDatabase) = db.discoverFeedbackDao()
    @Provides fun provideSkipEventDao(db: MusikaDatabase) = db.skipEventDao()
    @Provides fun provideDiscoverImpressionDao(db: MusikaDatabase) = db.discoverImpressionDao()
}
