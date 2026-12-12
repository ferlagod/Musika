package com.ferlagod.musika.playback

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.util.Log
import com.ferlagod.musika.domain.model.EqCapabilities
import com.ferlagod.musika.domain.model.EqProfile
import com.ferlagod.musika.domain.model.EqualizerSettings
import com.ferlagod.musika.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ecualizador y refuerzo de graves del sistema (`android.media.audiofx`) aplicados a la sesión de
 * audio del reproductor. Los ajustes viven en DataStore: la UI solo los modifica y aquí se aplican.
 */
@Singleton
class AudioEffectsController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
) {
    /** Bandas, rango y presets del dispositivo; null si no hay ecualizador (algunos emuladores). */
    val capabilities: EqCapabilities? by lazy { probe() }

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var sessionId = 0
    private var job: Job? = null

    fun attach(audioSessionId: Int, scope: CoroutineScope) {
        release()
        sessionId = audioSessionId
        job = scope.launch { settings.equalizer.collect(::apply) }
    }

    fun release() {
        job?.cancel()
        job = null
        releaseEffects()
    }

    private fun apply(s: EqualizerSettings) {
        val caps = capabilities ?: return
        if (!s.enabled) {
            // Sin efectos activos no se procesa nada: se liberan del todo
            releaseEffects()
            return
        }
        try {
            val eq = equalizer ?: Equalizer(PRIORITY, sessionId).also { equalizer = it }
            caps.fit(s.bandLevels).forEachIndexed { band, level -> eq.setBandLevel(band.toShort(), level.toShort()) }
            eq.enabled = true

            if (caps.bassBoostSupported && s.bassBoost > 0) {
                val bb = bassBoost ?: BassBoost(PRIORITY, sessionId).also { bassBoost = it }
                bb.setStrength(s.bassBoost.coerceIn(0, 1000).toShort())
                bb.enabled = true
            } else {
                bassBoost?.release()
                bassBoost = null
            }
        } catch (e: Exception) {
            // Otra app puede haber tomado el control del efecto, o el driver lo rechaza
            Log.w(TAG, "No se pudo aplicar el ecualizador", e)
            releaseEffects()
        }
    }

    private fun releaseEffects() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        equalizer = null
        bassBoost = null
    }

    private fun probe(): EqCapabilities? {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val probeSession = audioManager.generateAudioSessionId()
        var eq: Equalizer? = null
        return try {
            eq = Equalizer(0, probeSession)
            val bands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val frequencies = (0 until bands).map { eq.getCenterFreq(it.toShort()) / 1000 } // mHz → Hz
            val presets = (0 until eq.numberOfPresets.toInt()).map { i ->
                eq.usePreset(i.toShort())
                EqProfile(
                    id = -(i + 1L), // negativos: no chocan con los ids de Room
                    name = eq.getPresetName(i.toShort()),
                    bandLevels = (0 until bands).map { b -> eq.getBandLevel(b.toShort()).toInt() },
                    bassBoost = 0,
                    builtIn = true,
                )
            }
            val bassSupported = runCatching {
                BassBoost(0, probeSession).let { bb -> bb.strengthSupported.also { bb.release() } }
            }.getOrDefault(false)
            EqCapabilities(frequencies, range[0].toInt(), range[1].toInt(), presets, bassSupported)
        } catch (e: Exception) {
            Log.w(TAG, "El dispositivo no ofrece ecualizador", e)
            null
        } finally {
            runCatching { eq?.release() }
        }
    }

    private companion object {
        const val TAG = "AudioEffects"
        const val PRIORITY = 0
    }
}
