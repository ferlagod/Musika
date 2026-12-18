package com.ferlagod.musika.playback

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.ferlagod.musika.domain.model.OutputDevice
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Salida de audio activa (altavoz, auriculares, Bluetooth, USB), vigilada con
 * [AudioDeviceCallback]. La usan el ecualizador (perfil por dispositivo) y el servicio (reanudar al
 * conectar unos auriculares).
 */
@Singleton
class OutputDeviceMonitor @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)

    private val _current = MutableStateFlow(currentOutput())
    val current: StateFlow<OutputDevice> = _current.asStateFlow()

    private val _connected = MutableSharedFlow<OutputDevice>(extraBufferCapacity = 4)
    /** Auriculares o altavoz externo recién conectados (no los que ya estaban al arrancar). */
    val connected: SharedFlow<OutputDevice> = _connected.asSharedFlow()

    /** Al registrarse, el sistema avisa de todos los dispositivos presentes: ese aviso se ignora. */
    private var initialized = false

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            if (initialized) {
                addedDevices.filter { it.isSink }.map(::describe).filter { it.isExternal }.distinctBy { it.key }
                    .forEach { _connected.tryEmit(it) }
            }
            initialized = true
            _current.value = currentOutput()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            _current.value = currentOutput()
        }
    }

    init {
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
    }

    /** La salida que usaría la música: Bluetooth > USB > con cable > altavoz. */
    private fun currentOutput(): OutputDevice {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map(::describe)
        return outputs.minByOrNull { priority(it.kind) } ?: SPEAKER
    }

    private fun priority(kind: OutputDevice.Kind) = when (kind) {
        OutputDevice.Kind.BLUETOOTH -> 0
        OutputDevice.Kind.USB -> 1
        OutputDevice.Kind.WIRED -> 2
        OutputDevice.Kind.SPEAKER -> 3
        OutputDevice.Kind.OTHER -> 4
    }

    private fun describe(d: AudioDeviceInfo): OutputDevice {
        val name = d.productName?.toString()?.trim().orEmpty()
        val kind = kindOf(d.type)
        val key = when (kind) {
            // getAddress() no existe en Android 8.0/8.1 (API 26-27): NoSuchMethodError
            OutputDevice.Kind.BLUETOOTH -> "bt:" + name.ifEmpty {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) d.address.orEmpty() else ""
            }
            OutputDevice.Kind.USB -> "usb:$name"
            OutputDevice.Kind.WIRED -> "wired"
            OutputDevice.Kind.SPEAKER -> "speaker"
            OutputDevice.Kind.OTHER -> "other:${d.type}"
        }
        return OutputDevice(key = key, name = name, kind = kind)
    }

    private fun kindOf(type: Int): OutputDevice.Kind {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        ) return OutputDevice.Kind.BLUETOOTH
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && type == AudioDeviceInfo.TYPE_BLE_BROADCAST) {
            return OutputDevice.Kind.BLUETOOTH
        }
        return when (type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> OutputDevice.Kind.BLUETOOTH
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_LINE_ANALOG -> OutputDevice.Kind.WIRED
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY -> OutputDevice.Kind.USB
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> OutputDevice.Kind.SPEAKER
            else -> OutputDevice.Kind.OTHER
        }
    }

    private companion object {
        val SPEAKER = OutputDevice("speaker", "", OutputDevice.Kind.SPEAKER)
    }
}
