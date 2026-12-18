package com.ferlagod.musika.data.local.file

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.net.toUri
import com.ferlagod.musika.domain.model.LocalTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileNotFoundException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Acceso a los archivos de audio de la biblioteca.
 *
 * Con Scoped Storage la app puede leer los audios por su ruta, pero para modificarlos necesita
 * pasar por su URI de MediaStore (con el permiso que concede el usuario). Por eso las ediciones se
 * hacen sobre una copia temporal que luego se vuelca entera sobre el original.
 */
@Singleton
class AudioFileAccess @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val tempDir get() = File(context.cacheDir, "tag-edit").apply { mkdirs() }

    /** Ruta absoluta del archivo (`/storage/emulated/0/Music/...`). */
    @Suppress("DEPRECATION")
    fun absoluteFile(track: LocalTrack): File {
        val root = if (track.volumeName == VOLUME_PRIMARY) {
            Environment.getExternalStorageDirectory()
        } else {
            File("/storage", track.volumeName.uppercase())
        }
        return File(File(root, track.relativePath), track.displayName)
    }

    /** Extensión en minúsculas: JAudioTagger elige el formato por ella. */
    fun extension(track: LocalTrack): String = track.displayName.substringAfterLast('.', "").lowercase()

    /**
     * Copia el audio a la caché conservando la extensión. El nombre es único: el editor y el
     * completado en lote pueden abrir la misma pista a la vez sin pisarse (ni borrarse) la copia.
     */
    fun copyToTemp(track: LocalTrack): File {
        val target = File.createTempFile("${track.id}-", ".${extension(track)}", tempDir)
        val input = context.contentResolver.openInputStream(track.contentUri.toUri())
            ?: throw FileNotFoundException(track.contentUri)
        input.use { src -> target.outputStream().use { src.copyTo(it) } }
        return target
    }

    /**
     * Sustituye el contenido del original por [source].
     * @throws SecurityException si no hay permiso de escritura sobre la URI.
     */
    fun writeBack(track: LocalTrack, source: File) {
        overwrite(track.contentUri.toUri(), source)
    }

    /**
     * Vuelca [source] sobre [uri]. Abrir con «wt» ya trunca el original: si la copia se corta a
     * medias (error de E/S puntual) se reintenta una vez, porque la única versión completa es
     * [source] y quien llama la borra al terminar. Un SecurityException salta al abrir, antes de
     * truncar nada, y no se reintenta.
     */
    private fun overwrite(uri: Uri, source: File) {
        var attempt = 0
        while (true) {
            val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw FileNotFoundException(uri.toString())
            try {
                output.use { dst -> source.inputStream().use { it.copyTo(dst) } }
                return
            } catch (e: java.io.IOException) {
                if (++attempt >= 2) throw e
            }
        }
    }

    /**
     * Documento SAF del audio dentro de la carpeta concedida [tree], o null si el archivo queda
     * fuera de ella. Se construye a partir de la ruta, sin listar carpetas.
     */
    fun documentInTree(track: LocalTrack, tree: Uri): Uri? {
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return null
        val root = if (track.volumeName == VOLUME_PRIMARY) "primary" else track.volumeName.uppercase()
        val docId = "$root:${track.relativePath}${track.displayName}"
        val base = treeDocId.trimEnd('/')
        // «primary:Music» abarca «primary:Music/...» pero no «primary:Musica/...»
        if (docId != base && !docId.startsWith(if (base.endsWith(':')) base else "$base/")) return null
        return DocumentsContract.buildDocumentUriUsingTree(tree, docId)
    }

    /** Como [writeBack], pero a través de la carpeta concedida. Devuelve false si queda fuera. */
    fun writeBackViaTree(track: LocalTrack, source: File, tree: Uri): Boolean {
        val doc = documentInTree(track, tree) ?: return false
        overwrite(doc, source)
        return true
    }

    fun deleteTemp(file: File) {
        file.delete()
    }

    /** Pide a MediaStore que vuelva a leer los archivos (etiquetas, duración, carátula...). */
    suspend fun scan(files: List<File>) {
        if (files.isEmpty()) return
        val paths = files.map { it.absolutePath }.toTypedArray()
        withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine { cont ->
                var pending = paths.size
                MediaScannerConnection.scanFile(context, paths, null) { _, _ ->
                    pending--
                    if (pending == 0 && cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    companion object {
        const val VOLUME_PRIMARY = "external_primary"
    }
}
