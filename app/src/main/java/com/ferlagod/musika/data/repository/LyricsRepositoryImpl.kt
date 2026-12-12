package com.ferlagod.musika.data.repository

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.util.LruCache
import androidx.core.net.toUri
import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.data.local.file.JAudioTaggerSetup
import com.ferlagod.musika.data.lyrics.LrcParser
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.Lyrics
import com.ferlagod.musika.domain.model.LyricsSaveResult
import com.ferlagod.musika.domain.repository.LyricsRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Busca `<mismo nombre>.lrc` junto al archivo de audio.
 *
 * Con Scoped Storage el permiso de audio no deja leer archivos `.lrc`, así que se usa la carpeta
 * que el usuario concede en Ajustes (SAF). El documento se construye directamente a partir de la
 * ruta relativa de la pista, sin listar carpetas. También se prueba la ruta directa (funciona en
 * Android 8-10 y en muchos dispositivos actuales). Si no hay `.lrc`, se usa la letra incrustada en
 * las etiquetas del archivo.
 */
@Singleton
class LyricsRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) : LyricsRepository {

    private object NoLyrics
    private val cache = LruCache<String, Any>(64)
    private val version = MutableStateFlow(0)

    override val changes: Flow<Int> = version.asStateFlow()

    override suspend fun lyricsFor(track: LocalTrack): Lyrics? {
        val treeUri = settings.settings.first().lyricsTreeUri
        // La carpeta concedida forma parte de la clave: al cambiarla se vuelve a buscar
        val key = "${track.id}:${track.dateModifiedEpochSec}:$treeUri:${version.value}"
        cache.get(key)?.let { return it as? Lyrics }
        val lyrics = withContext(io) { readRaw(track, treeUri)?.let(LrcParser::parse) }
        cache.put(key, lyrics ?: NoLyrics)
        return lyrics
    }

    override suspend fun rawLyrics(track: LocalTrack): String? = withContext(io) {
        readRaw(track, settings.settings.first().lyricsTreeUri)
    }

    private fun readRaw(track: LocalTrack, treeUri: String?): String? =
        treeUri?.toUri()?.let { readFromTree(it, track) } ?: readDirect(track) ?: readEmbedded(track)

    override suspend fun saveLyrics(track: LocalTrack, content: String): LyricsSaveResult = withContext(io) {
        val text = content.trim().let { if (it.isEmpty()) "" else it + "\n" }
        val result = writeDirect(track, text)
            ?: settings.settings.first().lyricsTreeUri?.toUri()?.let { writeToTree(it, track, text) }
            ?: LyricsSaveResult.NEED_FOLDER_ACCESS
        if (result == LyricsSaveResult.SAVED) {
            cache.evictAll()
            version.update { it + 1 }
        }
        result
    }

    /** Escritura por ruta: funciona si el `.lrc` lo creó esta app o en Android 8-10. */
    @Suppress("DEPRECATION")
    private fun writeDirect(track: LocalTrack, text: String): LyricsSaveResult? {
        if (track.volumeName != "external_primary") return null
        val dir = File(Environment.getExternalStorageDirectory(), track.relativePath)
        val existing = LRC_EXTENSIONS.map { File(dir, track.baseName + it) }.firstOrNull { it.exists() }
        return runCatching {
            if (text.isEmpty()) {
                if (existing == null || existing.delete()) LyricsSaveResult.SAVED else null
            } else {
                (existing ?: File(dir, track.baseName + ".lrc")).writeText(text)
                LyricsSaveResult.SAVED
            }
        }.getOrNull()
    }

    private fun writeToTree(tree: Uri, track: LocalTrack, text: String): LyricsSaveResult {
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()
            ?: return LyricsSaveResult.NEED_FOLDER_ACCESS
        val root = if (track.volumeName == "external_primary") "primary" else track.volumeName.uppercase()
        val parentDocId = "$root:${track.relativePath.trimEnd('/')}"
        if (!parentDocId.startsWith(treeDocId.trimEnd('/'))) return LyricsSaveResult.OUTSIDE_FOLDER
        val resolver = context.contentResolver
        return runCatching {
            // ¿Existe ya? Se intenta abrir cada variante de extensión
            val existing = LRC_EXTENSIONS.asSequence()
                .map { DocumentsContract.buildDocumentUriUsingTree(tree, "$root:${track.relativePath}${track.baseName}$it") }
                .firstOrNull { uri -> runCatching { resolver.openInputStream(uri)?.close() != null }.getOrDefault(false) }
            if (text.isEmpty()) {
                existing?.let { DocumentsContract.deleteDocument(resolver, it) }
                return LyricsSaveResult.SAVED
            }
            val target = existing ?: DocumentsContract.createDocument(
                resolver,
                DocumentsContract.buildDocumentUriUsingTree(tree, parentDocId),
                "application/octet-stream",
                track.baseName + ".lrc",
            ) ?: return LyricsSaveResult.FAILED
            resolver.openOutputStream(target, "wt")?.use { it.write(text.toByteArray()) } ?: return LyricsSaveResult.FAILED
            LyricsSaveResult.SAVED
        }.getOrElse { LyricsSaveResult.FAILED }
    }

    /** Letra incrustada (USLT en MP3, LYRICS en FLAC/Ogg, ©lyr en M4A). */
    private fun readEmbedded(track: LocalTrack): String? {
        if (track.volumeName != "external_primary") return null
        @Suppress("DEPRECATION")
        val file = File(File(Environment.getExternalStorageDirectory(), track.relativePath), track.displayName)
        if (!file.canRead()) return null
        JAudioTaggerSetup.ensure()
        return runCatching { AudioFileIO.read(file).tag?.getFirst(FieldKey.LYRICS) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    private fun readFromTree(tree: Uri, track: LocalTrack): String? {
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return null
        val root = if (track.volumeName == "external_primary") "primary" else track.volumeName.uppercase()
        for (ext in LRC_EXTENSIONS) {
            val docId = "$root:${track.relativePath}${track.baseName}$ext"
            if (!docId.startsWith(treeDocId.trimEnd('/'))) return null
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, docId)
            val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            if (bytes != null) return decode(bytes)
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun readDirect(track: LocalTrack): String? {
        if (track.volumeName != "external_primary") return null
        val dir = File(Environment.getExternalStorageDirectory(), track.relativePath)
        return LRC_EXTENSIONS.firstNotNullOfOrNull { ext ->
            runCatching { File(dir, track.baseName + ext).takeIf { it.canRead() }?.readBytes() }.getOrNull()
        }?.let(::decode)
    }

    /** UTF-8 si es válido; si no, Windows-1252 (habitual en `.lrc` antiguos en español). */
    private fun decode(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: CharacterCodingException) {
        String(bytes, Charset.forName("windows-1252"))
    }

    private companion object {
        val LRC_EXTENSIONS = listOf(".lrc", ".LRC")
    }
}
