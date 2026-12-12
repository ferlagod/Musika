package com.ferlagod.musika.ui.tags

import org.junit.Assert.assertEquals
import org.junit.Test

class LrcStamperTest {

    @Test
    fun `marca la linea del cursor y salta a la siguiente`() {
        val text = "Primer verso\nSegundo verso"
        val (out, cursor) = LrcStamper.stamp(text, cursor = 3, positionMs = 12_345)
        assertEquals("[00:12.34]Primer verso\nSegundo verso", out)
        assertEquals(out.indexOf("Segundo"), cursor)
    }

    @Test
    fun `sustituye las marcas que ya tenia la linea`() {
        val text = "[00:01.00][00:30.00] Estribillo"
        val (out, _) = LrcStamper.stamp(text, cursor = 0, positionMs = 61_500)
        assertEquals("[01:01.50]Estribillo\n", out)
    }

    @Test
    fun `en la ultima linea anade un salto para seguir marcando`() {
        val (out, cursor) = LrcStamper.stamp("Fin", cursor = 3, positionMs = 0)
        assertEquals("[00:00.00]Fin\n", out)
        assertEquals(out.length, cursor)
    }

    @Test
    fun `formato con minutos de mas de dos cifras`() {
        assertEquals("[125:00.00]", LrcStamper.format(125 * 60_000L))
    }
}
