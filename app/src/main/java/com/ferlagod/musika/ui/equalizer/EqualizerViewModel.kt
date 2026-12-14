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
import com.ferlagod.musika.playback.OutputDeviceMonitor
import com.ferlagod.musika.domain.model.OutputDevice
import com.ferlagod.musika.domain.model.ReplayGainMode
import com.ferlagod.musika.domain.model.SoundSettings
import com.ferlagod.musika.domain.playback.PlaybackController
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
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
    private val playback: PlaybackController,
    devices: OutputDeviceMonitor,
) : ViewModel() {

    val capabilities: EqCapabilities? = effects.capabilities

    /** Copia local: los deslizadores responden al instante y DataStore recibe lo último. */
    private val _eq = MutableStateFlow<EqualizerSettings?>(null)
    val eq: StateFlow<EqualizerSettings?> = _eq.asStateFlow()

    val userProfiles: StateFlow<List<EqProfile>> = profiles.observeProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val transitions: StateFlow<TransitionSettings> = settings.transitions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransitionSettings())

    val sound: StateFlow<SoundSettings> = settings.sound
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SoundSettings())

    /** Velocidad y tono tal como los tiene el reproductor ahora mismo. */
    val speedPitch: StateFlow<Pair<Float, Float>> = playback.state.map { it.speed to it.pitch }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1f to 1f)

    val currentOutput: StateFlow<OutputDevice> = devices.current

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

    fun setPreamp(preampMb: Int) = edit {
        it.copy(preamp = preampMb.coerceIn(EqCapabilities.MIN_PREAMP_MB, EqCapabilities.MAX_PREAMP_MB), profileName = null, enabled = true)
    }

    fun applyProfile(profile: EqProfile) = edit { s ->
        val levels = capabilities?.fit(profile.bandLevels) ?: profile.bandLevels
        s.copy(enabled = true, bandLevels = levels, bassBoost = profile.bassBoost, profileName = profile.name)
    }

    fun reset() = edit { s ->
        s.copy(bandLevels = capabilities?.fit(emptyList()).orEmpty(), bassBoost = 0, preamp = 0, profileName = null)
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

    fun setSmoothPlayPause(enabled: Boolean) = viewModelScope.launch {
        settings.updateTransitions { it.copy(smoothPlayPause = enabled) }
    }

    fun setSpeedAndPitch(speed: Float, pitch: Float) = playback.setSpeedAndPitch(speed, pitch)

    fun setSkipSilence(enabled: Boolean) = viewModelScope.launch { settings.updateSound { it.copy(skipSilence = enabled) } }

    fun setReplayGain(mode: ReplayGainMode) = viewModelScope.launch { settings.updateSound { it.copy(replayGain = mode) } }

    fun setAutoResume(enabled: Boolean) = viewModelScope.launch { settings.updateSound { it.copy(autoResumeOnConnect = enabled) } }

    /** Asigna [profileName] a la salida [deviceKey] (null = quitar). [deviceLabel] solo para el aviso. */
    fun assignProfile(deviceKey: String, deviceLabel: String, profileName: String?) = viewModelScope.launch {
        settings.updateSound { s ->
            s.copy(deviceProfiles = if (profileName == null) s.deviceProfiles - deviceKey else s.deviceProfiles + (deviceKey to profileName))
        }
        if (profileName == null) {
            messages.post(R.string.msg_output_profile_cleared, deviceLabel)
        } else {
            messages.post(R.string.msg_output_profile_set, profileName, deviceLabel)
            // Si es la salida actual, se aplica ya (el servicio lo haría igualmente)
            if (deviceKey == currentOutput.value.key) {
                (capabilities?.presets.orEmpty() + userProfiles.value).firstOrNull { it.name == profileName }?.let(::applyProfile)
            }
        }
    }
}
