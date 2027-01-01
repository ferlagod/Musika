package com.ferlagod.musika.data.repository

import com.ferlagod.musika.domain.backup.SmartPlaylistEntry
import com.ferlagod.musika.domain.repository.SmartPlaylistRepository
import com.ferlagod.musika.data.lyrics.LyricsOffsets
import com.ferlagod.musika.domain.model.DislikeAction
import android.content.Context
import androidx.core.net.toUri
import com.ferlagod.musika.BuildConfig
import com.ferlagod.musika.core.di.IoDispatcher
import com.ferlagod.musika.data.local.db.dao.EqProfileDao
import com.ferlagod.musika.data.local.db.dao.LikedTrackDao
import com.ferlagod.musika.data.local.db.dao.PlaylistDao
import com.ferlagod.musika.data.local.db.dao.QueueDao
import com.ferlagod.musika.data.local.db.entity.LikedTrackEntity
import com.ferlagod.musika.domain.backup.BackupCodec
import com.ferlagod.musika.domain.backup.BackupFile
import com.ferlagod.musika.domain.backup.BackupSummary
import com.ferlagod.musika.domain.backup.EqProfileEntry
import com.ferlagod.musika.domain.backup.FavoriteEntry
import com.ferlagod.musika.domain.backup.HistoryEntry
import com.ferlagod.musika.domain.backup.InvalidBackupException
import com.ferlagod.musika.domain.backup.PlaylistEntry
import com.ferlagod.musika.domain.backup.QueueEntry
import com.ferlagod.musika.domain.backup.RestoreReport
import com.ferlagod.musika.domain.backup.SettingsEntry
import com.ferlagod.musika.domain.backup.TrackResolver
import com.ferlagod.musika.domain.backup.TrackTable
import com.ferlagod.musika.domain.backup.remapIndex
import com.ferlagod.musika.domain.model.RepeatMode
import com.ferlagod.musika.domain.model.ThemeMode
import com.ferlagod.musika.domain.repository.BackupRepository
import com.ferlagod.musika.domain.repository.EqProfileRepository
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.PlayHistoryRepository
import com.ferlagod.musika.domain.repository.PlaylistRepository
import com.ferlagod.musika.domain.repository.QueueRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import com.ferlagod.musika.domain.stats.PlayEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Exporta y restaura favoritas, listas, colas, perfiles de ecualización, historial y preferencias.
 * Restaurar nunca borra nada: fusiona con lo que ya hay en el teléfono.
 */
@Singleton
class BackupRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
    private val likedDao: LikedTrackDao,
    private val playlistDao: PlaylistDao,
    private val queueDao: QueueDao,
    private val eqDao: EqProfileDao,
    private val library: LibraryRepository,
    private val history: PlayHistoryRepository,
    private val settings: SettingsRepository,
    private val playlists: PlaylistRepository,
    private val queues: QueueRepository,
    private val eqProfiles: EqProfileRepository,
    private val lyricsOffsets: LyricsOffsets,
    private val smartPlaylists: SmartPlaylistRepository,
) : BackupRepository {

    override suspend fun export(destinationUri: String): Result<BackupSummary> = withContext(io) {
        catching {
            val backup = buildBackup()
            val text = BackupCodec.encode(backup)
            context.contentResolver.openOutputStream(destinationUri.toUri(), "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                ?: error("No se pudo abrir el archivo de destino")
            BackupSummary(
                tracks = backup.tracks.size,
                favorites = backup.favorites.size,
                playlists = backup.playlists.size,
                queues = backup.queues.size,
                eqProfiles = backup.eqProfiles.size,
                history = backup.history.size,
            )
        }
    }

    /** Toda la información en una instantánea (las pistas que ya no existen se omiten). */
    internal suspend fun buildBackup(): BackupFile {
        val byId = library.observeAllTracks().first().associateBy { it.id }
        val table = TrackTable()
        fun ref(id: Long) = byId[id]?.let(table::refOf)

        val favorites = likedDao.all().mapNotNull { e -> ref(e.trackId)?.let { FavoriteEntry(it, e.likedAtEpochMs) } }
        val playlistEntries = playlistDao.allPlaylists().map { p ->
            PlaylistEntry(p.name, playlistDao.trackIds(p.id).mapNotNull(::ref), p.createdAtEpochMs)
        }
        val checkpoints = queueDao.checkpoints().associateBy { it.queueId }
        val queueEntries = queueDao.allWithItems().map { row ->
            val q = checkpoints[row.queue.id]?.let { c -> row.copy(queue = row.queue.copy(currentIndex = c.currentIndex, positionMs = c.positionMs)) } ?: row
            val items = q.items.sortedBy { it.sortOrder }
            // El índice actual se recalcula sin las pistas que ya no existen
            val resolved = items.map { byId[it.trackId]?.id }
            QueueEntry(
                name = q.queue.name,
                tracks = items.mapNotNull { ref(it.trackId) },
                currentIndex = remapIndex(resolved, q.queue.currentIndex),
                positionMs = if (resolved.getOrNull(q.queue.currentIndex) != null) q.queue.positionMs else 0,
                repeatMode = q.queue.repeatMode.name,
                shuffle = q.queue.shuffleEnabled,
                active = q.queue.isActive,
            )
        }
        val profiles = eqDao.all().map { e ->
            EqProfileEntry(e.name, e.bandLevels.split(',').mapNotNull { it.trim().toIntOrNull() }, e.bassBoost)
        }
        val historyEntries = history.allEvents().mapNotNull { e -> ref(e.trackId)?.let { HistoryEntry(it, e.playedAtEpochMs, e.listenedMs) } }

        val app = settings.settings.first()
        val eq = settings.equalizer.first()
        val transitions = settings.transitions.first()
        val sound = settings.sound.first()
        return BackupFile(
            createdAtEpochMs = System.currentTimeMillis(),
            appVersion = BuildConfig.VERSION_NAME,
            tracks = table.build(),
            favorites = favorites,
            playlists = playlistEntries,
            queues = queueEntries,
            eqProfiles = profiles,
            history = historyEntries,
            lyricsOffsets = lyricsOffsets.all(),
            smartPlaylists = smartPlaylists.observeAll().first().map { SmartPlaylistEntry(it.name, it.rules) },
            settings = SettingsEntry(
                themeMode = app.themeMode.name,
                dynamicColor = app.dynamicColor,
                pureBlack = app.pureBlack,
                artworkAccent = app.artworkAccent,
                swipeToQueue = app.swipeToQueue,
                minTrackDurationSec = app.minTrackDurationSec,
                excludedFolders = app.excludedFolders.sorted(),
                sortTracks = app.sort.tracks.name,
                sortAlbums = app.sort.albums.name,
                sortArtists = app.sort.artists.name,
                sortFolders = app.sort.folders.name,
                crossfadeMs = transitions.crossfadeMs,
                gaplessAlbums = transitions.gaplessAlbums,
                smoothPlayPause = transitions.smoothPlayPause,
                onlyMusicFolder = app.onlyMusicFolder,
                onlineArtistPhotos = app.onlineArtistPhotos,
                dislikeAction = app.dislikeAction.name,
                eqEnabled = eq.enabled,
                eqBandLevels = eq.bandLevels,
                eqBassBoost = eq.bassBoost,
                eqPreamp = eq.preamp,
                eqProfileName = eq.profileName,
                speed = sound.speed,
                pitch = sound.pitch,
                skipSilence = sound.skipSilence,
                replayGain = sound.replayGain.name,
                autoResumeOnConnect = sound.autoResumeOnConnect,
                deviceProfiles = sound.deviceProfiles,
            ),
        )
    }

    override suspend fun restore(sourceUri: String): Result<RestoreReport> = withContext(io) {
        catching {
            val bytes = context.contentResolver.openInputStream(sourceUri.toUri())?.use { input ->
                val data = input.readBytes()
                if (data.size > MAX_BACKUP_BYTES) throw InvalidBackupException("Archivo demasiado grande")
                data
            } ?: error("No se pudo leer el archivo")
            apply(BackupCodec.decode(String(bytes, Charsets.UTF_8)))
        }
    }

    /** Aplica una copia ya validada. */
    internal suspend fun apply(backup: BackupFile): RestoreReport {
        val resolver = TrackResolver(library.observeAllTracks().first())
        val ids: List<Long?> = resolver.resolveAll(backup.tracks)
        fun idsOf(refs: List<Int>) = refs.map { ids[it] }

        // Favoritas: se conserva la fecha original (orden de la lista Favoritas)
        val liked = backup.favorites.mapNotNull { f -> ids[f.track]?.let { LikedTrackEntity(it, f.likedAtEpochMs) } }
        val before = likedDao.all().map { it.trackId }.toSet()
        likedDao.insertAll(liked) // un solo INSERT: atómico
        val favoritesAdded = liked.count { it.trackId !in before }

        var playlistCount = 0
        for (p in backup.playlists) {
            val trackIds = idsOf(p.tracks).filterNotNull()
            if (p.name.isBlank()) continue
            playlists.merge(p.name.trim(), trackIds)
            playlistCount++
        }

        val queueCount = restoreQueues(backup.queues, ::idsOf)

        backup.eqProfiles.filter { it.name.isNotBlank() }.forEach { eqProfiles.save(it.name, it.bandLevels, it.bassBoost) }

        val historyAdded = history.insertMissing(
            backup.history.mapNotNull { h -> ids[h.track]?.let { PlayEvent(it, h.playedAtEpochMs, h.listenedMs) } },
        )

        playlistCount += smartPlaylists.addMissing(backup.smartPlaylists.map { it.name to it.rules })
        lyricsOffsets.addMissing(backup.lyricsOffsets)
        backup.settings?.let { restoreSettings(it) }

        return RestoreReport(
            favorites = favoritesAdded,
            playlists = playlistCount,
            queues = queueCount,
            eqProfiles = backup.eqProfiles.size,
            history = historyAdded,
            settings = backup.settings != null,
            unresolvedTracks = ids.count { it == null },
            totalTracks = ids.size,
        )
    }

    /**
     * Una cola con el mismo nombre se actualiza (salvo la que suena: esa la escribe solo el
     * reproductor); si no, se crea mientras queden huecos.
     */
    private suspend fun restoreQueues(entries: List<QueueEntry>, idsOf: (List<Int>) -> List<Long?>): Int {
        val activeId = queues.observeActiveQueueId().first()
        var count = 0
        for (q in entries) {
            val resolved = idsOf(q.tracks)
            val trackIds = resolved.filterNotNull()
            if (trackIds.isEmpty()) continue
            val index = remapIndex(resolved, q.currentIndex)
            val keepPosition = resolved.getOrNull(q.currentIndex) != null
            val existing = queues.observeQueues().first().firstOrNull { it.name.equals(q.name, ignoreCase = true) }
            val id = when {
                existing == null -> queues.createQueue(q.name, trackIds, index) ?: continue
                existing.id == activeId -> continue
                else -> existing.id.also { queues.replaceTracks(it, trackIds, index, if (keepPosition) q.positionMs else 0) }
            }
            if (existing == null && keepPosition) queues.savePlaybackState(id, index, q.positionMs)
            val repeat = RepeatMode.entries.firstOrNull { it.name == q.repeatMode } ?: RepeatMode.OFF
            queues.setModes(id, repeat, q.shuffle)
            count++
        }
        return count
    }

    private suspend fun restoreSettings(s: SettingsEntry) {
        s.themeMode?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } }?.let { settings.setThemeMode(it) }
        s.dynamicColor?.let { settings.setDynamicColor(it) }
        s.pureBlack?.let { settings.setPureBlack(it) }
        s.artworkAccent?.let { settings.setArtworkAccent(it) }
        s.swipeToQueue?.let { settings.setSwipeToQueue(it) }
        s.onlyMusicFolder?.let { settings.setOnlyMusicFolder(it) }
        s.onlineArtistPhotos?.let { settings.setOnlineArtistPhotos(it) }
        s.dislikeAction?.let { name -> DislikeAction.entries.firstOrNull { it.name == name } }?.let { settings.setDislikeAction(it) }
        s.minTrackDurationSec?.let { settings.setMinTrackDuration(it) }
        s.excludedFolders?.let { wanted ->
            val current = settings.settings.first().excludedFolders
            (wanted.toSet() - current).forEach { settings.setFolderExcluded(it, true) }
            (current - wanted.toSet()).forEach { settings.setFolderExcluded(it, false) }
        }
        settings.updateSort { sort ->
            sort.copy(
                tracks = enumOr(s.sortTracks, sort.tracks),
                albums = enumOr(s.sortAlbums, sort.albums),
                artists = enumOr(s.sortArtists, sort.artists),
                folders = enumOr(s.sortFolders, sort.folders),
            )
        }
        settings.updateTransitions { t ->
            t.copy(
                crossfadeMs = s.crossfadeMs ?: t.crossfadeMs,
                gaplessAlbums = s.gaplessAlbums ?: t.gaplessAlbums,
                smoothPlayPause = s.smoothPlayPause ?: t.smoothPlayPause,
            )
        }
        settings.updateEqualizer { e ->
            e.copy(
                enabled = s.eqEnabled ?: e.enabled,
                bandLevels = s.eqBandLevels ?: e.bandLevels,
                bassBoost = s.eqBassBoost ?: e.bassBoost,
                preamp = s.eqPreamp ?: e.preamp,
                profileName = if (s.eqBandLevels != null) s.eqProfileName else e.profileName,
            )
        }
        settings.updateSound { o ->
            o.copy(
                speed = s.speed ?: o.speed,
                pitch = s.pitch ?: o.pitch,
                skipSilence = s.skipSilence ?: o.skipSilence,
                replayGain = enumOr(s.replayGain, o.replayGain),
                autoResumeOnConnect = s.autoResumeOnConnect ?: o.autoResumeOnConnect,
                deviceProfiles = o.deviceProfiles + s.deviceProfiles.orEmpty(),
            )
        }
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default

    private inline fun <T> catching(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private companion object {
        const val MAX_BACKUP_BYTES = 64 * 1024 * 1024
    }
}
