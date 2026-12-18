package com.ferlagod.musika.data.download

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class Mp4NormalizerTest {

    private fun box(type: String, payload: ByteArray): ByteArray =
        ByteBuffer.allocate(8 + payload.size).putInt(8 + payload.size).put(type.toByteArray()).put(payload).array()

    private fun largeMdat(payload: ByteArray): ByteArray =
        ByteBuffer.allocate(16 + payload.size).putInt(1).put("mdat".toByteArray()).putLong(16L + payload.size).put(payload).array()

    private fun co64(vararg offsets: Long): ByteArray {
        val b = ByteBuffer.allocate(8 + 8 * offsets.size).putInt(0).putInt(offsets.size)
        offsets.forEach { b.putLong(it) }
        return box("co64", b.array())
    }

    private fun moov(vararg offsets: Long) =
        box("moov", box("trak", box("mdia", box("minf", box("stbl", co64(*offsets))))))

    private val audio = ByteArray(100) { it.toByte() }
    private val ftyp = box("ftyp", "M4A isom".toByteArray())

    @Test
    fun `moov al final - convierte mdat y co64 sin mover el audio`() {
        val input = ftyp + largeMdat(audio) + moov(ftyp.size + 16L, ftyp.size + 66L)
        val out = Mp4Normalizer.normalize(input)
        val buf = ByteBuffer.wrap(out)
        // free(8) + mdat de 32 bits justo después de ftyp, el audio empieza en el mismo byte
        assertEquals(8, buf.getInt(ftyp.size))
        assertEquals("free", String(out, ftyp.size + 4, 4))
        assertEquals("mdat", String(out, ftyp.size + 12, 4))
        assertEquals(8 + audio.size, buf.getInt(ftyp.size + 8))
        assertArrayEquals(audio, out.copyOfRange(ftyp.size + 16, ftyp.size + 16 + audio.size))
        // stco con los mismos offsets y moov 8 bytes más pequeño
        val stco = String(out, Charsets.ISO_8859_1).indexOf("stco")
        assertTrue(stco > 0)
        assertEquals(2, buf.getInt(stco + 8))
        assertEquals(ftyp.size + 16, buf.getInt(stco + 12))
        assertEquals(ftyp.size + 66, buf.getInt(stco + 16))
        assertEquals(input.size - 8, out.size)
        val moovStart = ftyp.size + 16 + audio.size
        assertEquals(out.size - moovStart, buf.getInt(moovStart))
    }

    @Test
    fun `moov antes del audio - rellena con free para no cambiar offsets`() {
        val input = ftyp + moov(500L, 600L, 700L) + largeMdat(audio)
        val out = Mp4Normalizer.normalize(input)
        assertEquals(input.size, out.size)
        val text = String(out, Charsets.ISO_8859_1)
        assertTrue("stco" in text)
        assertEquals(input.size - audio.size - 4, text.lastIndexOf("mdat"))
        assertArrayEquals(audio, out.copyOfRange(out.size - audio.size, out.size))
    }

    @Test
    fun `archivo sin esa forma se devuelve igual`() {
        val input = ftyp + box("mdat", audio)
        assertArrayEquals(input, Mp4Normalizer.normalize(input))
    }

    @Test
    fun `quita las cajas de Samsung de udta y conserva meta`() {
        val vendor = box("SDLN", "SEQ_PLAY".toByteArray()) + box("smrd", "TRUEBLUE".toByteArray())
        val meta = box("meta", ByteArray(12))
        val udta = box("udta", vendor + meta)
        val moov = box("moov", box("mvhd", ByteArray(4)) + udta + box("trak", box("mdia", box("minf", box("stbl", co64(ftyp.size + 16L))))))
        val out = Mp4Normalizer.normalize(ftyp + largeMdat(audio) + moov)
        val text = String(out, Charsets.ISO_8859_1)
        assertTrue("SDLN" !in text && "smrd" !in text)
        val udtaAt = text.indexOf("udta") - 4
        assertEquals(8 + meta.size, ByteBuffer.wrap(out).getInt(udtaAt))
        assertEquals("meta", String(out, udtaAt + 12, 4))
    }

    @Test
    fun `udta sin meta desaparece`() {
        val udta = box("udta", box("SDLN", "SEQ_PLAY".toByteArray()))
        val moov = box("moov", udta + box("trak", box("mdia", box("minf", box("stbl", co64(ftyp.size + 16L)))))) 
        val out = Mp4Normalizer.normalize(ftyp + largeMdat(audio) + moov)
        assertTrue("udta" !in String(out, Charsets.ISO_8859_1))
    }
}
