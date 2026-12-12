package com.ferlagod.musika.data.local.file

import android.util.Log
import android.util.LruCache
import com.ferlagod.musika.domain.audio.ReplayGain
import com.ferlagod.musika.domain.audio.ReplayGainInfo
import com.ferlagod.musika.domain.model.LocalTrack
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.TagTextField
import org.jaudiotagger.tag.id3.AbstractID3v2Frame
import org.jaudiotagger.tag.id3.framebody.FrameBodyTXXX
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lee las etiquetas ReplayGain de un archivo con JAudioTagger: comentarios Vorbis (FLAC, Ogg,
 * Opus), marcos TXXX de ID3 (MP3) y átomos `----:com.apple.iTunes:` (M4A). Llamar fuera del hilo
 * principal.
 */
@Singleton
class ReplayGainReader @Inject constructor(
    private val files: AudioFileAccess,
) {
    private object None
    private val cache = LruCache<String, Any>(256)

    fun read(track: LocalTrack): ReplayGainInfo? {
        val key = "${track.id}:${track.dateModifiedEpochSec}"
        cache.get(key)?.let { return it as? ReplayGainInfo }
        val info = runCatching { readTags(track) }
            .onFailure { Log.w(TAG, "No se pudo leer ReplayGain de ${track.displayName}", it) }
            .getOrNull()
        cache.put(key, info ?: None)
        return info
    }

    private fun readTags(track: LocalTrack): ReplayGainInfo? {
        val file = files.absoluteFile(track)
        if (!file.canRead()) return null
        JAudioTaggerSetup.ensure()
        val tag = AudioFileIO.read(file).tag ?: return null
        val values = HashMap<String, String>()
        for (field in tag.fields.asSequence()) {
            val body = (field as? AbstractID3v2Frame)?.body
            val (name, value) = when {
                body is FrameBodyTXXX -> body.description to body.text
                field is TagTextField -> field.id to field.content
                else -> continue
            }
            if (name == null || value == null) continue
            if (name.contains("replaygain", ignoreCase = true) || name.contains("r128", ignoreCase = true)) values[name] = value
        }
        return ReplayGain.fromTags(values).takeUnless { it.isEmpty }
    }

    private companion object {
        const val TAG = "ReplayGain"
    }
}
