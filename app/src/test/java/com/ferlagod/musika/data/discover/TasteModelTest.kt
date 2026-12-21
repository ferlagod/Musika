package com.ferlagod.musika.data.discover

import com.ferlagod.musika.domain.stats.PlayEvent
import com.ferlagod.musika.domain.stats.SkipEvent
import com.ferlagod.musika.testutil.testTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TasteModelTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 400 * day

    private fun plays(id: Long, n: Int, ageDays: Long = 1) = List(n) { PlayEvent(id, now - ageDays * day, 200_000) }

    @Test
    fun `lo que escuchas pesa mas que lo que solo ocupa espacio`() {
        val hoarded = List(40) { testTrack(it.toLong(), artist = "Acumulado") }
        val loved = testTrack(100, artist = "Escuchado")
        val taste = TasteModel.build(hoarded + loved, emptyList(), plays(100, 3), emptyList(), now)
        assertEquals("Escuchado", taste.artists.first().name)
    }

    @Test
    fun `favoritas y escuchas cuentan a la vez`() {
        val a = testTrack(1, artist = "Favorito")
        val b = testTrack(2, artist = "Muy escuchado")
        val c = testTrack(3, artist = "Nada")
        val taste = TasteModel.build(listOf(a, b, c), liked = listOf(a), plays = plays(2, 4), skips = emptyList(), now = now)
        val names = taste.artists.map { it.name }
        assertEquals(listOf("Muy escuchado", "Favorito", "Nada"), names)
        assertTrue(taste.artists.single { it.name == "Favorito" }.fromLikes)
        assertFalse(taste.artists.single { it.name == "Muy escuchado" }.fromLikes)
    }

    @Test
    fun `las escuchas antiguas pesan menos que las recientes`() {
        val old = testTrack(1, artist = "Antes")
        val recent = testTrack(2, artist = "Ahora")
        val taste = TasteModel.build(listOf(old, recent), emptyList(), plays(1, 4, ageDays = 180) + plays(2, 2), emptyList(), now)
        assertEquals("Ahora", taste.artists.first().name)
    }

    @Test
    fun `saltar canciones resta y lo oculto no aparece`() {
        val a = testTrack(1, artist = "Saltado")
        val b = testTrack(2, artist = "Normal")
        val c = testTrack(3, artist = "Oculto")
        val skips = List(5) { SkipEvent(1, now - day) }
        val taste = TasteModel.build(listOf(a, b, c), emptyList(), plays(1, 1) + plays(2, 1) + plays(3, 9), skips, now, isHidden = { it == "Oculto" })
        assertEquals(listOf("Normal"), taste.artists.map { it.name })
    }

    @Test
    fun `lo descubierto aqui y escuchado suma y su cancion es la semilla del mix`() {
        val found = testTrack(1, title = "Nueva", artist = "Descubierto")
        val other = testTrack(2, title = "Otra", artist = "Descubierto")
        val rival = testTrack(3, artist = "Rival")
        val hits = setOf(MusicMatching.trackKey("Nueva", "Descubierto"))
        val taste = TasteModel.build(listOf(found, other, rival), emptyList(), plays(1, 1) + plays(3, 2), emptyList(), now, discoverHits = hits)
        val top = taste.artists.first()
        assertEquals("Descubierto", top.name)
        assertEquals(1L, top.bestSong?.id)
    }

    @Test
    fun `generos segun lo que escuchas y sin marcadores basura`() {
        val tracks = listOf(
            testTrack(1, artist = "Iron Maiden", genre = "Heavy Metal"),
            testTrack(2, artist = "Lepoka", genre = "Folk Metal"),
            testTrack(3, artist = "Queen", genre = "Rock"),
            testTrack(4, artist = "Queen", genre = "Rock"),
            testTrack(5, artist = "Old Rip", genre = "(17)"),
            testTrack(6, artist = "Misc Band", genre = "Other"),
            testTrack(7, artist = "Unknown Band", genre = "<unknown>"),
        )
        val taste = TasteModel.build(tracks, emptyList(), plays(2, 3), emptyList(), now)
        assertEquals(listOf("Folk Metal", "Rock", "Heavy Metal"), taste.genres.map { it.name })
    }

    @Test
    fun `las semillas fijan las primeras y sortean el resto`() {
        val artists = List(30) { TasteModel.TasteArtist("A$it", 1f - it * 0.03f, false, null) }
        val runs = (1..20).map { seed -> TasteModel.pickSeeds(artists, 6, fixed = 2, pool = 20, random = Random(seed)) }
        runs.forEach { picked ->
            assertEquals(6, picked.size)
            assertEquals(listOf("A0", "A1"), picked.take(2).map { it.name })
            assertEquals(6, picked.map { it.name }.distinct().size)
            assertTrue(picked.drop(2).all { it.name.drop(1).toInt() in 2..21 })
        }
        assertTrue("El sorteo debería variar", runs.map { it.map { a -> a.name } }.distinct().size > 5)
    }

    @Test
    fun `reparto variado entre semillas`() {
        val merged = listOf("a", "b", "c", "d", "e").map { LibraryAnalyzer.MergedArtist(it, "S1", 1f) } +
            LibraryAnalyzer.MergedArtist("x", "S2", 0.5f)
        assertEquals(listOf("a", "b", "x", "c", "d", "e"), LibraryAnalyzer.diversify(merged, 2).map { it.name })
    }

    @Test
    fun `una semilla no aporta mas que su tope de parecidos`() {
        val similar = List(30) { "Art$it" to (1f - it * 0.01f) }
        val merged = LibraryAnalyzer.mergeSimilar(listOf(com.ferlagod.musika.domain.model.WeightedName("S", 1f) to similar), isOwned = { false })
        assertEquals(LibraryAnalyzer.PER_SEED, merged.size)
    }
}
