package com.ferlagod.musika.data.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.data.discover.MusicMatching
import com.ferlagod.musika.domain.repository.FavoritesRepository
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.PlaylistRepository
import com.ferlagod.musika.domain.repository.QueueRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** A dónde va el contenido de cada archivo importado. */
enum class ImportTarget { LIKES, PLAYLIST, QUEUE }

/** Resultado de leer un archivo, antes de importarlo: el usuario puede cambiar [target]. */
data class ImportPreview(
    val uri: String,
    val name: String,
    val target: ImportTarget,
    val total: Int,
    val trackIds: List<Long>,
    /** Algunas entradas sin pareja, para enseñarlas como ejemplo. */
    val unmatchedSample: List<String>,
    val error: Boolean = false,
) {
    val matched: Int get() = trackIds.size
}

data class ImportResult(val liked: Int, val playlists: Int, val queues: Int, val queuesRejected: Int)

/** Importa listas M3U (exportadas desde Musicolet u otro reproductor) a Me gusta, listas o colas. */
@Singleton
class M3uImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val library: LibraryRepository,
    private val favorites: FavoritesRepository,
    private val playlists: PlaylistRepository,
    private val queues: QueueRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    suspend fun preview(uris: List<Uri>): List<ImportPreview> = withContext(io) {
        val matcher = M3uMatcher(library.getAllTracks())
        uris.map { uri ->
            val name = displayName(uri)?.substringBeforeLast('.')?.trim().orEmpty().ifEmpty { "Lista" }
            val entries = runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("sin datos")
                M3uParser.parse(M3uParser.decode(bytes))
            }.getOrNull()
            if (entries == null) return@map ImportPreview(uri.toString(), name, guessTarget(name), 0, emptyList(), emptyList(), error = true)
            val ids = ArrayList<Long>()
            val missing = ArrayList<String>()
            for (e in entries) {
                val t = matcher.match(e)
                if (t != null) ids += t.id
                else if (missing.size < 5) missing += e.title?.let { listOfNotNull(e.artist, it).joinToString(" - ") } ?: e.path.substringAfterLast('/')
            }
            ImportPreview(uri.toString(), name, guessTarget(name), entries.size, ids, missing)
        }
    }

    suspend fun apply(previews: List<ImportPreview>): ImportResult = withContext(io) {
        var liked = 0; var lists = 0; var queued = 0; var rejected = 0
        for (p in previews) {
            if (p.error || p.trackIds.isEmpty()) continue
            when (p.target) {
                ImportTarget.LIKES -> {
                    val ids = p.trackIds.distinct()
                    favorites.setLiked(ids, liked = true)
                    liked += ids.size
                }
                ImportTarget.PLAYLIST -> { playlists.upsert(p.name, p.trackIds); lists++ }
                ImportTarget.QUEUE -> if (queues.createQueue(p.name, p.trackIds) != null) queued++ else rejected++
            }
        }
        ImportResult(liked, lists, queued, rejected)
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    companion object {
        /** «Favoritos», «Favourites», «Me gusta»… van a Me gusta; «Cola…» / «Queue…» a una cola; el resto a lista. */
        fun guessTarget(name: String): ImportTarget {
            val n = MusicMatching.normalize(name)
            return when {
                listOf("favorit", "favourit", "me gusta", "liked").any { it in n } -> ImportTarget.LIKES
                n.startsWith("cola") || n.startsWith("queue") -> ImportTarget.QUEUE
                else -> ImportTarget.PLAYLIST
            }
        }
    }
}
