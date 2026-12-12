package com.ferlagod.musika.data.importer

import com.ferlagod.musika.data.discover.MusicMatching
import com.ferlagod.musika.domain.model.LocalTrack
import java.net.URLDecoder
import java.nio.charset.Charset

/** Una entrada de una lista M3U: la ruta tal cual y, si la hay, la información de `#EXTINF`. */
data class M3uEntry(val path: String, val artist: String? = null, val title: String? = null, val durationSec: Int? = null)

/**
 * Lector de listas M3U / M3U8 (las que exporta Musicolet y casi cualquier reproductor).
 * Acepta rutas absolutas, relativas, `file://` y separadores de Windows.
 */
object M3uParser {

    private val extInf = Regex("""^#EXTINF:\s*(-?\d+)[^,]*,(.*)$""", RegexOption.IGNORE_CASE)

    /** Los .m3u8 son UTF-8; los .m3u antiguos a veces Windows-1252. Si el UTF-8 no cuadra, se prueba este. */
    fun decode(bytes: ByteArray): String {
        val utf8 = String(bytes, Charsets.UTF_8)
        val text = if ('\uFFFD' in utf8) String(bytes, Charset.forName("windows-1252")) else utf8
        return text.removePrefix("\uFEFF")
    }

    fun parse(text: String): List<M3uEntry> {
        val out = ArrayList<M3uEntry>()
        var pending: M3uEntry? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#")) {
                extInf.matchEntire(line)?.let { m ->
                    val info = m.groupValues[2].trim()
                    val sep = info.indexOf(" - ")
                    pending = M3uEntry(
                        path = "",
                        artist = if (sep > 0) info.substring(0, sep).trim() else null,
                        title = (if (sep > 0) info.substring(sep + 3) else info).trim().ifEmpty { null },
                        durationSec = m.groupValues[1].toIntOrNull()?.takeIf { it > 0 },
                    )
                }
                continue
            }
            out += (pending ?: M3uEntry("")).copy(path = cleanPath(line))
            pending = null
        }
        return out
    }

    private fun cleanPath(raw: String): String {
        var p = raw.replace('\\', '/')
        if (p.startsWith("file:", ignoreCase = true)) {
            p = p.substringAfter(':').trimStart('/').let { "/$it" }
            p = runCatching { URLDecoder.decode(p.replace("+", "%2B"), "UTF-8") }.getOrDefault(p)
        }
        return p
    }
}

/**
 * Empareja las entradas de una M3U con la biblioteca, de la pista más segura a la menos:
 * ruta completa, final de la ruta (sirve para rutas relativas o de otro volumen), nombre de
 * archivo y, por último, artista + título de `#EXTINF`.
 */
class M3uMatcher(tracks: List<LocalTrack>) {

    private val byPath = HashMap<String, LocalTrack>()
    private val byName = HashMap<String, MutableList<LocalTrack>>()
    private val byTags = HashMap<String, MutableList<LocalTrack>>()

    init {
        for (t in tracks) {
            byPath[(t.relativePath + t.displayName).lowercase()] = t
            byName.getOrPut(t.displayName.lowercase()) { ArrayList() } += t
            byTags.getOrPut(tagKey(t.artistNames.first(), t.title)) { ArrayList() } += t
            byTags.getOrPut(tagKey(t.artist, t.title)) { ArrayList() } += t
        }
    }

    fun match(entry: M3uEntry): LocalTrack? {
        val segments = entry.path.split('/').filter { it.isNotEmpty() && it != "." && it != ".." }
        if (segments.isNotEmpty()) {
            // «/storage/emulated/0/Music/a.mp3», «../Music/a.mp3», «/storage/1234-ABCD/Music/a.mp3»...:
            // se prueba quitando carpetas del principio hasta que la ruta coincida con una de MediaStore.
            for (start in segments.indices) {
                byPath[segments.drop(start).joinToString("/").lowercase()]?.let { return it }
            }
            byName[segments.last().lowercase()]?.let { return pick(it, entry) }
        }
        if (entry.title != null) {
            val candidates = byTags[tagKey(entry.artist.orEmpty(), entry.title)]
                ?: if (entry.artist == null) null else byTags[tagKey("", entry.title)]
            candidates?.let { return pick(it, entry) }
        }
        return null
    }

    /** Si hay varias con el mismo nombre, la de duración más parecida a la de `#EXTINF`. */
    private fun pick(candidates: List<LocalTrack>, entry: M3uEntry): LocalTrack {
        val seconds = entry.durationSec ?: return candidates.first()
        return candidates.minBy { kotlin.math.abs(it.durationMs / 1000 - seconds) }
    }

    private fun tagKey(artist: String, title: String) = MusicMatching.normalize(artist) + "|" + MusicMatching.normalize(title)
}

/**
 * Escritor de listas M3U extendidas (UTF-8, `#EXTINF` con duración, artista y título) con rutas
 * absolutas, para que Musicolet, Poweramp o un PC con la misma tarjeta las abran tal cual.
 */
object M3uWriter {

    fun write(tracks: List<LocalTrack>): String = buildString {
        append("#EXTM3U\n")
        for (t in tracks) {
            val seconds = if (t.durationMs > 0) t.durationMs / 1000 else -1
            append("#EXTINF:").append(seconds).append(',').append(oneLine(t.artist)).append(" - ").append(oneLine(t.title)).append('\n')
            append(absolutePath(t)).append('\n')
        }
    }

    /**
     * Ruta absoluta del archivo: `external_primary` → `/storage/emulated/0/...`; una tarjeta SD
     * (volumen `1234-abcd`) → `/storage/1234-ABCD/...`, como la monta Android.
     */
    fun absolutePath(t: LocalTrack): String {
        val root = if (t.volumeName == "external_primary" || t.volumeName == "external") {
            "/storage/emulated/0/"
        } else {
            "/storage/${t.volumeName.uppercase()}/"
        }
        val folder = t.relativePath.trim('/').let { if (it.isEmpty()) "" else "$it/" }
        return root + folder + t.displayName
    }

    private fun oneLine(s: String) = s.replace('\n', ' ').replace('\r', ' ')
}
