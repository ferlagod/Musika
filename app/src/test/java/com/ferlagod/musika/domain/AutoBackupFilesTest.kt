package com.ferlagod.musika.domain

import com.ferlagod.musika.domain.backup.AutoBackupFiles
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class AutoBackupFilesTest {
    private fun day(d: Int) = AutoBackupFiles.name(LocalDateTime.of(2026, 12, d, 9, 5, 7))

    @Test
    fun `el nombre lleva fecha y hora`() = assertEquals("musika-auto-2026-12-03-090507.json", day(3))

    @Test
    fun `solo sobran las propias mas antiguas`() {
        val others = listOf("musika-copia-2020-01-01.json", "musika-auto-2020-01-01-000000 (1).json", "notas.json", "x-musika-auto-2020-01-01-000000.json")
        assertEquals(listOf(day(2), day(1)), AutoBackupFiles.toDelete((1..5).map(::day).shuffled() + others, keep = 3))
        assertEquals(emptyList<String>(), AutoBackupFiles.toDelete((1..3).map(::day) + others, keep = 3))
    }
}
