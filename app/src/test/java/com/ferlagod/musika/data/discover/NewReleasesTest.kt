package com.ferlagod.musika.data.discover

import com.ferlagod.musika.data.remote.MbArtistCredit
import com.ferlagod.musika.data.remote.MbReleaseGroupHit
import com.ferlagod.musika.testutil.testTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NewReleasesTest {
    private val from = LocalDate.of(2026, 9, 1)
    private val to = LocalDate.of(2026, 12, 21)

    private fun hit(title: String, artist: String, date: String?, type: String = "Album", secondary: List<String> = emptyList()) =
        MbReleaseGroupHit("id-$title", title, type, secondary, date, listOf(MbArtistCredit(artist)))

    @Test
    fun `se queda con lo nuevo de tus artistas y descarta directos, recopilatorios y lo que ya tienes`() {
        val hits = listOf(
            hit("Nuevo", "Saratoga", "2026-11-03"),
            hit("Directo", "Saratoga", "2026-10-01", secondary = listOf("Live")),
            hit("Grandes éxitos", "Saratoga", "2026-10-01", secondary = listOf("Compilation")),
            hit("Viejo", "Saratoga", "2025-01-10"),
            hit("Solo año", "Saratoga", "2026"),
            hit("Ajeno", "Saratoga Tribute Band", "2026-11-01"),
            hit("Ya lo tengo", "Zenobia", "2026-10-10"),
            hit("Single", "Zenobia", "2026-12-01", type = "Single"),
        )
        val library = listOf(testTrack(1, artist = "Zenobia", album = "Ya lo tengo"))
        val picked = NewReleases.select(NewReleases.fromMusicBrainz(hits), mapOf("Saratoga" to 1f, "Zenobia" to 0.5f), library, from, to)
        assertEquals(listOf("Nuevo", "Single"), picked.map { it.title })
        assertTrue(picked.first().artworkUrl!!.endsWith("/release-group/id-Nuevo/front-250"))
    }

    @Test
    fun `agrupa los artistas en consultas`() {
        val qs = NewReleases.queries(List(25) { "A$it" } + "Guns \"N\" Roses", from, to)
        assertEquals(3, qs.size)
        assertTrue(qs[0].startsWith("(artist:\"A0\" OR "))
        assertTrue(qs[2].contains("artist:\"Guns N Roses\""))
        assertTrue(qs[0].contains("firstreleasedate:[2026-09-01 TO 2026-12-21]"))
    }
}
