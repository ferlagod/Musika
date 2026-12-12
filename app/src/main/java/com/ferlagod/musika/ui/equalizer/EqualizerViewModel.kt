package com.ferlagod.musika.ui.equalizer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.EqCapabilities
import com.ferlagod.musika.domain.model.EqProfile
import com.ferlagod.musika.domain.model.EqualizerSettings
import com.ferlagod.musika.domain.model.TransitionSettings
import com.ferlagod.musika.domain.repository.EqProfileRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import com.ferlagod.musika.playback.AudioEffectsController
import com.ferlagod.musika.ui.common.UiMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class EqualizerViewModel @Inject constructor(
    effects: AudioEffectsController,
    private val settings: SettingsRepository,
    private val profiles: EqProfileRepository,
    private val messages: UiMessages,
) : ViewModel() {

    val capabilities: EqCapabilities? = effects.capabilities

    /** Copia local: los deslizadores responden al instante y DataStore recibe lo último. */
    private val _eq = MutableStateFlow<EqualizerSettings?>(null)
    val eq: StateFlow<EqualizerSettings?> = _eq.asStateFlow()

    val userProfiles: StateFlow<List<EqProfile>> = profiles.observeProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val transitions: StateFlow<TransitionSettings> = settings.transitions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransitionSettings())

    private val writes = MutableSharedFlow<EqualizerSettings>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    init {
        viewModelScope.launch {
            val stored = settings.equalizer.first()
            _eq.value = capabilities?.let { stored.copy(bandLevels = it.fit(stored.bandLevels)) } ?: stored
        }
        viewModelScope.launch {
            writes.collect { value -> settings.updateEqualizer { value } }
        }
    }

    private fun edit(transform: (EqualizerSettings) -> EqualizerSettings) {
        val updated = _eq.updateAndGet(transform) ?: return
        writes.tryEmit(updated)
    }

    private fun MutableStateFlow<EqualizerSettings?>.updateAndGet(
        transform: (EqualizerSettings) -> EqualizerSettings,
    ): EqualizerSettings? {
        update { it?.let(transform) }
        return value
    }

    fun setEnabled(enabled: Boolean) = edit { it.copy(enabled = enabled) }

    fun setBand(band: Int, level: Int) = edit { s ->
        val caps = capabilities ?: return@edit s
        val levels = caps.fit(s.bandLevels).toMutableList()
        levels[band] = level.coerceIn(caps.minLevel, caps.maxLevel)
        s.copy(bandLevels = levels, profileName = null, enabled = true)
    }

    fun setBassBoost(strength: Int) = edit { it.copy(bassBoost = strength.coerceIn(0, 1000), profileName = null, enabled = true) }

    fun applyProfile(profile: EqProfile) = edit { s ->
        val levels = capabilities?.fit(profile.bandLevels) ?: profile.bandLevels
        s.copy(enabled = true, bandLevels = levels, bassBoost = profile.bassBoost, profileName = profile.name)
    }

    fun reset() = edit { s ->
        s.copy(bandLevels = capabilities?.fit(emptyList()).orEmpty(), bassBoost = 0, profileName = null)
    }

    fun saveProfile(name: String) {
        val s = _eq.value ?: return
        val clean = name.trim().takeIf { it.isNotEmpty() } ?: return
        viewModelScope.launch {
            profiles.save(clean, s.bandLevels, s.bassBoost)
            edit { it.copy(profileName = clean) }
            messages.post(R.string.msg_profile_saved, clean)
        }
    }

    fun deleteProfile(profile: EqProfile) = viewModelScope.launch {
        profiles.delete(profile.id)
        if (_eq.value?.profileName == profile.name) edit { it.copy(profileName = null) }
    }

    fun setCrossfadeSeconds(seconds: Int) = viewModelScope.launch {
        settings.updateTransitions { it.copy(crossfadeMs = seconds * 1000) }
    }

    fun setGaplessAlbums(enabled: Boolean) = viewModelScope.launch {
        settings.updateTransitions { it.copy(gaplessAlbums = enabled) }
    }
}
