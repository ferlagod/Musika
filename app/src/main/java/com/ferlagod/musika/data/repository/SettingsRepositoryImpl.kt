package com.ferlagod.musika.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ferlagod.musika.domain.model.AppSettings
import com.ferlagod.musika.domain.model.EqualizerSettings
import com.ferlagod.musika.domain.model.ThemeMode
import com.ferlagod.musika.domain.model.TransitionSettings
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
        )
    }.distinctUntilChanged()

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
            if (eq.profileName == null) p.remove(EQ_PROFILE) else p[EQ_PROFILE] = eq.profileName
        }
    }

    override val transitions: Flow<TransitionSettings> = dataStore.data.map { it.toTransitions() }.distinctUntilChanged()

    override suspend fun updateTransitions(transform: (TransitionSettings) -> TransitionSettings) {
        dataStore.edit { p ->
            val t = transform(p.toTransitions())
            p[CROSSFADE_MS] = t.crossfadeMs.coerceIn(0, TransitionSettings.MAX_CROSSFADE_MS)
            p[GAPLESS_ALBUMS] = t.gaplessAlbums
        }
    }

    private fun Preferences.toEqualizer() = EqualizerSettings(
        enabled = this[EQ_ENABLED] ?: false,
        bandLevels = this[EQ_LEVELS].orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() },
        bassBoost = this[EQ_BASS] ?: 0,
        profileName = this[EQ_PROFILE],
    )

    private fun Preferences.toTransitions() = TransitionSettings(
        crossfadeMs = this[CROSSFADE_MS] ?: 0,
        gaplessAlbums = this[GAPLESS_ALBUMS] ?: true,
    )

    private companion object {
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_LEVELS = stringPreferencesKey("eq_levels")
        val EQ_BASS = intPreferencesKey("eq_bass_boost")
        val EQ_PROFILE = stringPreferencesKey("eq_profile")
        val CROSSFADE_MS = intPreferencesKey("crossfade_ms")
        val GAPLESS_ALBUMS = booleanPreferencesKey("gapless_albums")
        val THEME = stringPreferencesKey("theme_mode")
        val DYNAMIC = booleanPreferencesKey("dynamic_color")
        val PURE_BLACK = booleanPreferencesKey("pure_black")
        val ARTWORK_ACCENT = booleanPreferencesKey("artwork_accent")
        val LYRICS_TREE = stringPreferencesKey("lyrics_tree_uri")
        val LASTFM_KEY = stringPreferencesKey("lastfm_api_key")
        val DOWNLOAD_NOTICE = booleanPreferencesKey("download_notice_accepted")
    }
}
