package com.ferlagod.musika.data.local.file

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.ferlagod.musika.domain.model.LocalTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Permiso para modificar audios que no creó esta app.
 * - Android 11+: diálogo de MediaStore para un lote de archivos ([writeRequest]).
 * - Android 10: `RecoverableSecurityException` al escribir, archivo a archivo (lo gestiona quien escribe).
 * - Android 8-9: permiso clásico WRITE_EXTERNAL_STORAGE ([needsLegacyPermission]).
 */
@Singleton
class MediaWriteAccess @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /** Diálogo a mostrar antes de escribir, o null si ya hay permiso (o no aplica). */
    fun writeRequest(tracks: List<LocalTrack>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val missing = tracks.map { it.contentUri.toUri() }.filter { uri ->
            context.checkUriPermission(
                uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            ) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) return null
        // Por lotes: al aceptar, quien llama vuelve a pedir y aquí ya solo salen las que faltan
        return MediaStore.createWriteRequest(context.contentResolver, missing.take(MAX_BATCH)).intentSender
    }

    /**
     * Android 11+: diálogo del sistema que confirma y borra [tracks] de una vez. En versiones
     * anteriores devuelve null y hay que borrar con [deleteDirect].
     */
    fun deleteRequest(tracks: List<LocalTrack>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return MediaStore.createDeleteRequest(context.contentResolver, tracks.map { it.contentUri.toUri() }).intentSender
    }

    /**
     * Android 11+: diálogo del sistema que confirma y envía [tracks] a la papelera (se pueden
     * recuperar durante 30 días). En versiones anteriores no hay papelera: devuelve null.
     */
    fun trashRequest(tracks: List<LocalTrack>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return MediaStore.createTrashRequest(context.contentResolver, tracks.map { it.contentUri.toUri() }, true).intentSender
    }

    /**
     * Borra el archivo directamente (Android 10 o anterior). En Android 10 lanza
     * `RecoverableSecurityException` si el archivo no es de esta app.
     */
    fun deleteDirect(track: LocalTrack): Boolean =
        context.contentResolver.delete(track.contentUri.toUri(), null, null) > 0

    fun needsLegacyPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED

    companion object {
        /**
         * Archivos por diálogo del sistema. Las URIs viajan por Binder dentro del PendingIntent:
         * con miles de golpe se supera su límite de tamaño y la petición falla.
         */
        const val MAX_BATCH = 500
    }
}
