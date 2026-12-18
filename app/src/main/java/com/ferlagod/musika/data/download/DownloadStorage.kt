package com.ferlagod.musika.data.download

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.ferlagod.musika.data.local.file.AudioFileAccess
import com.ferlagod.musika.data.local.file.JAudioTaggerSetup
import com.ferlagod.musika.domain.model.TrackMetadata
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.images.AndroidArtwork
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Etiquetado del archivo descargado y guardado en `Music/<Artista>/` (ver [ArtistFolders]). */
@Singleton
class DownloadStorage @Inject constructor(
    @ApplicationContext private val context: Context,
    private val http: OkHttpClient,
    private val files: AudioFileAccess,
) {
    val workDir: File get() = File(context.cacheDir, "downloads").apply { mkdirs() }

    /** Escribe título, artista, álbum... y la carátula. Los fallos de etiquetado no son fatales. */
    fun tag(file: File, meta: TrackMetadata, artwork: ByteArray?): Boolean = runCatching {
        JAudioTaggerSetup.ensure()
        val audio = AudioFileIO.read(file)
        val tag = audio.tagOrCreateAndSetDefault
        fun set(key: FieldKey, value: Any?) {
            val text = value?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) tag.setField(key, text)
        }
        set(FieldKey.TITLE, meta.title)
        set(FieldKey.ARTIST, meta.artist)
        set(FieldKey.ALBUM, meta.album)
        set(FieldKey.ALBUM_ARTIST, meta.albumArtist)
        set(FieldKey.YEAR, meta.year)
        set(FieldKey.TRACK, meta.trackNumber)
        set(FieldKey.DISC_NO, meta.discNumber)
        set(FieldKey.GENRE, meta.genre)
        if (artwork != null) {
            tag.setField(
                AndroidArtwork().apply {
                    binaryData = artwork
                    mimeType = "image/jpeg"
                    pictureType = 3 // portada delantera
                    description = ""
                },
            )
        }
        audio.commit()
        true
    }.onFailure { android.util.Log.w("DownloadStorage", "Etiquetado fallido: ${file.name}", it) }.getOrDefault(false)

    /**
     * Vuelve a leer [file] y confirma que lleva el título y el artista de [meta] (y la carátula, si
     * se escribió una). `tag()` puede devolver true y aun así dejar el archivo sin etiquetas
     * legibles si el contenedor no es el esperado: así no se publica una canción «sin nada».
     */
    fun hasTags(file: File, meta: TrackMetadata, withArtwork: Boolean): Boolean = runCatching {
        JAudioTaggerSetup.ensure()
        val tag = AudioFileIO.read(file).tag ?: return false
        tag.getFirst(FieldKey.TITLE).trim() == meta.title.trim() &&
            tag.getFirst(FieldKey.ARTIST).trim() == meta.artist.trim() &&
            (!withArtwork || tag.firstArtwork != null)
    }.onFailure { android.util.Log.w("DownloadStorage", "No se pudieron leer las etiquetas de ${file.name}", it) }
        .getOrDefault(false)

    /** Descarga la miniatura, la recorta cuadrada y la deja en JPEG de 600 px como máximo. */
    fun fetchArtwork(url: String?): ByteArray? {
        if (url.isNullOrBlank()) return null
        return runCatching {
            val bytes = http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) return null
                r.body.bytes()
            }
            val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val side = minOf(src.width, src.height)
            val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
            val target = minOf(side, 600)
            val scaled = if (target != side) Bitmap.createScaledBitmap(square, target, target, true) else square
            ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
                out.toByteArray()
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private val musicDir: File get() = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)

    /**
     * Subcarpeta de `Music/` para [artist]. Antes de crear una nueva se busca una existente
     * equivalente (mismo nombre sin tildes ni mayúsculas) para no duplicarla.
     */
    fun artistFolder(artist: String): String = ArtistFolders.resolve(artist, existingMusicFolders())

    /**
     * Carpetas que ya hay directamente dentro de `Music/`. Se listan en disco y, por si el sistema
     * no deja ver alguna, también se sacan de las rutas de los audios que conoce MediaStore.
     */
    private fun existingMusicFolders(): Set<String> {
        val found = linkedSetOf<String>()
        runCatching { musicDir.listFiles()?.filter { it.isDirectory }?.forEach { found += it.name } }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val prefix = "${Environment.DIRECTORY_MUSIC}/"
                context.contentResolver.query(
                    MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    arrayOf(MediaStore.Audio.Media.RELATIVE_PATH),
                    "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?", arrayOf("$prefix%"), null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val sub = c.getString(0)?.removePrefix(prefix)?.substringBefore('/')
                        if (!sub.isNullOrEmpty()) found += sub
                    }
                }
            }
        }
        return found
    }

    /**
     * Copia [file] a `Music/[folder]/` (creándola si no existe) y devuelve su URI de MediaStore.
     * En Android 10+ se usa una entrada pendiente para que ninguna app vea el archivo a medias.
     */
    fun publish(file: File, displayName: String, mimeType: String, folder: String): Uri {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) publishScoped(file, displayName, mimeType, folder) else publishLegacy(file, displayName, folder)
    }

    private fun publishScoped(file: File, displayName: String, mimeType: String, folder: String): Uri {
        val resolver = context.contentResolver
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$folder/")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IllegalStateException("MediaStore no creó el archivo")
        try {
            resolver.openOutputStream(uri, "w").use { out ->
                requireNotNull(out) { "No se pudo abrir $uri" }
                file.inputStream().use { it.copyTo(out) }
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        return uri
    }

    private fun publishLegacy(file: File, displayName: String, folder: String): Uri {
        val dir = File(musicDir, folder).apply { mkdirs() }
        var target = File(dir, displayName)
        var n = 1
        while (target.exists()) {
            target = File(dir, "${displayName.substringBeforeLast('.')} ($n).${displayName.substringAfterLast('.')}")
            n++
        }
        file.copyTo(target)
        return Uri.fromFile(target)
    }

    /** Pide a MediaStore que lea ya las etiquetas del archivo publicado. */
    suspend fun scan(uri: Uri, displayName: String, folder: String) {
        val path = if (uri.scheme == "file") File(uri.path!!) else File(File(musicDir, folder), actualName(uri) ?: displayName)
        files.scan(listOf(path))
    }

    /**
     * True si [file] no se puede leer o le falta el título o el artista: lo que dejaba una descarga
     * mal etiquetada. Si tiene ambos no se toca (pueden ser cambios hechos a mano en el editor).
     */
    fun lacksTags(file: File): Boolean = runCatching {
        JAudioTaggerSetup.ensure()
        val tag = AudioFileIO.read(file).tag
        tag == null || tag.getFirst(FieldKey.TITLE).isBlank() || tag.getFirst(FieldKey.ARTIST).isBlank()
    }.getOrDefault(true)

    /** Nombre real y ruta de un archivo publicado, para volver a escanearlo. */
    fun publishedFile(uri: Uri): Pair<String, File>? = runCatching {
        if (uri.scheme == "file") return File(uri.path!!).let { it.name to it }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val projection = arrayOf(MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.RELATIVE_PATH)
        context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return null
            val name = c.getString(0) ?: return null
            val relative = c.getString(1) ?: return null
            @Suppress("DEPRECATION")
            name to File(File(Environment.getExternalStorageDirectory(), relative), name)
        }
    }.getOrNull()

    /** MediaStore puede renombrar el archivo («(1)») si ya existía uno igual. */
    private fun actualName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    companion object {
        private val illegal = Regex("""[\\/:*?"<>|\u0000-\u001f]""")

        /** `Artista - Título.ext` sin caracteres prohibidos en nombres de archivo. */
        fun fileName(artist: String, title: String, extension: String): String {
            val base = "${artist.trim()} - ${title.trim()}".replace(illegal, "_").trim().take(150)
            return "$base.$extension"
        }
    }
}
