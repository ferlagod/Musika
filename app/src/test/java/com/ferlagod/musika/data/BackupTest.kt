package com.ferlagod.musika.data

import com.ferlagod.musika.domain.model.CustomSmartPlaylist
import com.ferlagod.musika.domain.model.SmartRules
import com.ferlagod.musika.domain.repository.SmartPlaylistRepository
import com.ferlagod.musika.data.lyrics.LyricsOffsets
import com.ferlagod.musika.domain.model.DislikeAction
import android.content.Context
import com.ferlagod.musika.data.local.db.dao.EqProfileDao
import com.ferlagod.musika.data.local.db.dao.LikedTrackDao
import com.ferlagod.musika.data.local.db.dao.PlaylistDao
import com.ferlagod.musika.data.local.db.dao.QueueDao
import com.ferlagod.musika.data.local.db.entity.EqProfileEntity
import com.ferlagod.musika.data.local.db.entity.LikedTrackEntity
import com.ferlagod.musika.data.local.db.entity.PlaylistEntity
import com.ferlagod.musika.data.local.db.entity.QueueEntity
import com.ferlagod.musika.data.local.db.entity.QueueItemEntity
import com.ferlagod.musika.data.local.db.entity.QueueWithItems
import com.ferlagod.musika.data.repository.BackupRepositoryImpl
import com.ferlagod.musika.domain.backup.BackupCodec
import com.ferlagod.musika.domain.backup.BackupFile
import com.ferlagod.musika.domain.backup.InvalidBackupException
import com.ferlagod.musika.domain.backup.PlaylistEntry
import com.ferlagod.musika.domain.backup.TrackRef
import com.ferlagod.musika.domain.backup.TrackResolver
import com.ferlagod.musika.domain.backup.remapIndex
import com.ferlagod.musika.domain.model.AppSettings
import com.ferlagod.musika.domain.model.EqualizerSettings
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.ReplayGainMode
import com.ferlagod.musika.domain.model.RepeatMode
import com.ferlagod.musika.domain.model.SoundSettings
import com.ferlagod.musika.domain.model.ThemeMode
import com.ferlagod.musika.domain.model.TransitionSettings
import com.ferlagod.musika.domain.repository.EqProfileRepository
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.PlayHistoryRepository
import com.ferlagod.musika.domain.repository.PlaylistRepository
import com.ferlagod.musika.domain.repository.QueueRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import com.ferlagod.musika.domain.stats.PlayEvent
import com.ferlagod.musika.testutil.testTrack
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {

    // ------------------------------------------------------------------ Formato y resolución

    @Test
    fun `codifica y decodifica sin perder nada`() {
        val backup = BackupFile(
            createdAtEpochMs = 123,
            tracks = listOf(TrackRef("Music/a.mp3", "A", "X", "Disco", 1000)),
            playlists = listOf(PlaylistEntry("Mi lista", listOf(0, 0), 5)),
        )
        assertEquals(backup, BackupCodec.decode(BackupCodec.encode(backup)))
    }

    @Test
    fun `rechaza archivos que no son copias de Musika o estan corruptos`() {
        assertThrows(InvalidBackupException::class.java) { BackupCodec.decode("no es json") }
        assertThrows(InvalidBackupException::class.java) { BackupCodec.decode("""{"format":"otra-app","createdAtEpochMs":1}""") }
        assertThrows(InvalidBackupException::class.java) {
            BackupCodec.decode("""{"format":"musika-backup","version":99,"createdAtEpochMs":1}""")
        }
        // Referencia a una pista que no está en la tabla
        assertThrows(InvalidBackupException::class.java) {
            BackupCodec.decode("""{"format":"musika-backup","createdAtEpochMs":1,"tracks":[],"favorites":[{"track":3,"likedAtEpochMs":1}]}""")
        }
    }

    @Test
    fun `una copia de una version futura con campos nuevos se lee igual`() {
        val text = """{"format":"musika-backup","version":1,"createdAtEpochMs":1,"campoNuevo":true,"tracks":[]}"""
        assertEquals(1L, BackupCodec.decode(text).createdAtEpochMs)
    }

    @Test
    fun `resuelve por ruta, luego por titulo y artista, y descarta otras versiones`() {
        val library = listOf(
            testTrack(10, title = "Uno", artist = "Rosalía", path = "Music/Pop/", displayName = "uno.mp3"),
            testTrack(11, title = "Canción Dos", artist = "Bad Bunny", path = "Download/", displayName = "otro_nombre.flac", durationMs = 200_000),
            testTrack(12, title = "Tres", artist = "Extremoduro", durationMs = 300_000),
        )
        val resolver = TrackResolver(library)
        // Misma ruta (otra mayúscula)
        assertEquals(10L, resolver.resolve(TrackRef("music/pop/UNO.mp3", "?", "?"))?.id)
        // Otra ruta, mismo título y artista (sin tildes) y duración parecida
        assertEquals(11L, resolver.resolve(TrackRef("Music/dos.mp3", "Cancion dos", "BAD BUNNY", durationMs = 201_000))?.id)
        // Mismo título y artista pero duración muy distinta: es otra versión
        assertNull(resolver.resolve(TrackRef("Music/tres_live.mp3", "Tres", "Extremoduro", durationMs = 420_000)))
        assertNull(resolver.resolve(TrackRef("Music/x.mp3", "No existe", "Nadie")))
    }

    @Test
    fun `el indice actual se recalcula sin las pistas perdidas`() {
        assertEquals(1, remapIndex(listOf(1L, null, 3L, 4L), 2))
        // La actual se perdió: queda en la siguiente que existe
        assertEquals(1, remapIndex(listOf(1L, null, 3L), 1))
        assertEquals(0, remapIndex(listOf(null, null), 1))
        assertEquals(0, remapIndex(emptyList(), 3))
    }

    // ------------------------------------------------------------------ Exportar en A, restaurar en B

    private val phoneA = listOf(
        testTrack(1, title = "Uno", artist = "Rosalía", path = "Music/", displayName = "uno.mp3"),
        testTrack(2, title = "Dos", artist = "Bad Bunny", path = "Music/", displayName = "dos.mp3"),
        testTrack(3, title = "Tres", artist = "Extremoduro", path = "Music/", displayName = "tres.mp3"),
    )

    /** En el teléfono nuevo cambian los IDs, «Dos» está en otra carpeta y «Tres» no existe. */
    private val phoneB = listOf(
        testTrack(101, title = "Uno", artist = "Rosalía", path = "Music/", displayName = "uno.mp3"),
        testTrack(202, title = "Dos", artist = "Bad Bunny", path = "Download/", displayName = "Bad Bunny - Dos.mp3"),
    )

    private fun repository(
        library: List<LocalTrack>,
        likedDao: LikedTrackDao = mockk(relaxed = true),
        playlistDao: PlaylistDao = mockk(relaxed = true),
        queueDao: QueueDao = mockk(relaxed = true),
        eqDao: EqProfileDao = mockk(relaxed = true),
        history: PlayHistoryRepository = mockk(relaxed = true),
        settings: SettingsRepository = mockk(relaxed = true),
        playlists: PlaylistRepository = mockk(relaxed = true),
        queues: QueueRepository = mockk(relaxed = true),
        eqProfiles: EqProfileRepository = mockk(relaxed = true),
        smartPlaylists: SmartPlaylistRepository = mockk(relaxed = true) {
            coEvery { observeAll() } returns flowOf(listOf(CustomSmartPlaylist(1, "Rock viejo", SmartRules(genres = listOf("Rock"), yearTo = 1990))))
            coEvery { addMissing(any()) } returns 0
        },
        lyricsOffsets: LyricsOffsets = mockk(relaxed = true) { coEvery { all() } returns mapOf("Music/a.mp3" to 500L) },
    ): BackupRepositoryImpl {
        val libraryRepo = mockk<LibraryRepository> { coEvery { observeAllTracks() } returns flowOf(library) }
        return BackupRepositoryImpl(
            mockk<Context>(), Dispatchers.Unconfined, likedDao, playlistDao, queueDao, eqDao,
            libraryRepo, history, settings, playlists, queues, eqProfiles, lyricsOffsets, smartPlaylists,
        )
    }

    private fun settingsA() = mockk<SettingsRepository>(relaxed = true) {
        coEvery { settings } returns flowOf(AppSettings(themeMode = ThemeMode.DARK, minTrackDurationSec = 30, excludedFolders = setOf("external_primary:Ringtones"), dislikeAction = DislikeAction.SKIP_ONLY, onlyMusicFolder = false, onlineArtistPhotos = false))
        coEvery { equalizer } returns flowOf(EqualizerSettings(enabled = true, bandLevels = listOf(300, 0, -200), bassBoost = 500, preamp = -300, profileName = "Rock"))
        coEvery { transitions } returns flowOf(TransitionSettings(crossfadeMs = 4000))
        coEvery { sound } returns flowOf(SoundSettings(speed = 1.25f, replayGain = ReplayGainMode.ALBUM, deviceProfiles = mapOf("bt:Coche" to "Rock")))
    }

    @Test
    fun `exporta en un telefono y restaura en otro con IDs distintos`() = runTest {
        val exporter = repository(
            library = phoneA,
            likedDao = mockk { coEvery { all() } returns listOf(LikedTrackEntity(1, 1000), LikedTrackEntity(3, 2000), LikedTrackEntity(999, 3000)) },
            playlistDao = mockk {
                coEvery { allPlaylists() } returns listOf(PlaylistEntity(5, "Fiesta", 50, 60))
                coEvery { trackIds(5) } returns listOf(2, 3, 1)
            },
            queueDao = mockk {
                coEvery { checkpoints() } returns emptyList()
                coEvery { allWithItems() } returns listOf(
                    QueueWithItems(
                        QueueEntity(7, "Cola 1", 0, currentIndex = 2, positionMs = 42_000, repeatMode = RepeatMode.ALL, shuffleEnabled = true, isActive = true, updatedAtEpochMs = 0),
                        listOf(QueueItemEntity(7, 0, 3), QueueItemEntity(7, 1, 1), QueueItemEntity(7, 2, 2)),
                    ),
                )
            },
            eqDao = mockk { coEvery { all() } returns listOf(EqProfileEntity(1, "Rock", "300,0,-200", 500, 0)) },
            history = mockk { coEvery { allEvents() } returns listOf(PlayEvent(1, 10, 100), PlayEvent(2, 20, 200), PlayEvent(3, 30, 300)) },
            settings = settingsA(),
        )
        val backup = BackupCodec.decode(BackupCodec.encode(exporter.buildBackup()))

        // La favorita de una pista que ya no existe (999) no se exporta; cada pista va una sola vez
        assertEquals(3, backup.tracks.size)
        assertEquals(2, backup.favorites.size)
        assertEquals("Fiesta", backup.playlists.single().name)
        assertEquals(ThemeMode.DARK.name, backup.settings?.themeMode)
        assertEquals(1.25f, backup.settings?.speed)

        // ---- Restauración en el teléfono B
        val liked = slot<List<LikedTrackEntity>>()
        val likedB = mockk<LikedTrackDao> {
            coEvery { all() } returns emptyList()
            coEvery { insertAll(capture(liked)) } returns Unit
        }
        val playlistsB = mockk<PlaylistRepository>(relaxed = true)
        val queuesB = mockk<QueueRepository>(relaxed = true) {
            coEvery { observeActiveQueueId() } returns flowOf(null)
            coEvery { observeQueues() } returns flowOf(emptyList())
            coEvery { createQueue(any(), any(), any()) } returns 70L
        }
        val events = slot<List<PlayEvent>>()
        val historyB = mockk<PlayHistoryRepository> { coEvery { insertMissing(capture(events)) } answers { events.captured.size } }
        val eqB = mockk<EqProfileRepository>(relaxed = true)
        val smartB = mockk<SmartPlaylistRepository> { coEvery { addMissing(any()) } returns 0 }
        val offsetsB = mockk<LyricsOffsets>(relaxed = true)
        val settingsB = mockk<SettingsRepository>(relaxed = true) {
            coEvery { settings } returns flowOf(AppSettings())
        }
        val report = repository(
            library = phoneB, likedDao = likedB, history = historyB, settings = settingsB,
            playlists = playlistsB, queues = queuesB, eqProfiles = eqB, lyricsOffsets = offsetsB, smartPlaylists = smartB,
        ).apply(backup)

        // «Uno» por ruta (101), «Dos» por título y artista (202), «Tres» perdida
        assertEquals(listOf(LikedTrackEntity(101, 1000)), liked.captured)
        coVerify { playlistsB.merge("Fiesta", listOf(202L, 101L)) }
        // Cola: [Tres, Uno, Dos] → [Uno, Dos]; la actual era «Dos» (índice 2) → índice 1, con su posición
        coVerify { queuesB.createQueue("Cola 1", listOf(101L, 202L), 1) }
        coVerify { queuesB.savePlaybackState(70L, 1, 42_000) }
        coVerify { queuesB.setModes(70L, RepeatMode.ALL, true) }
        coVerify { eqB.save("Rock", listOf(300, 0, -200), 500) }
        assertEquals(listOf(PlayEvent(101, 10, 100), PlayEvent(202, 20, 200)), events.captured)
        coVerify { settingsB.setThemeMode(ThemeMode.DARK) }
        coVerify { settingsB.setMinTrackDuration(30) }
        coVerify { settingsB.setDislikeAction(DislikeAction.SKIP_ONLY) }
        coVerify { settingsB.setOnlyMusicFolder(false) }
        coVerify { settingsB.setOnlineArtistPhotos(false) }
        coVerify { smartB.addMissing(listOf("Rock viejo" to SmartRules(genres = listOf("Rock"), yearTo = 1990))) }
        coVerify { offsetsB.addMissing(mapOf("Music/a.mp3" to 500L)) }
        coVerify { settingsB.setFolderExcluded("external_primary:Ringtones", true) }

        assertEquals(1, report.favorites)
        assertEquals(1, report.playlists)
        assertEquals(1, report.queues)
        assertEquals(2, report.history)
        assertEquals(1, report.unresolvedTracks)
        assertEquals(3, report.totalTracks)
        assertTrue(report.settings)
    }

    @Test
    fun `la cola que suena no se sobrescribe y una con el mismo nombre se actualiza`() = runTest {
        val backup = BackupFile(
            createdAtEpochMs = 1,
            tracks = phoneB.map { TrackRef(it.relativePath + it.displayName, it.title, it.artist, it.album, it.durationMs) },
            queues = listOf(
                com.ferlagod.musika.domain.backup.QueueEntry("Cola 1", listOf(0, 1)),
                com.ferlagod.musika.domain.backup.QueueEntry("Viaje", listOf(1), currentIndex = 0, positionMs = 5_000),
            ),
        )
        val active = com.ferlagod.musika.domain.model.PlaybackQueue(1, "Cola 1", 0, emptyList(), 0, 0, RepeatMode.OFF, false, 0)
        val trip = active.copy(id = 2, name = "viaje", slot = 1)
        val queues = mockk<QueueRepository>(relaxed = true) {
            coEvery { observeActiveQueueId() } returns flowOf(1L)
            coEvery { observeQueues() } returns flowOf(listOf(active, trip))
        }
        val report = repository(phoneB, queues = queues, likedDao = mockk(relaxed = true) { coEvery { all() } returns emptyList() }).apply(backup)

        coVerify(exactly = 0) { queues.replaceTracks(1L, any(), any(), any()) }
        coVerify(exactly = 0) { queues.createQueue(any(), any(), any()) }
        coVerify { queues.replaceTracks(2L, listOf(202L), 0, 5_000) }
        assertEquals(1, report.queues)
    }
}
