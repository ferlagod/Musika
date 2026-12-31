package com.ferlagod.musika.ui.discover

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.RemoteTrack

/**
 * Lanza descargas; en Android 9 o anterior pide antes el permiso de escritura (desde Android 10
 * la app guarda en Música sin permisos).
 */
@Composable
fun rememberDownloadRequester(vm: DownloadingViewModel): (List<RemoteTrack>, String?) -> Unit {
    val context = LocalContext.current
    val pending = remember { mutableStateOf<Pair<List<RemoteTrack>, String?>?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pending.value?.let { (t, url) -> vm.download(t, url) }
        pending.value = null
    }
    return remember(vm) {
        { tracks, url ->
            val legacy = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            if (legacy) {
                pending.value = tracks to url
                launcher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                vm.download(tracks, url)
            }
        }
    }
}

@Composable
fun DownloadNotice(vm: DownloadingViewModel) {
    val pending by vm.pendingNotice.collectAsStateWithLifecycle()
    if (pending == null) return
    AlertDialog(
        onDismissRequest = vm::dismissNotice,
        icon = { Icon(Icons.Default.Download, null) },
        title = { Text(stringResource(R.string.download_notice_title)) },
        text = { Text(stringResource(R.string.download_notice_text)) },
        confirmButton = { TextButton(onClick = vm::confirmNotice) { Text(stringResource(R.string.download_notice_accept)) } },
        dismissButton = { TextButton(onClick = vm::dismissNotice) { Text(stringResource(R.string.action_cancel)) } },
    )
}
