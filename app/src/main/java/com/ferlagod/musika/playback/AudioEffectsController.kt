package com.ferlagod.musika.playback

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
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
import kotlin.math.sqrt

/**
 * Ecualizador de audio aplicado a la sesión del reproductor.
 *
 * En Android 9+ (API 28+) utiliza `DynamicsProcessing` con **10 bandas reales** (31 Hz–16 kHz),
 * preamplificador y limitador anti-saturación; si el dispositivo no lo admite o es Android 8, cae
 * al `Equalizer` clásico de 5 bandas del sistema.
 */
@Singleton
class AudioEffectsController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
) {
    private var useDynamics: Boolean = false

    /** Bandas, rango y presets del dispositivo; null si no hay ecualizador (algunos emuladores). */
    val capabilities: EqCapabilities? by lazy { probe() }

    private var dynamics: DynamicsProcessing? = null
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
            releaseEffects()
            return
        }
        try {
            if (useDynamics && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                applyDynamics(s, caps)
            } else {
                val eq = equalizer ?: Equalizer(PRIORITY, sessionId).also { equalizer = it }
                caps.fit(s.bandLevels).forEachIndexed { band, level -> eq.setBandLevel(band.toShort(), level.toShort()) }
                eq.enabled = true
            }

            if (caps.bassBoostSupported && s.bassBoost > 0) {
                val bb = bassBoost ?: BassBoost(PRIORITY, sessionId).also { bassBoost = it }
                bb.setStrength(s.bassBoost.coerceIn(0, 1000).toShort())
                bb.enabled = true
            } else {
                bassBoost?.release()
                bassBoost = null
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo aplicar el ecualizador", e)
            releaseEffects()
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun applyDynamics(s: EqualizerSettings, caps: EqCapabilities) {
        val dp = dynamics ?: createDynamics(sessionId).also { dynamics = it }
        val preampDb = s.preamp.coerceIn(EqCapabilities.MIN_PREAMP_MB, EqCapabilities.MAX_PREAMP_MB) / 100f
        dp.setInputGainAllChannelsTo(preampDb)
        val fitted = caps.fit(s.bandLevels)
        val eq = DynamicsProcessing.Eq(true, true, BAND_FREQUENCIES_HZ.size)
        fitted.forEachIndexed { i, levelMb ->
            eq.setBand(i, DynamicsProcessing.EqBand(true, BAND_CUTOFFS_HZ[i], levelMb / 100f))
        }
        dp.setPreEqAllChannelsTo(eq)
        dp.enabled = true
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun createDynamics(audioSessionId: Int): DynamicsProcessing {
        val cfg = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            /* channelCount = */ 2,
            /* preEqInUse = */ true,
            /* preEqBandCount = */ BAND_FREQUENCIES_HZ.size,
            /* mbcInUse = */ false,
            /* mbcBandCount = */ 0,
            /* postEqInUse = */ false,
            /* postEqBandCount = */ 0,
            /* limiterInUse = */ true,
        ).build()
        return DynamicsProcessing(PRIORITY, audioSessionId, cfg).apply {
            // Limitador suave en -0,5 dB para evitar distorsión al subir graves o preamplificador
            setLimiterAllChannelsTo(
                DynamicsProcessing.Limiter(
                    /* inUse = */ true,
                    /* enabled = */ true,
                    /* linkGroup = */ 0,
                    /* attackTime = */ 2f,
                    /* releaseTime = */ 60f,
                    /* ratio = */ 10f,
                    /* threshold = */ -0.5f,
                    /* postGain = */ 0f,
                ),
            )
        }
    }

    private fun releaseEffects() {
        runCatching { dynamics?.release() }
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        dynamics = null
        equalizer = null
        bassBoost = null
    }

    private fun probe(): EqCapabilities? {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val probeSession = audioManager.generateAudioSessionId()
        val bassSupported = runCatching {
            BassBoost(0, probeSession).let { bb -> bb.strengthSupported.also { bb.release() } }
        }.getOrDefault(false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val dpOk = runCatching {
                createDynamics(probeSession).release()
                true
            }.getOrDefault(false)
            if (dpOk) {
                useDynamics = true
                return EqCapabilities(
                    bandFrequenciesHz = BAND_FREQUENCIES_HZ,
                    minLevel = -1500,
                    maxLevel = 1500,
                    presets = BUILT_IN_10_BAND_PRESETS,
                    bassBoostSupported = bassSupported,
                    preampSupported = true,
                )
            }
        }

        var eq: Equalizer? = null
        return try {
            eq = Equalizer(0, probeSession)
            val bands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val frequencies = (0 until bands).map { eq.getCenterFreq(it.toShort()) / 1000 }
            val presets = (0 until eq.numberOfPresets.toInt()).map { i ->
                eq.usePreset(i.toShort())
                EqProfile(
                    id = -(i + 1L),
                    name = eq.getPresetName(i.toShort()),
                    bandLevels = (0 until bands).map { b -> eq.getBandLevel(b.toShort()).toInt() },
                    bassBoost = 0,
                    builtIn = true,
                )
            }
            EqCapabilities(frequencies, range[0].toInt(), range[1].toInt(), presets, bassSupported, preampSupported = false)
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

        val BAND_FREQUENCIES_HZ = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

        /** Frecuencia superior de corte de cada banda (media geométrica con la siguiente). */
        val BAND_CUTOFFS_HZ: FloatArray = FloatArray(BAND_FREQUENCIES_HZ.size) { i ->
            if (i == BAND_FREQUENCIES_HZ.lastIndex) 20_000f
            else sqrt(BAND_FREQUENCIES_HZ[i].toDouble() * BAND_FREQUENCIES_HZ[i + 1]).toFloat()
        }

        val BUILT_IN_10_BAND_PRESETS = listOf(
            EqProfile(-1, "Plano", listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0), 0, builtIn = true),
            EqProfile(-2, "Graves+", listOf(600, 500, 400, 200, 0, 0, 0, 100, 150, 200), 350, builtIn = true),
            EqProfile(-3, "Rock", listOf(450, 350, 150, -100, -150, 100, 300, 400, 450, 350), 150, builtIn = true),
            EqProfile(-4, "Pop", listOf(-100, 150, 350, 400, 200, -50, -100, 100, 250, 300), 100, builtIn = true),
            EqProfile(-5, "Electrónica", listOf(500, 450, 200, 0, -150, 100, 200, 350, 450, 500), 300, builtIn = true),
            EqProfile(-6, "Acústica", listOf(200, 250, 150, 100, 200, 200, 300, 250, 200, 100), 0, builtIn = true),
            EqProfile(-7, "Jazz", listOf(250, 200, 100, 200, -100, -100, 0, 150, 250, 300), 0, builtIn = true),
            EqProfile(-8, "Clásica", listOf(350, 250, 150, 100, -100, -100, 0, 200, 300, 350), 0, builtIn = true),
            EqProfile(-9, "Vocal", listOf(-250, -150, 0, 250, 450, 450, 300, 150, 0, -150), 0, builtIn = true),
        )
    }
}
