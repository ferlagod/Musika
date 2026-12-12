package com.ferlagod.musika.playback

import android.content.ComponentName
import android.graphics.BitmapFactory
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * Recorre el árbol de Android Auto contra el servicio real, igual que lo haría el coche.
 * Solo navega: no reproduce ni cambia la cola. Necesita música en el dispositivo.
 */
@RunWith(AndroidJUnit4::class)
class AutoBrowseTreeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var browser: MediaBrowser

    /** Media3 exige usar el navegador desde su hilo (el principal); la espera se hace fuera. */
    private fun <T> onMain(block: () -> ListenableFuture<T>): T {
        var future: ListenableFuture<T>? = null
        instrumentation.runOnMainSync { future = block() }
        return future!!.get(20, TimeUnit.SECONDS)
    }

    private fun children(id: String, pageSize: Int = 200): List<MediaItem> {
        val result: LibraryResult<com.google.common.collect.ImmutableList<MediaItem>> =
            onMain { browser.getChildren(id, 0, pageSize, null) }
        assertEquals("children($id)", LibraryResult.RESULT_SUCCESS, result.resultCode)
        return result.value.orEmpty()
    }

    @Before
    fun connect() {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        browser = onMain { MediaBrowser.Builder(context, token).buildAsync() }
    }

    @After
    fun release() {
        instrumentation.runOnMainSync { browser.release() }
    }

    @Test
    fun rootHasFourTabsWithListStyle() {
        val root = onMain { browser.getLibraryRoot(null) }
        assertEquals(MediaIds.ROOT, root.value!!.mediaId)
        assertEquals(
            MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            root.params!!.extras.getInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE),
        )
        val tabs = children(MediaIds.ROOT)
        assertEquals(listOf(MediaIds.RECENT, MediaIds.LIBRARY, MediaIds.FOLDERS, MediaIds.PLAYLISTS), tabs.map { it.mediaId })
        tabs.forEach {
            assertTrue(it.mediaMetadata.isBrowsable == true)
            assertNotNull("icono de ${it.mediaId}", it.mediaMetadata.artworkUri)
        }
        Log.i(TAG, "Pestañas: " + tabs.joinToString { "${it.mediaMetadata.title}" })
    }

    @Test
    fun albumsAreAGridWithReadableArtwork() {
        val library = children(MediaIds.LIBRARY)
        assertEquals(listOf(MediaIds.ALBUMS, MediaIds.ARTISTS, MediaIds.SONGS), library.map { it.mediaId })
        assertEquals(
            MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
            library.first().mediaMetadata.extras!!.getInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE),
        )
        val albums = children(MediaIds.ALBUMS)
        assertTrue("hay álbumes", albums.isNotEmpty())
        // El coche lee la carátula desde otro proceso: el proveedor debe devolver una imagen válida
        val withArt = albums.mapNotNull { it.mediaMetadata.artworkUri }.take(10)
        assertTrue("los álbumes llevan carátula", withArt.isNotEmpty())
        val decoded = withArt.count { uri ->
            runCatching { context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) } }.getOrNull() != null
        }
        Log.i(TAG, "Álbumes: ${albums.size}; carátulas decodificadas: $decoded/${withArt.size}")
        assertTrue("al menos una carátula se decodifica", decoded > 0)

        val tracks = children(albums.first().mediaId)
        assertTrue(tracks.isNotEmpty())
        tracks.forEach {
            assertTrue(it.mediaMetadata.isPlayable == true)
            assertEquals(albums.first().mediaId, MediaIds.contextOf(it.mediaId))
        }
    }

    @Test
    fun foldersLeadToPlayableTracksInContext() {
        var level = children(MediaIds.FOLDERS)
        assertTrue("hay carpetas o pistas", level.isNotEmpty())
        var depth = 0
        // Baja por la primera subcarpeta hasta encontrar pistas
        while (level.none { it.mediaMetadata.isPlayable == true } && depth < 10) {
            val folder = level.first { it.mediaMetadata.isBrowsable == true }
            Log.i(TAG, "Carpeta: ${folder.mediaMetadata.title} (${folder.mediaMetadata.subtitle})")
            level = children(folder.mediaId)
            depth++
        }
        val track = level.first { it.mediaMetadata.isPlayable == true }
        assertNotNull(MediaIds.folderOf(MediaIds.contextOf(track.mediaId)!!))
        Log.i(TAG, "Pista en carpeta: ${track.mediaMetadata.title}")
    }

    @Test
    fun recentAndPlaylistsTabsLoad() {
        val recent = children(MediaIds.RECENT)
        val playlists = children(MediaIds.PLAYLISTS)
        Log.i(TAG, "Recientes: ${recent.size} · Listas: ${playlists.size}")
        recent.filter { MediaIds.queueIdOf(it.mediaId) != null }.forEach { assertTrue(it.mediaMetadata.isPlayable == true) }
        playlists.firstOrNull()?.let { assertTrue(children(it.mediaId).isNotEmpty()) }
    }

    @Test
    fun systemRecentRootOffersAtMostTheActiveQueue() {
        val root = onMain { browser.getLibraryRoot(LibraryParams.Builder().setRecent(true).build()) }
        assertEquals(MediaIds.RECENT_ROOT, root.value!!.mediaId)
        assertTrue(children(MediaIds.RECENT_ROOT).size <= 1)
    }

    @Test
    fun searchFindsTracksByTitle() {
        val anyTrack = children(MediaIds.SONGS, pageSize = 1).single()
        val title = anyTrack.mediaMetadata.title.toString()
        onMain { browser.search(title, null) }
        val results = onMain { browser.getSearchResult(title, 0, 50, null) }.value.orEmpty()
        assertTrue("«$title» aparece en la búsqueda", results.any { MediaIds.trackIdOf(it.mediaId) == MediaIds.trackIdOf(anyTrack.mediaId) })
    }

    @Test
    fun shuffleAndRepeatButtonsArePublished() {
        var buttons = emptyList<androidx.media3.session.CommandButton>()
        instrumentation.runOnMainSync {
            assertTrue(browser.isSessionCommandAvailable(PlaybackCommands.TOGGLE_SHUFFLE))
            assertTrue(browser.isSessionCommandAvailable(PlaybackCommands.CYCLE_REPEAT))
            buttons = browser.mediaButtonPreferences
        }
        // «Me gusta» solo aparece si hay una pista cargada
        val actions = buttons.mapNotNull { it.sessionCommand?.customAction }.toSet()
        assertTrue(PlaybackCommands.TOGGLE_SHUFFLE.customAction in actions)
        assertTrue(PlaybackCommands.CYCLE_REPEAT.customAction in actions)
    }

    private companion object {
        const val TAG = "AutoBrowseTreeTest"
    }
}
