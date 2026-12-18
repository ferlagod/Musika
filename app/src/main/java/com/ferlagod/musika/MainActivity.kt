package com.ferlagod.musika

import android.app.SearchManager
import android.content.Intent
import android.provider.MediaStore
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
        when (intent?.action) {
            ACTION_OPEN_PLAYER -> appViewModel.requestOpenPlayer()
            ACTION_SHUFFLE_ALL -> appViewModel.requestShortcut(AppShortcut.SHUFFLE_ALL)
            ACTION_OPEN_FAVORITES -> appViewModel.requestShortcut(AppShortcut.FAVORITES)
            ACTION_OPEN_SEARCH -> appViewModel.requestShortcut(AppShortcut.SEARCH)
            // Asistente: «pon X en Musika»
            MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH ->
                appViewModel.playFromSearch(intent.getStringExtra(SearchManager.QUERY).orEmpty(), intent.extras)
        }
    }

    companion object {
        /** Lo usa la notificación multimedia: abre la app con el reproductor desplegado. */
        const val ACTION_OPEN_PLAYER = "com.ferlagod.musika.action.OPEN_PLAYER"
        const val ACTION_SHUFFLE_ALL = "com.ferlagod.musika.action.SHUFFLE_ALL"
        const val ACTION_OPEN_FAVORITES = "com.ferlagod.musika.action.OPEN_FAVORITES"
        const val ACTION_OPEN_SEARCH = "com.ferlagod.musika.action.OPEN_SEARCH"
    }
}

enum class AppShortcut { SHUFFLE_ALL, FAVORITES, SEARCH }
