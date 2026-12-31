package com.ferlagod.musika.core.di

import com.ferlagod.musika.data.repository.EqProfileRepositoryImpl
import com.ferlagod.musika.data.repository.FavoritesRepositoryImpl
import com.ferlagod.musika.data.repository.PlaylistRepositoryImpl
import com.ferlagod.musika.data.repository.LibraryRepositoryImpl
import com.ferlagod.musika.data.repository.TagRepositoryImpl
import com.ferlagod.musika.data.repository.LyricsRepositoryImpl
import com.ferlagod.musika.data.repository.SettingsRepositoryImpl
import com.ferlagod.musika.data.repository.DiscoverRepositoryImpl
import com.ferlagod.musika.data.repository.DownloadRepositoryImpl
import com.ferlagod.musika.data.repository.PlayHistoryRepositoryImpl
import com.ferlagod.musika.data.repository.QueueRepositoryImpl
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.repository.EqProfileRepository
import com.ferlagod.musika.domain.repository.FavoritesRepository
import com.ferlagod.musika.domain.repository.PlaylistRepository
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.TagRepository
import com.ferlagod.musika.domain.repository.LyricsRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import com.ferlagod.musika.domain.repository.DiscoverRepository
import com.ferlagod.musika.domain.repository.DownloadRepository
import com.ferlagod.musika.domain.repository.PlayHistoryRepository
import com.ferlagod.musika.domain.repository.QueueRepository
import com.ferlagod.musika.playback.MediaControllerPlaybackController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun bindLibraryRepository(impl: LibraryRepositoryImpl): LibraryRepository
    @Binds abstract fun bindSmartPlaylistRepository(impl: com.ferlagod.musika.data.repository.SmartPlaylistRepositoryImpl): com.ferlagod.musika.domain.repository.SmartPlaylistRepository
    @Binds abstract fun bindQueueRepository(impl: QueueRepositoryImpl): QueueRepository
    @Binds abstract fun bindPlayHistoryRepository(impl: PlayHistoryRepositoryImpl): PlayHistoryRepository
    @Binds abstract fun bindLyricsRepository(impl: LyricsRepositoryImpl): LyricsRepository
    @Binds abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository
    @Binds abstract fun bindTagRepository(impl: TagRepositoryImpl): TagRepository
    @Binds abstract fun bindEqProfileRepository(impl: EqProfileRepositoryImpl): EqProfileRepository
    @Binds abstract fun bindDiscoverRepository(impl: DiscoverRepositoryImpl): DiscoverRepository
    @Binds abstract fun bindDownloadRepository(impl: DownloadRepositoryImpl): DownloadRepository
    @Binds abstract fun bindFavoritesRepository(impl: FavoritesRepositoryImpl): FavoritesRepository
    @Binds abstract fun bindPlaylistRepository(impl: PlaylistRepositoryImpl): PlaylistRepository
    @Binds abstract fun bindBackupRepository(impl: com.ferlagod.musika.data.repository.BackupRepositoryImpl): com.ferlagod.musika.domain.repository.BackupRepository
    @Binds abstract fun bindMetadataRepository(impl: com.ferlagod.musika.data.repository.MetadataLookupRepository): com.ferlagod.musika.domain.repository.MetadataRepository
    @Binds abstract fun bindPlaybackController(impl: MediaControllerPlaybackController): PlaybackController
}
