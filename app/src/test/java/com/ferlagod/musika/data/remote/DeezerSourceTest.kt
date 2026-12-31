package com.ferlagod.musika.data.remote

import com.ferlagod.musika.data.discover.NewReleases
import com.ferlagod.musika.data.remote.DeezerSource.Companion.toCandidate
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

class DeezerSourceTest {
    private val api = mockk<DeezerApi>()
    private val ids = mockk<RemoteArtistIds>()
    private val source = DeezerSource(api, ids)

    private fun album(title: String, type: String = "album", date: String = "2026-11-03") = DzAlbum(1, title, date, type, "c")

    @Test
    fun `entre homonimos elige el nombre exacto con mas seguidores`() {
        val found = listOf(DzArtist(1, "Extremoduro", 110_516), DzArtist(2, "MAREA", 85), DzArtist(3, "Marea", 53_198), DzArtist(4, "La Marea", 90_000))
        assertEquals(3L, DeezerSource.bestMatch("marea", found)?.id)
        assertNull(DeezerSource.bestMatch("Otro", found))
    }

    @Test
    fun `descarta directos, reediciones y recopilatorios, pero no los titulos que solo llevan la palabra`() {
        listOf("Vuelta (Live)", "Live at Wembley", "Gira - Live 2026", "En directo", "Clásico (2026 Remaster)", "Éxito (Remix)").forEach {
            assertNull(it, album(it).toCandidate("A"))
        }
        assertNull(album("Lo mejor", type = "compile").toCandidate("A"))
        listOf("Live Forever", "Alive", "Nuevo").forEach { assertEquals(it, album(it).toCandidate("A")?.title) }
    }

    @Test
    fun `sus discos pasan por el mismo filtro de novedades`() {
        val c = listOf(album("Nuevo"), album("Viejo", date = "2020-01-01")).mapNotNull { it.toCandidate("Marea") }
        val picked = NewReleases.select(c, mapOf("Marea" to 1f), emptyList(), LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 21))
        assertEquals(listOf("Nuevo" to "c"), picked.map { it.title to it.artworkUrl })
    }

    @Test
    fun `los parecidos van de mas a menos y el error con codigo 200 se detecta`() = runTest {
        coEvery { ids.get(any(), any(), any()) } returns "7"
        coEvery { api.related("7", any()) } returns DzList(listOf(DzArtist(1, "A"), DzArtist(2, "B")))
        val similar = source.similar("X")
        assertEquals(listOf("A", "B"), similar.map { it.first })
        assertTrue(similar[0].second > similar[1].second && similar[1].second > 0f)

        coEvery { api.related("7", any()) } returns DzList(error = DzError(4, "Quota limit exceeded"))
        assertTrue(runCatching { source.similar("X") }.exceptionOrNull() is IOException)
        coVerify(exactly = 3) { api.related("7", any()) }
    }

    @Test
    fun `lee la respuesta de error de Deezer`() {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
        val r = json.decodeFromString<DzList<DzArtist>>("""{"error":{"type":"Exception","message":"Quota limit exceeded","code":4}}""")
        assertEquals(4, r.error?.code)
    }
}
