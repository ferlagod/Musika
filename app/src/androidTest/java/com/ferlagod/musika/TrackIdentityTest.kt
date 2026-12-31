package com.ferlagod.musika

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ferlagod.musika.data.library.PendingDeletions
import com.ferlagod.musika.data.library.TrackIdentity
import com.ferlagod.musika.data.local.db.MusikaDatabase
import com.ferlagod.musika.data.local.db.entity.LikedTrackEntity
import com.ferlagod.musika.data.local.db.entity.PlayEventEntity
import com.ferlagod.musika.data.playback.LongTrackPositions
import com.ferlagod.musika.domain.model.LocalTrack
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Simula restaurar la copia de Android en otro móvil, con una base de datos en memoria. */
@RunWith(AndroidJUnit4::class)
class TrackIdentityTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, MusikaDatabase::class.java).build()
    private val file = File(context.cacheDir, "test-${UUID.randomUUID()}.preferences_pb")
    private val store = PreferenceDataStoreFactory.create { file }
    private val pending = PendingDeletions(store)
    private val positions = LongTrackPositions(store)
    private val identity = TrackIdentity(context, db, store, pending, positions)

    @After
    fun close() {
        db.close()
        file.delete()
    }

    private fun track(id: Long, title: String) = LocalTrack(
        id = id, contentUri = "content://x/$id", title = title, artist = "Artista", album = "Disco", albumArtist = null,
        albumId = 1, artistId = 1, genre = null, trackNumber = null, discNumber = null, year = null, durationMs = 180_000,
        sizeBytes = 1, mimeType = "audio/mpeg", displayName = "$title.mp3", relativePath = "Music/",
        volumeName = "external_primary", dateAddedEpochSec = 0, dateModifiedEpochSec = 0,
    )

    @Test
    fun otherPhoneKeepsEverythingLinked() = runBlocking {
        db.likedTrackDao().insertAll(listOf(LikedTrackEntity(1, 100), LikedTrackEntity(2, 90)))
        db.playEventDao().insert(PlayEventEntity(trackId = 1, playedAtEpochMs = 5, listenedMs = 5))
        db.playEventDao().insert(PlayEventEntity(trackId = 3, playedAtEpochMs = 6, listenedMs = 5))
        identity.reconcile(listOf(track(1, "Uno"), track(2, "Dos"), track(3, "Tres")), "a")
        assertEquals(listOf(1L, 2L), db.likedTrackDao().all().map { it.trackId })
        pending.add(3)
        positions.save(1, 600_000, 1_800_000)

        // Otro móvil: ids intercambiados y «Tres» aún sin copiar; el id 3 es otra canción
        val phone = listOf(track(2, "Uno"), track(1, "Dos"), track(3, "Ajena"))
        identity.reconcile(phone, "b")
        assertEquals(listOf(2L, 1L), db.likedTrackDao().all().map { it.trackId })
        assertTrue(pending.ids.first().isEmpty())
        assertEquals(600_000L, positions.get(2))
        val events = db.playEventDao().all().map { it.trackId }
        assertEquals(2L, events[0])
        assertTrue("sin enlazar: ${events[1]}", events[1] < 0)

        // Se copia «Tres»
        identity.reconcile(phone + track(9, "Tres"), "b")
        assertEquals(listOf(2L, 9L), db.playEventDao().all().map { it.trackId })
    }
}
