package com.ferlagod.musika.data.library

import android.content.Context
import android.provider.MediaStore
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.withTransaction
import com.ferlagod.musika.data.local.db.MusikaDatabase
import com.ferlagod.musika.data.local.db.entity.TrackRefEntity
import com.ferlagod.musika.data.playback.LongTrackPositions
import com.ferlagod.musika.domain.backup.TrackRef
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.usecase.KnownTrack
import com.ferlagod.musika.domain.usecase.TrackRelinker
import com.ferlagod.musika.domain.usecase.toKnown
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Mantiene los datos del usuario enlazados a sus canciones aunque cambien los ids de MediaStore
 * (móvil nuevo restaurado desde la copia de Android, base de datos multimedia rehecha...). Se llama
 * con cada biblioteca recién leída, antes de publicarla.
 */
@Singleton
class TrackIdentity @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: MusikaDatabase,
    private val store: DataStore<Preferences>,
    private val pendingDeletions: PendingDeletions,
    private val longPositions: LongTrackPositions,
) {
    suspend fun reconcile(library: List<LocalTrack>) = reconcile(library, MediaStore.getVersion(context))

    internal suspend fun reconcile(library: List<LocalTrack>, mediaStoreVersion: String) {
        // Sin permiso, o con MediaStore aún vacío, no hay nada con lo que comparar
        if (library.isEmpty()) return
        val savedVersion = store.data.first()[VERSION_KEY]
        val idsStillValid = savedVersion == null || savedVersion == mediaStoreVersion
        // Lo primero: en otro móvil esos ids son otras canciones, y acabarían en la papelera
        if (!idsStillValid) pendingDeletions.clear()

        val dao = db.trackRefDao()
        val changes = db.withTransaction {
            val known = dao.all().associate { it.trackId to it.toKnown() }
            val referenced = dao.referencedIds().toSet()
            val changes = TrackRelinker.plan(known, referenced, library, idsStillValid)
            if (changes.isNotEmpty()) relink(changes)

            val wanted = HashMap<Long, KnownTrack>()
            for (id in referenced) known[id]?.let { wanted[changes[id] ?: id] = it }
            library.forEach { wanted[it.id] = it.toKnown() }
            (known.keys - wanted.keys).chunked(MAX_ARGS).forEach { dao.delete(it) }
            dao.upsertAll(wanted.filter { (id, track) -> known[id] != track }.map { (id, track) -> track.toEntity(id) })
            changes
        }
        if (changes.isNotEmpty()) {
            longPositions.relink(changes)
            Log.i(TAG, "Canciones enlazadas de nuevo: ${changes.values.count { it > 0 }}; sin encontrar: ${changes.values.count { it < 0 }}")
        }
        if (savedVersion != mediaStoreVersion) store.edit { it[VERSION_KEY] = mediaStoreVersion }
    }

    /** Todos los cambios a la vez, con una tabla auxiliar: los ids pueden intercambiarse entre sí. */
    private suspend fun relink(changes: Map<Long, Long>) {
        val sql = db.openHelper.writableDatabase
        sql.execSQL("CREATE TEMP TABLE id_changes (old_id INTEGER PRIMARY KEY, new_id INTEGER NOT NULL)")
        changes.forEach { (old, new) -> sql.execSQL("INSERT INTO id_changes VALUES (?, ?)", arrayOf<Any>(old, new)) }
        for ((table, column) in REFERENCES) {
            sql.execSQL(
                "UPDATE $table SET $column = (SELECT new_id FROM id_changes WHERE old_id = $column) " +
                    "WHERE $column IN (SELECT old_id FROM id_changes)",
            )
        }
        sql.execSQL("DROP TABLE id_changes")

        // En favoritas el id es la clave: dos copias pueden acabar siendo la misma canción
        val liked = db.likedTrackDao().all()
        if (liked.any { it.trackId in changes }) {
            liked.map { it.trackId }.chunked(MAX_ARGS).forEach { db.likedTrackDao().deleteAll(it) }
            db.likedTrackDao().insertAll(liked.map { it.copy(trackId = changes[it.trackId] ?: it.trackId) }.distinctBy { it.trackId })
        }
        // Las descargas terminadas guardan la URI, que acaba en el id
        for (task in db.downloadTaskDao().completedWithOutput()) {
            val uri = task.outputUri ?: continue
            val new = changes[uri.substringAfterLast('/').toLongOrNull() ?: continue] ?: continue
            db.downloadTaskDao().setOutputUri(task.id, uri.substringBeforeLast('/') + "/" + new, task.updatedAtEpochMs)
        }
    }

    private fun TrackRefEntity.toKnown() = KnownTrack(TrackRef(path, title, artist, album, durationMs), volume)

    private fun KnownTrack.toEntity(id: Long) =
        TrackRefEntity(id, volume, ref.path, ref.title, ref.artist, ref.album, ref.durationMs)

    private companion object {
        const val TAG = "TrackIdentity"
        /** SQLite admite como mucho 999 parámetros en los Android más antiguos. */
        const val MAX_ARGS = 900
        val VERSION_KEY = stringPreferencesKey("media_store_version")
        val REFERENCES = listOf(
            "queue_items" to "track_id",
            "playlist_items" to "track_id",
            "play_events" to "track_id",
            "skip_events" to "track_id",
            "discovered_items" to "local_track_id",
        )
    }
}
