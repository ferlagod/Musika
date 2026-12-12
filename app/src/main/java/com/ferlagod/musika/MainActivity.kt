package com.ferlagod.musika

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.ferlagod.musika.ui.AppRoot
import com.ferlagod.musika.ui.AppViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    /** El mismo ViewModel que usa [AppRoot] (ámbito de actividad). */
    private val appViewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // La bienvenida se mantiene hasta tener los ajustes (tema): sin ello se ve un fotograma vacío
        installSplashScreen().setKeepOnScreenCondition { appViewModel.settings.value == null }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent { AppRoot(appViewModel) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == ACTION_OPEN_PLAYER) appViewModel.requestOpenPlayer()
    }

    companion object {
        /** Lo usa la notificación multimedia: abre la app con el reproductor desplegado. */
        const val ACTION_OPEN_PLAYER = "com.ferlagod.musika.action.OPEN_PLAYER"
    }
}
