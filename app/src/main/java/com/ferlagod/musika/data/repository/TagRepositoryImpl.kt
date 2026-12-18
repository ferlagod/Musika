package com.ferlagod.musika.data.repository

import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.data.download.Mp4Normalizer
import com.ferlagod.musika.data.local.file.AudioFileAccess
import com.ferlagod.musika.data.local.file.Id3Genres
import com.ferlagod.musika.data.local.file.JAudioTaggerSetup
import com.ferlagod.musika.domain.model.ArtworkEdit
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.TagEdit
import com.ferlagod.musika.domain.model.TagField
import com.ferlagod.musika.domain.model.TrackTags
import com.ferlagod.musika.domain.repository.SettingsRepository
import com.ferlagod.musika.domain.repository.TagRepository
import androidx.core.net.toUri
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFile
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.id3.AbstractID3v2Frame
import org.jaudiotagger.tag.id3.AbstractID3v2Tag
import org.jaudiotagger.tag.id3.framebody.FrameBodyTCON
import org.jaudiotagger.tag.images.AndroidArtwork
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Etiquetas con JAudioTagger (fork para Android). Soporta MP3 (ID3v1/v2), FLAC, Ogg Vorbis,
 * MP4/M4A, WMA, WAV, AIFF y DSF.
 */
@Singleton
class TagRepositoryImpl @Inject constructor(
    private val files: AudioFileAccess,
    private val settings: SettingsRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) : TagRepository {

    init {
        JAudioTaggerSetup.ensure()
    }

    override suspend fun read(track: LocalTrack): TrackTags = withContext(io) {
        val audio = readAudioFile(track)
        val tag = audio.first.tag
        audio.second?.let(files::deleteTemp)
        TrackTags(
            trackId = track.id,
            values = buildMap {
                if (tag != null) {
                    TagField.entries.forEach { field ->
                        val raw = runCatching { tag.getFirst(field.key) }.getOrNull()?.trim()
                        val value = if (field == TagField.GENRE && raw != null) Id3Genres.decode(raw) else raw
                        if (!value.isNullOrEmpty()) put(field, value)
                    }
                }
            },
            hasArtwork = runCatching { tag?.firstArtwork != null }.getOrDefault(false),
        )
    }

    override suspend fun readArtwork(track: LocalTrack): ByteArray? = withContext(io) {
        val (audio, temp) = readAudioFile(track)
        try {
            runCatching { audio.tag?.firstArtwork?.binaryData?.takeIf { it.isNotEmpty() } }.getOrNull()
        } finally {
            temp?.let(files::deleteTemp)
        }
    }

    override suspend fun genreCodeAsText(track: LocalTrack): String? = withContext(io) {
        if (JAudioTaggerSetup.extensionOf(track.displayName) != "mp3") return@withContext null
        val (audio, temp) = readAudioFile(track)
        try {
            // getFirst ya traduce los códigos estándar: hay que mirar el texto en bruto del marco TCON
            val tag = audio.tag as? AbstractID3v2Tag ?: return@withContext null
            val frame = tag.getFirstField(FieldKey.GENRE) as? AbstractID3v2Frame ?: return@withContext null
            val raw = (frame.body as? FrameBodyTCON)?.text?.trim()?.takeIf { it.isNotEmpty() } ?: return@withContext null
            if (!Id3Genres.isCode(raw)) return@withContext null
            Id3Genres.decode(raw).takeIf { !Id3Genres.isCode(it) }
        } finally {
            temp?.let(files::deleteTemp)
        }
    }

    override suspend fun write(track: LocalTrack, edit: TagEdit) = withContext(io) {
        if (edit.isEmpty) return@withContext
        val temp = files.copyToTemp(track)
        try {
            val audio = readRepairing(temp)
            val tag = audio.tagOrCreateAndSetDefault
            edit.fields.forEach { (field, value) -> tag.apply(field.key, value.trim()) }
            when (val art = edit.artwork) {
                ArtworkEdit.Keep -> Unit
                ArtworkEdit.Remove -> runCatching { tag.deleteArtworkField() }
                is ArtworkEdit.Replace -> {
                    runCatching { tag.deleteArtworkField() }
                    tag.setField(
                        AndroidArtwork().apply {
                            binaryData = art.bytes
                            mimeType = art.mimeType
                            pictureType = PICTURE_TYPE_FRONT_COVER
                            width = art.width
                            height = art.height
                            description = ""
                        },
                    )
                }
            }
            audio.commit()
            // Si ya tenemos acceso SAF a la carpeta de música, escribimos por ahí primero para
            // evitar lanzar RecoverableSecurityException en MediaProvider con cada archivo
            val tree = settings.settings.first().lyricsTreeUri?.toUri()
            val writtenViaTree = tree != null && runCatching { files.writeBackViaTree(track, temp, tree) }.getOrDefault(false)
            if (!writtenViaTree) {
                files.writeBack(track, temp)
            }
        } finally {
            files.deleteTemp(temp)
        }
        files.scan(listOf(files.absoluteFile(track)))
    }

    private fun Tag.apply(key: FieldKey, value: String) {
        if (value.isEmpty()) {
            runCatching { deleteField(key) }
        } else {
            setField(key, value)
        }
    }

    /** Lee por la ruta directa y, si no se puede, desde una copia. Devuelve también la copia a borrar. */
    private fun readAudioFile(track: LocalTrack): Pair<AudioFile, File?> {
        val direct = files.absoluteFile(track)
        if (direct.canRead()) {
            runCatching { return AudioFileIO.read(direct) to null }
        }
        val temp = files.copyToTemp(track)
        return try {
            readRepairing(temp) to temp
        } catch (e: Exception) {
            files.deleteTemp(temp)
            throw e
        }
    }

    /**
     * Algunos MP4 traen cajas que JAudioTagger no sabe leer (las descargas hechas en móviles Samsung,
     * por ejemplo): si falla, se normaliza la copia (sin tocar el audio) y se vuelve a intentar.
     * Al guardar, el original queda ya arreglado.
     */
    private fun readRepairing(temp: File): AudioFile = try {
        AudioFileIO.read(temp)
    } catch (e: Exception) {
        if (!Mp4Normalizer.isMp4(temp)) throw e
        Mp4Normalizer.normalizeFile(temp)
        AudioFileIO.read(temp)
    }

    private val TagField.key: FieldKey
        get() = when (this) {
            TagField.TITLE -> FieldKey.TITLE
            TagField.ARTIST -> FieldKey.ARTIST
            TagField.ALBUM -> FieldKey.ALBUM
            TagField.ALBUM_ARTIST -> FieldKey.ALBUM_ARTIST
            TagField.GENRE -> FieldKey.GENRE
            TagField.YEAR -> FieldKey.YEAR
            TagField.TRACK -> FieldKey.TRACK
            TagField.DISC -> FieldKey.DISC_NO
            TagField.COMPOSER -> FieldKey.COMPOSER
            TagField.COMMENT -> FieldKey.COMMENT
        }

    private companion object {
        const val PICTURE_TYPE_FRONT_COVER = 3
    }
}
