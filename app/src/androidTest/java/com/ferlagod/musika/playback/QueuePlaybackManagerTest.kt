package com.ferlagod.musika.playback

import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ferlagod.musika.data.local.db.MusikaDatabase
import com.ferlagod.musika.data.playback.LongTrackPositions
import com.ferlagod.musika.data.repository.QueueRepositoryImpl
import com.ferlagod.musika.domain.model.Album
import com.ferlagod.musika.domain.model.Artist
import com.ferlagod.musika.domain.model.Genre
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.MusicFolder
import com.ferlagod.musika.domain.playback.PlayTracksResult
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.PlayHistoryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/** El gestor de colas con un ExoPlayer y una base de datos (en memoria) de verdad, sin sonido. */
@RunWith(AndroidJUnit4::class)
class QueuePlaybackManagerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.cacheDir, "queues-${UUID.randomUUID()}").apply { mkdirs() }
    private val db = Room.inMemoryDatabaseBuilder(context, MusikaDatabase::class.java).build()
    private val queues = QueueRepositoryImpl(context, db, db.queueDao())
    private val library = FakeLibrary()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var player: ExoPlayer
    private lateinit var manager: QueuePlaybackManager

    private val silence = File(dir, "silencio.wav").apply { writeBytes(wav(seconds = 20)) }
    private val all = (1L..5L).map { track(it) }

    @Before
    fun setUp() = onMain {
        player = ExoPlayer.Builder(context).build().apply { volume = 0f }
        val history = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(PlayHistoryRepository::class.java)) { _, m, _ ->
            error("No se espera ${m.name}")
        } as PlayHistoryRepository
        val store = PreferenceDataStoreFactory.create { File(dir, "t.preferences_pb") }
        manager = QueuePlaybackManager(queues, library, history, LongTrackPositions(store), scope)
    }

    @After
    fun tearDown() {
        onMain {
            scope.cancel()
            player.release()
        }
        db.close()
        dir.deleteRecursively()
    }

    @Test
    fun restoresTheActiveQueueWhereItWasLeftAndPaused() = onMain {
        library.tracks.value = all
        val id = queues.createQueue("A", listOf(1, 2, 3))!!
        queues.savePlaybackState(id, 1, 5_000)
        manager.attach(player, scope)
        until("cola cargada") { ids() == listOf(1L, 2L, 3L) }
        assertEquals(1, player.currentMediaItemIndex)
        assertEquals(5_000L, player.currentPosition)
        assertFalse(player.playWhenReady)
    }

    @Test
    fun missingTracksSurviveEditsAndComeBack() = onMain {
        library.tracks.value = all.filter { it.id != 2L }
        val id = queues.createQueue("A", listOf(1, 2, 3))!!
        queues.savePlaybackState(id, 2, 4_000)
        manager.attach(player, scope)
        until("cola sin la que falta") { ids() == listOf(1L, 3L) }
        player.addMediaItem(all[3].toMediaItem())
        until("guardada con la que falta") { queues.getQueue(id)!!.trackIds == listOf(1L, 2L, 3L, 4L) }
        assertEquals(2, queues.getQueue(id)!!.currentIndex)

        library.tracks.value = all
        until("vuelve a su sitio") { ids() == listOf(1L, 2L, 3L, 4L) }
        assertEquals(3L, currentId())
        assertEquals(4_000L, player.currentPosition)
    }

    @Test
    fun queueIsNotOverwrittenWhileTheLibraryIsUnavailable() = onMain {
        val id = queues.createQueue("A", listOf(1, 2, 3))!!
        queues.savePlaybackState(id, 1, 5_000)
        manager.attach(player, scope)
        delay(800) // más que la espera con la que se guardan los cambios
        assertEquals(listOf(1L, 2L, 3L), queues.getQueue(id)!!.trackIds)
        library.tracks.value = all
        until("se carga al aparecer la biblioteca") { ids() == listOf(1L, 2L, 3L) }
        assertEquals(2L, currentId())
        assertEquals(5_000L, player.currentPosition)
    }

    @Test
    fun switchingQueuesKeepsEachPosition() = onMain {
        library.tracks.value = all
        val a = queues.createQueue("A", listOf(1, 2, 3))!!
        manager.attach(player, scope)
        until("A cargada") { ids() == listOf(1L, 2L, 3L) }
        player.seekTo(2, 7_000)
        assertEquals(PlayTracksResult.SUCCESS, manager.playInNewQueue(listOf(4, 5), 1))
        player.pause()
        assertEquals(5L, currentId())
        assertEquals(2, queues.getQueue(a)!!.currentIndex)
        assertEquals(7_000L, queues.getQueue(a)!!.positionMs)
        manager.activate(a, play = false)
        assertEquals(3L, currentId())
        assertEquals(7_000L, player.currentPosition)
    }

    @Test
    fun emptyingAQueueGoesBackToThePreviousOne() = onMain {
        library.tracks.value = all
        val a = queues.createQueue("A", listOf(1, 2, 3))!!
        manager.attach(player, scope)
        until("A cargada") { ids() == listOf(1L, 2L, 3L) }
        player.seekTo(1, 3_000)
        manager.playInNewQueue(listOf(4), 0)
        player.pause()
        player.removeMediaItem(0)
        until("vuelve A") { ids() == listOf(1L, 2L, 3L) }
        assertEquals(2L, currentId())
        assertEquals(listOf(a), queues.observeQueues().first().map { it.id })
    }

    @Test
    fun damagedTrackInAPausedQueueIsSkippedWithoutPlaying() = onMain {
        library.tracks.value = listOf(track(1, File(dir, "no-existe.wav"))) + all.drop(1)
        queues.createQueue("A", listOf(1, 2, 3))
        manager.attach(player, scope)
        until("salta a la siguiente") { currentId() == 2L }
        assertFalse(player.playWhenReady)
    }

    // ------------------------------------------------------------------ Apoyo

    private fun onMain(block: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.Main, block)

    private suspend fun until(what: String, condition: suspend () -> Boolean) {
        repeat(100) { if (condition()) return else delay(50) }
        throw AssertionError("No llegó: $what (reproductor: ${ids()}, actual ${currentId()})")
    }

    private fun ids() = (0 until player.mediaItemCount).mapNotNull { MediaIds.trackIdOf(player.getMediaItemAt(it).mediaId) }
    private fun currentId() = player.currentMediaItem?.mediaId?.let(MediaIds::trackIdOf)

    private fun track(id: Long, file: File = silence) = LocalTrack(
        id = id, contentUri = Uri.fromFile(file).toString(), title = "T$id", artist = "Artista", album = "Disco", albumArtist = null,
        albumId = 1, artistId = 1, genre = null, trackNumber = null, discNumber = null, year = null, durationMs = 20_000,
        sizeBytes = 1, mimeType = "audio/wav", displayName = "T$id.wav", relativePath = "Music/",
        volumeName = "external_primary", dateAddedEpochSec = 0, dateModifiedEpochSec = 0,
    )

    /** PCM mono de 8 bits a 8 kHz, en silencio. */
    private fun wav(seconds: Int): ByteArray {
        val size = 8_000 * seconds
        return ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray()).putInt(16)
            putShort(1).putShort(1).putInt(8_000).putInt(8_000).putShort(1).putShort(8)
            put("data".toByteArray()).putInt(size)
            repeat(size) { put(0x80.toByte()) }
        }.array()
    }

    private class FakeLibrary : LibraryRepository {
        val tracks = MutableStateFlow<List<LocalTrack>>(emptyList())
        override fun observeTracks(): Flow<List<LocalTrack>> = tracks
        override fun observeAllTracks(): Flow<List<LocalTrack>> = tracks
        override fun observeAlbums(): Flow<List<Album>> = emptyFlow()
        override fun observeArtists(): Flow<List<Artist>> = emptyFlow()
        override fun observeGenres(): Flow<List<Genre>> = emptyFlow()
        override fun observeFolderTree(): Flow<List<MusicFolder>> = emptyFlow()
        override suspend fun getTracksByIds(ids: List<Long>): List<LocalTrack> =
            tracks.value.associateBy { it.id }.let { byId -> ids.mapNotNull(byId::get) }
        override suspend fun getAllTracks(): List<LocalTrack> = tracks.value
        override suspend fun refresh() = Unit
    }
}
