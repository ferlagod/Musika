package com.ferlagod.musika.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadNamingTest {
    @Test
    fun `nombre de archivo sin caracteres prohibidos`() {
        assertEquals("AC_DC - What_ Why.m4a", DownloadStorage.fileName("AC/DC", "What? Why", "m4a"))
    }

    @Test
    fun `lee el tamano total de Content-Range`() {
        assertEquals(4567L, DownloadWorker.parseTotal("bytes 0-1023/4567"))
        assertNull(DownloadWorker.parseTotal("bytes 0-1023/*"))
        assertNull(DownloadWorker.parseTotal(null))
    }
}
