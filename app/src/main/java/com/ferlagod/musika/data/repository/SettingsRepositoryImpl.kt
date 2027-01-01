package com.ferlagod.musika.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.ferlagod.musika.domain.model.AlbumSort
import com.ferlagod.musika.domain.model.ArtistSort
import com.ferlagod.musika.domain.model.FolderSort
import com.ferlagod.musika.domain.model.LibraryFilter
import com.ferlagod.musika.domain.model.LibrarySortSettings
import com.ferlagod.musika.domain.model.TrackSort
import com.ferlagod.musika.domain.usecase.RecentSearches
import com.ferlagod.musika.domain.model.AppSettings
import com.ferlagod.musika.domain.model.DislikeAction
import com.ferlagod.musika.domain.model.EqualizerSettings
import com.ferlagod.musika.domain.model.ThemeMode
import com.ferlagod.musika.domain.model.TransitionSettings
import com.ferlagod.musika.domain.model.ReplayGainMode
import com.ferlagod.musika.domain.model.SoundSettings
import androidx.datastore.preferences.core.floatPreferencesKey
import com.ferlagod.musika.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    override val settings: Flow<AppSettings> = dataStore.data.map { p ->
        AppSettings(
            themeMode = p[THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            dynamicColor = p[DYNAMIC] ?: false,
            pureBlack = p[PURE_BLACK] ?: false,
            artworkAccent = p[ARTWORK_ACCENT] ?: false,
            lyricsTreeUri = p[LYRICS_TREE],
            lastFmApiKey = p[LASTFM_KEY],
            downloadNoticeAccepted = p[DOWNLOAD_NOTICE] ?: false,
            swipeToQueue = p[SWIPE_TO_QUEUE] ?: true,
            minTrackDurationSec = p[MIN_DURATION_SEC] ?: 0,
            excludedFolders = p[EXCLUDED_FOLDERS].orEmpty(),
            sort = p.toSort(),
            dislikeAction = enumOr(p[DISLIKE_ACTION], DislikeAction.DELETE),
            onlyMusicFolder = p[ONLY_MUSIC_FOLDER] ?: true,
            onlineArtistPhotos = p[ONLINE_ARTIST_PHOTOS] ?: true,
        )
    }.distinctUntilChanged()

    override val libraryFilter: Flow<LibraryFilter> = settings.map { it.libraryFilter }.distinctUntilChanged()

    override suspend fun setSwipeToQueue(enabled: Boolean) {
        dataStore.edit { it[SWIPE_TO_QUEUE] = enabled }
    }

    override suspend fun setDislikeAction(action: DislikeAction) {
        dataStore.edit { it[DISLIKE_ACTION] = action.name }
    }

    override suspend fun setOnlyMusicFolder(onlyMusic: Boolean) {
        dataStore.edit { it[ONLY_MUSIC_FOLDER] = onlyMusic }
    }

    override suspend fun setOnlineArtistPhotos(enabled: Boolean) {
        dataStore.edit { it[ONLINE_ARTIST_PHOTOS] = enabled }
    }

    override suspend fun setMinTrackDuration(seconds: Int) {
        dataStore.edit { it[MIN_DURATION_SEC] = seconds.coerceAtLeast(0) }
    }

    override suspend fun setFolderExcluded(folderKey: String, excluded: Boolean) {
        dataStore.edit { p ->
            val current = p[EXCLUDED_FOLDERS].orEmpty()
            p[EXCLUDED_FOLDERS] = if (excluded) current + folderKey else current - folderKey
        }
    }

    override suspend fun updateSort(transform: (LibrarySortSettings) -> LibrarySortSettings) {
        dataStore.edit { p ->
            val s = transform(p.toSort())
            p[SORT_TRACKS] = s.tracks.name
            p[SORT_ALBUMS] = s.albums.name
            p[SORT_ARTISTS] = s.artists.name
            p[SORT_FOLDERS] = s.folders.name
        }
    }

    override val recentSearches: Flow<List<String>> = dataStore.data.map { it.recent() }.distinctUntilChanged()

    override suspend fun addRecentSearch(query: String) {
        dataStore.edit { p -> p[RECENT_SEARCHES] = RecentSearches.push(p.recent(), query).joinToString("\n") }
    }

    override suspend fun clearRecentSearches() {
        dataStore.edit { it.remove(RECENT_SEARCHES) }
    }

    private fun Preferences.recent(): List<String> =
        this[RECENT_SEARCHES].orEmpty().split('\n').filter { it.isNotBlank() }

    private fun Preferences.toSort() = LibrarySortSettings(
        tracks = enumOr(this[SORT_TRACKS], TrackSort.TITLE_ASC),
        albums = enumOr(this[SORT_ALBUMS], AlbumSort.TITLE),
        artists = enumOr(this[SORT_ARTISTS], ArtistSort.NAME),
        folders = enumOr(this[SORT_FOLDERS], FolderSort.NAME),
    )

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME] = mode.name }
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        dataStore.edit { it[DYNAMIC] = enabled }
    }

    override suspend fun setPureBlack(enabled: Boolean) {
        dataStore.edit { it[PURE_BLACK] = enabled }
    }

    override suspend fun setArtworkAccent(enabled: Boolean) {
        dataStore.edit { it[ARTWORK_ACCENT] = enabled }
    }

    override suspend fun setLyricsTreeUri(uri: String?) {
        dataStore.edit { if (uri == null) it.remove(LYRICS_TREE) else it[LYRICS_TREE] = uri }
    }

    override suspend fun setLastFmApiKey(key: String?) {
        val clean = key?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { if (clean == null) it.remove(LASTFM_KEY) else it[LASTFM_KEY] = clean }
    }

    override suspend fun setDownloadNoticeAccepted() {
        dataStore.edit { it[DOWNLOAD_NOTICE] = true }
    }

    override val equalizer: Flow<EqualizerSettings> = dataStore.data.map { it.toEqualizer() }.distinctUntilChanged()

    override suspend fun updateEqualizer(transform: (EqualizerSettings) -> EqualizerSettings) {
        dataStore.edit { p ->
            val eq = transform(p.toEqualizer())
            p[EQ_ENABLED] = eq.enabled
            p[EQ_LEVELS] = eq.bandLevels.joinToString(",")
            p[EQ_BASS] = eq.bassBoost
            p[EQ_PREAMP] = eq.preamp
            if (eq.profileName == null) p.remove(EQ_PROFILE) else p[EQ_PROFILE] = eq.profileName
        }
    }

    override val transitions: Flow<TransitionSettings> = dataStore.data.map { it.toTransitions() }.distinctUntilChanged()

    override suspend fun updateTransitions(transform: (TransitionSettings) -> TransitionSettings) {
        dataStore.edit { p ->
            val t = transform(p.toTransitions())
            p[CROSSFADE_MS] = t.crossfadeMs.coerceIn(0, TransitionSettings.MAX_CROSSFADE_MS)
            p[GAPLESS_ALBUMS] = t.gaplessAlbums
            p[SMOOTH_PLAY_PAUSE] = t.smoothPlayPause
        }
    }

    override val sound: Flow<SoundSettings> = dataStore.data.map { it.toSound() }.distinctUntilChanged()

    override suspend fun updateSound(transform: (SoundSettings) -> SoundSettings) {
        dataStore.edit { p ->
            val s = transform(p.toSound())
            p[SPEED] = s.speed.coerceIn(SoundSettings.MIN_SPEED, SoundSettings.MAX_SPEED)
            p[PITCH] = s.pitch.coerceIn(SoundSettings.MIN_PITCH, SoundSettings.MAX_PITCH)
            p[SKIP_SILENCE] = s.skipSilence
            p[REPLAY_GAIN] = s.replayGain.name
            p[AUTO_RESUME] = s.autoResumeOnConnect
            p[DEVICE_PROFILES] = s.deviceProfiles.map { (device, profile) -> device + DEVICE_SEPARATOR + profile }.toSet()
        }
    }

    private fun Preferences.toSound() = SoundSettings(
        speed = (this[SPEED] ?: 1f).coerceIn(SoundSettings.MIN_SPEED, SoundSettings.MAX_SPEED),
        pitch = (this[PITCH] ?: 1f).coerceIn(SoundSettings.MIN_PITCH, SoundSettings.MAX_PITCH),
        skipSilence = this[SKIP_SILENCE] ?: false,
        replayGain = enumOr(this[REPLAY_GAIN], ReplayGainMode.OFF),
        autoResumeOnConnect = this[AUTO_RESUME] ?: false,
        deviceProfiles = this[DEVICE_PROFILES].orEmpty().mapNotNull { entry ->
            val i = entry.indexOf(DEVICE_SEPARATOR)
            if (i <= 0) null else entry.substring(0, i) to entry.substring(i + 1)
        }.toMap(),
    )

    private fun Preferences.toEqualizer() = EqualizerSettings(
        enabled = this[EQ_ENABLED] ?: false,
        bandLevels = this[EQ_LEVELS].orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() },
        bassBoost = this[EQ_BASS] ?: 0,
        preamp = this[EQ_PREAMP] ?: 0,
        profileName = this[EQ_PROFILE],
    )

    private fun Preferences.toTransitions() = TransitionSettings(
        crossfadeMs = this[CROSSFADE_MS] ?: 0,
        gaplessAlbums = this[GAPLESS_ALBUMS] ?: true,
        smoothPlayPause = this[SMOOTH_PLAY_PAUSE] ?: true,
    )

    private companion object {
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_LEVELS = stringPreferencesKey("eq_levels")
        val EQ_BASS = intPreferencesKey("eq_bass_boost")
        val EQ_PREAMP = intPreferencesKey("eq_preamp")
        val EQ_PROFILE = stringPreferencesKey("eq_profile")
        val CROSSFADE_MS = intPreferencesKey("crossfade_ms")
        val GAPLESS_ALBUMS = booleanPreferencesKey("gapless_albums")
        val SMOOTH_PLAY_PAUSE = booleanPreferencesKey("smooth_play_pause")
        val THEME = stringPreferencesKey("theme_mode")
        val DYNAMIC = booleanPreferencesKey("dynamic_color")
        val PURE_BLACK = booleanPreferencesKey("pure_black")
        val ARTWORK_ACCENT = booleanPreferencesKey("artwork_accent")
        val LYRICS_TREE = stringPreferencesKey("lyrics_tree_uri")
        val LASTFM_KEY = stringPreferencesKey("lastfm_api_key")
        val DOWNLOAD_NOTICE = booleanPreferencesKey("download_notice_accepted")
        val SWIPE_TO_QUEUE = booleanPreferencesKey("swipe_to_queue")
        val DISLIKE_ACTION = stringPreferencesKey("dislike_action")
        val ONLY_MUSIC_FOLDER = booleanPreferencesKey("only_music_folder")
        val ONLINE_ARTIST_PHOTOS = booleanPreferencesKey("online_artist_photos")
        val MIN_DURATION_SEC = intPreferencesKey("min_track_duration_sec")
        val EXCLUDED_FOLDERS = stringSetPreferencesKey("excluded_folders")
        val SORT_TRACKS = stringPreferencesKey("sort_tracks")
        val SORT_ALBUMS = stringPreferencesKey("sort_albums")
        val SORT_ARTISTS = stringPreferencesKey("sort_artists")
        val SORT_FOLDERS = stringPreferencesKey("sort_folders")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
        val SPEED = floatPreferencesKey("playback_speed")
        val PITCH = floatPreferencesKey("playback_pitch")
        val SKIP_SILENCE = booleanPreferencesKey("skip_silence")
        val REPLAY_GAIN = stringPreferencesKey("replay_gain_mode")
        val AUTO_RESUME = booleanPreferencesKey("auto_resume_on_connect")
        val DEVICE_PROFILES = stringSetPreferencesKey("device_eq_profiles")
        /** Separa dispositivo y perfil: no aparece en nombres escritos a mano. */
        const val DEVICE_SEPARATOR = '\u001F'
    }
}
