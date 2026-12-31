package com.ferlagod.musika.ui.common

import android.content.Intent
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * Selector de carpeta del sistema (SAF) con permiso de lectura persistente. Se abre en [startIn].
 * Devuelve la función que lo lanza.
 */
@Composable
fun rememberFolderPicker(startIn: String = "Music", onPicked: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            // Lectura y escritura: el editor de letras guarda ahí los .lrc
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }.recoverCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            onPicked(uri.toString())
        }
    }
    return {
        launcher.launch(
            DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:$startIn"),
        )
    }
}
