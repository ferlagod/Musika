package com.ferlagod.musika.data.download

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer

/**
 * Adapta el MP4 que escribe `MediaMuxer` a lo que JAudioTagger sabe etiquetar, sin tocar el audio:
 *
 * - `mdat` con tamaño de 64 bits → caja `free` de 8 bytes + `mdat` de 32 bits (mismos bytes).
 * - Tabla `co64` (offsets de 64 bits) → `stco`, recalculando el tamaño de las cajas padre.
 *   Si `moov` no es la última caja, se rellena con `free` lo que encoge para no mover el audio.
 * - Cajas propias del fabricante dentro de `moov/udta` (Samsung escribe `SDLN`, `smrd`, `smta`):
 *   JAudioTagger no sabe recorrerlas y se niega a etiquetar. Se quitan y se conserva `meta`, que es
 *   donde van las etiquetas.
 *
 * Si el archivo pasa de 4 GiB o no tiene esa forma, se devuelve tal cual.
 */
object Mp4Normalizer {

    private val containers = setOf("moov", "trak", "mdia", "minf", "stbl")

    private class Box(val type: String, val offset: Int, val headerSize: Int, val size: Int) {
        val end get() = offset + size
    }

    fun normalize(data: ByteArray): ByteArray =
        ByteArrayOutputStream(data.size + 64).also { normalizeTo(data, it) }.toByteArray()

    /**
     * Como [normalize], pero escribe directamente en [out]: no hace falta tener en memoria a la vez
     * el archivo original y una copia completa del resultado (importante con varias descargas).
     */
    fun normalizeTo(data: ByteArray, out: OutputStream) {
        val plan = plan(data)
        if (plan == null) {
            out.write(data)
            return
        }
        val (top, moov) = plan
        top.forEachIndexed { i, box ->
            when {
                box.type == "mdat" && box.headerSize == 16 -> {
                    out.write(header(8, "free"))
                    out.write(header(box.size - 8, "mdat"))
                    out.write(data, box.offset + 16, box.size - 16)
                }
                box.type == "moov" -> {
                    val saved = box.size - moov.size
                    val isLast = i == top.lastIndex
                    if (saved != 0 && !isLast && saved < 8) {
                        out.write(data, box.offset, box.size) // no cabe un `free`: se deja como estaba
                    } else {
                        out.write(moov)
                        if (saved != 0 && !isLast) {
                            out.write(header(saved, "free"))
                            out.write(ByteArray(saved - 8))
                        }
                    }
                }
                else -> out.write(data, box.offset, box.size)
            }
        }
    }

    /** Extensiones con contenedor MP4 que se pueden normalizar. */
    fun isMp4(file: File): Boolean = file.extension.lowercase() in setOf("m4a", "mp4", "m4b")

    /** Normaliza [file] en el sitio (el audio no cambia). */
    fun normalizeFile(file: File) {
        val bytes = file.readBytes()
        file.outputStream().buffered().use { normalizeTo(bytes, it) }
    }

    /** Cajas de primer nivel y `moov` reconstruida, o null si el archivo no tiene la forma esperada. */
    private fun plan(data: ByteArray): Pair<List<Box>, ByteArray>? {
        val top = parse(data, 0, data.size) ?: return null
        if (top.none { it.type == "mdat" }) return null
        val moovBox = top.singleOrNull { it.type == "moov" } ?: return null
        val moov = rebuild(data, moovBox) ?: return null
        return top to moov
    }

    private fun parse(data: ByteArray, start: Int, end: Int): List<Box>? {
        val boxes = mutableListOf<Box>()
        var off = start
        val buf = ByteBuffer.wrap(data)
        while (off + 8 <= end) {
            var size = buf.getInt(off).toLong() and 0xffffffffL
            val type = String(data, off + 4, 4, Charsets.ISO_8859_1)
            var header = 8
            when (size) {
                1L -> {
                    if (off + 16 > end) return null
                    size = buf.getLong(off + 8)
                    header = 16
                }
                0L -> size = (end - off).toLong()
            }
            if (size < header || off + size > end || size > Int.MAX_VALUE) return null
            boxes += Box(type, off, header, size.toInt())
            off += size.toInt()
        }
        return boxes
    }

    private fun rebuild(data: ByteArray, box: Box): ByteArray? {
        return when (box.type) {
        in containers -> {
            val children = parse(data, box.offset + box.headerSize, box.end) ?: return null
            val payload = ByteArrayOutputStream()
            for (child in children) {
                if (box.type == "moov" && child.type == "udta") {
                    payload.write(cleanUdta(data, child) ?: continue)
                } else {
                    payload.write(rebuild(data, child) ?: return null)
                }
            }
            header(8 + payload.size(), box.type) + payload.toByteArray()
        }
        "co64" -> {
            val buf = ByteBuffer.wrap(data)
            val count = buf.getInt(box.offset + 12)
            val body = ByteBuffer.allocate(8 + 4 * count)
            body.putInt(buf.getInt(box.offset + 8)) // versión y flags
            body.putInt(count)
            for (i in 0 until count) {
                val offset = buf.getLong(box.offset + 16 + 8 * i)
                if (offset > 0xffffffffL) return null
                body.putInt(offset.toInt())
            }
            header(8 + body.capacity(), "stco") + body.array()
        }
        else -> data.copyOfRange(box.offset, box.end)
        }
    }

    /** `udta` solo con sus cajas `meta`, o null si no queda ninguna (o no se puede leer). */
    private fun cleanUdta(data: ByteArray, udta: Box): ByteArray? {
        val metas = parse(data, udta.offset + udta.headerSize, udta.end)
            ?.filter { it.type == "meta" }
            ?.takeIf { it.isNotEmpty() } ?: return null
        val payload = ByteArrayOutputStream()
        metas.forEach { payload.write(data, it.offset, it.size) }
        return header(8 + payload.size(), "udta") + payload.toByteArray()
    }

    private fun header(size: Int, type: String): ByteArray =
        ByteBuffer.allocate(8).putInt(size).put(type.toByteArray(Charsets.ISO_8859_1)).array()
}
