package com.ferlagod.musika.ui

import com.ferlagod.musika.ui.navigation.CustomSmartPlaylistRoute
import com.ferlagod.musika.ui.navigation.SmartPlaylistEditorRoute
import com.ferlagod.musika.ui.smart.CustomSmartPlaylistScreen
import com.ferlagod.musika.ui.smart.SmartPlaylistEditorScreen
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import com.ferlagod.musika.ui.discover.DiscoverArtistScreen
import com.ferlagod.musika.ui.discover.DiscoverPlaylistScreen
import com.ferlagod.musika.ui.discover.DiscoverScreen
import com.ferlagod.musika.ui.downloads.DownloadsScreen
import com.ferlagod.musika.ui.navigation.DiscoverArtistRoute
import com.ferlagod.musika.ui.navigation.DiscoverPlaylistRoute
import com.ferlagod.musika.ui.navigation.DiscoverRoute
import com.ferlagod.musika.ui.navigation.StatsRoute
import com.ferlagod.musika.ui.navigation.DuplicatesRoute
import com.ferlagod.musika.ui.navigation.DamagedFilesRoute
import com.ferlagod.musika.ui.damaged.DamagedFilesScreen
import com.ferlagod.musika.ui.duplicates.DuplicatesScreen
import com.ferlagod.musika.ui.navigation.DownloadsRoute
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.ferlagod.musika.AppShortcut
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.AppSettings
import com.ferlagod.musika.domain.model.ThemeMode
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.playback.LibraryBrowseTree
import android.os.Bundle
import android.provider.MediaStore
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import com.ferlagod.musika.ui.common.UiMessages
import com.ferlagod.musika.ui.folders.FoldersScreen
import com.ferlagod.musika.ui.library.AlbumScreen
import com.ferlagod.musika.ui.library.ArtistScreen
import com.ferlagod.musika.ui.library.GenreScreen
import com.ferlagod.musika.ui.library.FavoritesScreen
import com.ferlagod.musika.ui.library.SmartPlaylistScreen
import com.ferlagod.musika.ui.library.PlaylistScreen
import com.ferlagod.musika.ui.library.LibraryNav
import com.ferlagod.musika.ui.library.LibraryScreen
import com.ferlagod.musika.ui.navigation.AlbumRoute
import com.ferlagod.musika.ui.navigation.EqualizerRoute
import com.ferlagod.musika.ui.navigation.LyricsEditorRoute
import com.ferlagod.musika.ui.navigation.TagEditorRoute
import com.ferlagod.musika.ui.equalizer.EqualizerScreen
import com.ferlagod.musika.ui.tags.LyricsEditorScreen
import com.ferlagod.musika.ui.tags.TagEditorScreen
import com.ferlagod.musika.ui.navigation.ArtistRoute
import com.ferlagod.musika.ui.navigation.FolderRoute
import com.ferlagod.musika.ui.navigation.FavoritesRoute
import com.ferlagod.musika.ui.navigation.SmartPlaylistRoute
import com.ferlagod.musika.ui.navigation.PlaylistRoute
import com.ferlagod.musika.ui.navigation.GenreRoute
import com.ferlagod.musika.ui.navigation.LibraryRoute
import com.ferlagod.musika.ui.navigation.HomeRoute
import com.ferlagod.musika.ui.navigation.SearchRoute
import com.ferlagod.musika.ui.search.SearchScreen
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import com.ferlagod.musika.ui.navigation.QueueDetailRoute
import com.ferlagod.musika.ui.navigation.QueuesRoute
import com.ferlagod.musika.ui.navigation.SettingsRoute
import com.ferlagod.musika.ui.permission.PermissionScreen
import com.ferlagod.musika.ui.permission.hasAudioPermission
import com.ferlagod.musika.ui.player.MiniPlayer
import com.ferlagod.musika.ui.player.PlayerSheetScaffold
import com.ferlagod.musika.ui.player.rememberPlayerSheetState
import com.ferlagod.musika.ui.artwork.rememberArtworkPalette
import com.ferlagod.musika.ui.home.HomeNav
import com.ferlagod.musika.ui.home.HomeScreen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Home
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.ferlagod.musika.ui.player.NowPlayingScreen
import com.ferlagod.musika.ui.player.PlayerViewModel
import com.ferlagod.musika.ui.queues.QueueDetailScreen
import com.ferlagod.musika.ui.queues.QueuesScreen
import com.ferlagod.musika.ui.settings.SettingsScreen
import com.ferlagod.musika.ui.theme.ArtworkAccentTheme
import com.ferlagod.musika.ui.common.LocalPlaybackActive
import com.ferlagod.musika.ui.common.LocalSwipeToQueue
import com.ferlagod.musika.ui.navigation.ExcludedFoldersRoute
import com.ferlagod.musika.ui.playlists.PlaylistPickerHost
import com.ferlagod.musika.ui.settings.ExcludedFoldersScreen
import com.ferlagod.musika.ui.theme.MusikaTheme
import com.ferlagod.musika.ui.theme.SystemBarsAppearance
import dagger.hilt.android.lifecycle.HiltViewModel
import android.app.Activity
import android.content.IntentSender
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.ferlagod.musika.data.library.TrackDeleter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.reflect.KClass

@HiltViewModel
class AppViewModel @Inject constructor(
    settings: SettingsRepository,
    private val library: LibraryRepository,
    private val playback: PlaybackController,
    val messages: UiMessages,
    private val deleter: TrackDeleter,
    private val browseTree: LibraryBrowseTree,
) : ViewModel() {
    /** Canciones con «No me gusta» cuyo archivo falta por borrar (ver [TrackDeleter]). */
    val pendingDeletions: StateFlow<Set<Long>> =
        deleter.pendingIds.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    suspend fun deletionRequest(): IntentSender? = deleter.foregroundRequest()

    suspend fun onDeletionResult(granted: Boolean) {
        if (!deleter.onRequestResult(granted)) messages.post(R.string.msg_dislike_kept)
    }

    val settings: StateFlow<AppSettings?> = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _openPlayer = MutableStateFlow(false)
    /** `true` cuando la notificación pidió abrir el reproductor y aún no se ha atendido. */
    val openPlayer: StateFlow<Boolean> = _openPlayer

    fun requestOpenPlayer() { _openPlayer.value = true }
    fun consumeOpenPlayer() { _openPlayer.value = false }

    private val _shortcut = MutableStateFlow<AppShortcut?>(null)
    val shortcut: StateFlow<AppShortcut?> = _shortcut
    fun requestShortcut(s: AppShortcut) { _shortcut.value = s }
    fun consumeShortcut() { _shortcut.value = null }

    fun shuffleAllLibrary() = viewModelScope.launch {
        val ids = library.getAllTracks().map { it.id }
        if (ids.isNotEmpty()) {
            playback.playShuffled(ids)
            _openPlayer.value = true
        }
    }

    /**
     * «Pon X en Musika» desde el Asistente con la app en el móvil. Sin texto se reanuda lo que
     * sonaba; si no se encuentra nada, se avisa.
     */
    fun playFromSearch(query: String, extras: Bundle?) = viewModelScope.launch {
        if (query.isBlank() && extras?.getString(MediaStore.EXTRA_MEDIA_TITLE).isNullOrBlank() &&
            extras?.getString(MediaStore.EXTRA_MEDIA_ARTIST).isNullOrBlank() &&
            extras?.getString(MediaStore.EXTRA_MEDIA_ALBUM).isNullOrBlank()
        ) {
            playback.play()
            return@launch
        }
        val ids = browseTree.tracksFromSearch(query, extras).map { it.id }
        if (ids.isEmpty()) {
            messages.post(R.string.msg_voice_search_empty, query)
        } else {
            playback.playTracks(ids, startIndex = 0, inNewQueue = false)
            _openPlayer.value = true
        }
    }

    /** Recarga la biblioteca al conceder el permiso (la primera lectura pudo salir vacía). */
    fun onPermissionGranted() = viewModelScope.launch { library.refresh() }
}

/** Pestaña principal: icono relleno cuando está seleccionada y de contorno cuando no. */
private data class TopLevel(val route: Any, val routeClass: KClass<*>, val label: Int, val icon: ImageVector, val iconOff: ImageVector)

private val topLevels = listOf(
    TopLevel(HomeRoute, HomeRoute::class, R.string.tab_home, Icons.Default.Home, Icons.Outlined.Home),
    TopLevel(LibraryRoute(), LibraryRoute::class, R.string.tab_library, Icons.Default.LibraryMusic, Icons.Outlined.LibraryMusic),
    TopLevel(FolderRoute(), FolderRoute::class, R.string.tab_folders, Icons.Default.Folder, Icons.Outlined.Folder),
    TopLevel(QueuesRoute, QueuesRoute::class, R.string.tab_queues, Icons.AutoMirrored.Filled.QueueMusic, Icons.AutoMirrored.Outlined.QueueMusic),
    TopLevel(DiscoverRoute, DiscoverRoute::class, R.string.tab_discover, Icons.Default.Explore, Icons.Outlined.Explore),
)

/** Curva «emphasized decelerate»: arranca con decisión y se posa suavemente. */
private val NavEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private const val NavMs = 300
private const val NavBackMs = 250
private const val NavFadeInMs = 210
private const val NavFadeInDelayMs = 60
private const val NavFadeOutMs = 90
/** Desplazamiento del eje X: una fracción pequeña del ancho, suficiente para dar dirección. */
private const val NavAxisOffset = 0.08f

private fun tabEnter(): EnterTransition =
    fadeIn(tween(NavFadeInMs, delayMillis = NavFadeInDelayMs, easing = LinearEasing))

private fun tabExit(): ExitTransition = fadeOut(tween(NavFadeOutMs, easing = LinearEasing))

private fun axisEnter(forward: Boolean): EnterTransition =
    slideInHorizontally(tween(if (forward) NavMs else NavBackMs, easing = NavEasing)) { w ->
        val d = (w * NavAxisOffset).toInt()
        if (forward) d else -d
    } + fadeIn(tween(NavFadeInMs, delayMillis = NavFadeInDelayMs, easing = LinearEasing))

private fun axisExit(forward: Boolean): ExitTransition =
    slideOutHorizontally(tween(if (forward) NavMs else NavBackMs, easing = NavEasing)) { w ->
        val d = (w * NavAxisOffset).toInt()
        if (forward) -d else d
    } + fadeOut(tween(NavFadeOutMs, easing = LinearEasing))

private fun predictiveAxisEnter(): EnterTransition =
    slideInHorizontally(tween(NavBackMs, easing = LinearEasing)) { w -> -(w * NavAxisOffset).toInt() } +
        fadeIn(tween(NavBackMs, easing = LinearEasing))

private fun predictiveAxisExit(): ExitTransition =
    slideOutHorizontally(tween(NavBackMs, easing = LinearEasing)) { w -> (w * NavAxisOffset).toInt() } +
        fadeOut(tween(NavBackMs, easing = LinearEasing))

/** Cambio entre dos pestañas distintas de la barra inferior (no una subpantalla). */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.isTabSwitch(): Boolean {
    val from = topLevels.firstOrNull { initialState.destination.hasRoute(it.routeClass) } ?: return false
    val to = topLevels.firstOrNull { targetState.destination.hasRoute(it.routeClass) } ?: return false
    return from != to
}

/**
 * Destino con fondo opaco: durante el deslizamiento una pantalla tapa a la otra por completo.
 * Las pantallas no pintan fondo propio (lo pone [PlayerSheetScaffold]).
 */
private inline fun <reified T : Any> NavGraphBuilder.screen(
    noinline content: @Composable (NavBackStackEntry) -> Unit,
) = composable<T> { entry ->
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content(entry) }
}

@Composable
fun AppRoot(vm: AppViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val s = settings ?: return // evita un parpadeo de tema mientras carga DataStore
    val dark = when (s.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MusikaTheme(darkTheme = dark, dynamicColor = s.dynamicColor, pureBlack = s.pureBlack) {
        // Pantalla de permiso; MainScaffold lo vuelve a ajustar con el reproductor
        SystemBarsAppearance(lightBackground = !dark)
        val context = LocalContext.current
        var granted by remember { mutableStateOf(hasAudioPermission(context)) }
        // Se comprueba al volver a la app por si se cambió en los ajustes del sistema
        LifecycleResumeEffect(Unit) {
            val now = hasAudioPermission(context)
            if (now && !granted) vm.onPermissionGranted()
            granted = now
            onPauseOrDispose {}
        }
        if (granted) {
            MainScaffold(vm)
        } else {
            // PermissionScreen ya aplica los márgenes del sistema: el Scaffold no reserva ninguno
            Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0)) { padding ->
                Box(Modifier.padding(padding)) {
                    PermissionScreen { ok ->
                        if (ok) vm.onPermissionGranted()
                        granted = ok
                    }
                }
            }
        }
    }
}

@Composable
private fun MainScaffold(appVm: AppViewModel) {
    val nav = rememberNavController()
    val player: PlayerViewModel = hiltViewModel()
    val playerState by player.state.collectAsStateWithLifecycle()
    val currentTrack by player.currentTrack.collectAsStateWithLifecycle()
    val sheet = rememberPlayerSheetState()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val backStack by nav.currentBackStackEntryAsState()
    val destination = backStack?.destination
    // Los editores van a pantalla completa: sin barra inferior ni reproductor
    val fullScreenRoute = destination?.let { it.hasRoute(TagEditorRoute::class) || it.hasRoute(LyricsEditorRoute::class) } == true

    // Desde la notificación: reproductor desplegado y por encima de cualquier editor abierto
    val openPlayer by appVm.openPlayer.collectAsStateWithLifecycle()
    LaunchedEffect(openPlayer, currentTrack != null) {
        if (openPlayer && currentTrack != null) {
            if (fullScreenRoute) nav.popBackStack()
            sheet.expand()
            appVm.consumeOpenPlayer()
        }
    }

    // Accesos directos del icono del launcher (App Shortcuts)
    val shortcut by appVm.shortcut.collectAsStateWithLifecycle()
    LaunchedEffect(shortcut) {
        val s = shortcut ?: return@LaunchedEffect
        appVm.consumeShortcut()
        when (s) {
            AppShortcut.SHUFFLE_ALL -> appVm.shuffleAllLibrary()
            AppShortcut.FAVORITES -> {
                sheet.collapse()
                nav.navigate(FavoritesRoute)
            }
            AppShortcut.SEARCH -> {
                sheet.collapse()
                nav.navigate(SearchRoute)
            }
        }
    }

    // «No me gusta» pulsado fuera de la app (bloqueo, Android Auto): con la app ya a la vista se
    // borran los archivos que necesitan la confirmación del sistema
    val pendingDeletions by appVm.pendingDeletions.collectAsStateWithLifecycle()
    var deletionInFlight by rememberSaveable { mutableStateOf(false) }
    val deletionScope = rememberCoroutineScope()
    val deletionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        // Hasta procesar el resultado no se vuelve a mirar la lista: si no, se pediría otra vez
        // el borrado de archivos que el sistema acaba de eliminar
        deletionScope.launch {
            appVm.onDeletionResult(r.resultCode == Activity.RESULT_OK)
            deletionInFlight = false
        }
    }
    LaunchedEffect(pendingDeletions, deletionInFlight) {
        if (pendingDeletions.isEmpty() || deletionInFlight) return@LaunchedEffect
        appVm.deletionRequest()?.let {
            deletionInFlight = true
            deletionLauncher.launch(IntentSenderRequest.Builder(it).build())
        }
    }

    LaunchedEffect(Unit) {
        appVm.messages.messages.collect { m ->
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(
                message = context.resources.getString(m.res, *m.args.toTypedArray()),
                actionLabel = m.actionRes?.let(context.resources::getString),
                // Con botón, Material lo dejaría fijo hasta pulsarlo: se quita solo como los demás
                duration = if (m.actionRes != null) androidx.compose.material3.SnackbarDuration.Long else androidx.compose.material3.SnackbarDuration.Short,
            )
            if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) m.onAction?.invoke()
        }
    }

    fun navigateTopLevel(route: Any, restore: Boolean = true) {
        nav.navigate(route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = restore
        }
    }

    /** Desde el reproductor: se recoge y se navega, para que la pantalla de destino quede a la vista. */
    fun fromPlayer(navigate: () -> Unit) {
        sheet.collapse()
        navigate()
    }

    val libraryNav = LibraryNav(
        toAlbum = { nav.navigate(AlbumRoute(it)) },
        toArtist = { nav.navigate(ArtistRoute(it)) },
        toGenre = { nav.navigate(GenreRoute(it)) },
        toFavorites = { nav.navigate(FavoritesRoute) },
        toSmartPlaylist = { nav.navigate(SmartPlaylistRoute(it.name)) },
        toCustomSmartPlaylist = { nav.navigate(CustomSmartPlaylistRoute(it)) },
        toSmartPlaylistEditor = { nav.navigate(SmartPlaylistEditorRoute(it)) },
        toPlaylist = { nav.navigate(PlaylistRoute(it)) },
        toSettings = { nav.navigate(SettingsRoute) },
        toEditTags = { nav.navigate(TagEditorRoute(it)) },
        toEditLyrics = { nav.navigate(LyricsEditorRoute(it)) },
        toSearch = { nav.navigate(SearchRoute) },
    )
    val homeNav = HomeNav(
        toFavorites = { nav.navigate(FavoritesRoute) },
        toFolders = { navigateTopLevel(FolderRoute()) },
        toLibraryPage = { page -> navigateTopLevel(LibraryRoute(page), restore = false) },
        toAlbum = { nav.navigate(AlbumRoute(it)) },
        toQueues = { navigateTopLevel(QueuesRoute) },
        toSettings = { nav.navigate(SettingsRoute) },
        toSearch = { nav.navigate(SearchRoute) },
        toArtist = { nav.navigate(ArtistRoute(it)) },
        toStats = { nav.navigate(StatsRoute) },
    )

    // Paleta de la carátula: tiñe el mini-reproductor y da el fondo de la pantalla completa
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val palette = rememberArtworkPalette(currentTrack?.contentUri, colors.background, dark)
    val miniColor = lerp(colors.surfaceContainerHigh, palette.primary, if (dark) 0.55f else 0.35f)
    val appSettings by appVm.settings.collectAsStateWithLifecycle()
    val accentSeed = if (appSettings?.artworkAccent == true) palette.vibrant else Color.Unspecified

    // Iconos de la barra de estado según el fondo real en la zona superior (primary + velo del reproductor).
    // derivedStateOf: solo recompone al cruzar el umbral, no en cada fotograma del gesto.
    val playerOnTop by remember { derivedStateOf { sheet.fraction > 0.5f } }
    val playerVisible by remember { derivedStateOf { sheet.fraction > 0.01f } }
    val topVeil = if (dark) Color.Black else Color.White
    val playerTopColor = lerp(palette.primary, topVeil, if (dark) 0.30f else 0.40f)
    SystemBarsAppearance(
        lightBackground = if (playerOnTop && playerState.queueSize > 0) playerTopColor.luminance() > 0.5f else colors.background.luminance() > 0.5f,
    )


    ArtworkAccentTheme(accentSeed) {
    // Las filas de canciones animan su indicador cuando suena algo
    CompositionLocalProvider(
        LocalPlaybackActive provides playerState.showPause,
        LocalSwipeToQueue provides (appSettings?.swipeToQueue ?: true),
    ) {
    // «Añadir a una lista…» disponible en cualquier pantalla, también en el reproductor
    PlaylistPickerHost {
        BoxWithConstraints(Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp
        val selectTab: (TopLevel) -> Unit = { top ->
            // API pública: lanza IllegalArgumentException si la pestaña no está en la pila
            val root = runCatching { nav.getBackStackEntry(top.routeClass) }.getOrNull()
            if (root != null) nav.popBackStack(root.destination.id, inclusive = false)
            else navigateTopLevel(top.route)
        }
        Row(Modifier.fillMaxSize()) {
            if (useRail && !fullScreenRoute && !playerOnTop) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxHeight(),
                ) {
                    Spacer(Modifier.height(12.dp))
                    topLevels.forEach { top ->
                        val selected = destination?.hierarchy?.any { it.hasRoute(top.routeClass) } == true
                        NavigationRailItem(
                            selected = selected,
                            onClick = { selectTab(top) },
                            icon = { Icon(if (selected) top.icon else top.iconOff, null) },
                            label = {
                                Text(
                                    stringResource(top.label), maxLines = 1,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            colors = NavigationRailItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                selectedIconColor = MaterialTheme.colorScheme.onSurface,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
        PlayerSheetScaffold(
            state = sheet,
            showPlayer = playerState.queueSize > 0,
            showChrome = !fullScreenRoute,
            miniContainerColor = miniColor,
            artworkUri = currentTrack?.contentUri,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (!useRail) {
                    // Barra inferior translúcida con degradado sutil y línea superior
                    val navBg = MaterialTheme.colorScheme.surfaceContainerLow
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(navBg.copy(alpha = 0.88f), navBg.copy(alpha = 0.98f)))),
                    ) {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        NavigationBar(containerColor = Color.Transparent, tonalElevation = 0.dp) {
                            topLevels.forEach { top ->
                                val selected = destination?.hierarchy?.any { it.hasRoute(top.routeClass) } == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { selectTab(top) },
                                    icon = { Icon(if (selected) top.icon else top.iconOff, null) },
                                    label = {
                                        Text(
                                            stringResource(top.label), maxLines = 1,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        indicatorColor = Color.Transparent,
                                        selectedIconColor = MaterialTheme.colorScheme.onSurface,
                                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                )
                            }
                        }
                    }
                }
            },
            mini = { expand -> MiniPlayer(player, onOpen = expand) },
            full = {
                NowPlayingScreen(
                    vm = player,
                    palette = palette,
                    isVisible = playerVisible,
                    onCollapse = sheet::collapse,
                    onOpenAllQueues = { fromPlayer { navigateTopLevel(QueuesRoute) } },
                    onOpenAlbum = { id -> fromPlayer { nav.navigate(AlbumRoute(id)) } },
                    onOpenArtist = { name -> fromPlayer { nav.navigate(ArtistRoute(name)) } },
                    onOpenEqualizer = { fromPlayer { nav.navigate(EqualizerRoute) } },
                    onEditTags = { id -> fromPlayer { nav.navigate(TagEditorRoute(listOf(id))) } },
                    onEditLyrics = { id -> fromPlayer { nav.navigate(LyricsEditorRoute(id)) } },
                )
            },
        ) { padding ->
            // Igual que Mis Podcast: entre pestañas, fundido cruzado; en el resto, eje X corto
            // (una fracción pequeña del ancho) con fundido, más rápido al volver. El gesto de
            // atrás predictivo usa curvas lineales para que la transición siga al dedo.
            NavHost(
                nav,
                startDestination = HomeRoute,
                modifier = Modifier.fillMaxSize().padding(padding),
                enterTransition = { if (isTabSwitch()) tabEnter() else axisEnter(forward = true) },
                exitTransition = { if (isTabSwitch()) tabExit() else axisExit(forward = true) },
                popEnterTransition = { if (isTabSwitch()) tabEnter() else axisEnter(forward = false) },
                popExitTransition = { if (isTabSwitch()) tabExit() else axisExit(forward = false) },
                predictivePopEnterTransition = {
                    if (isTabSwitch()) fadeIn(tween(NavBackMs, easing = LinearEasing)) else predictiveAxisEnter()
                },
                predictivePopExitTransition = {
                    if (isTabSwitch()) fadeOut(tween(NavBackMs, easing = LinearEasing)) else predictiveAxisExit()
                },
            ) {
                screen<SearchRoute> {
                    SearchScreen(
                        libraryNav,
                        onBack = { nav.popBackStack() },
                        onOpenFolder = { volume, path -> nav.navigate(FolderRoute(volume, path)) },
                    )
                }
                screen<HomeRoute> { HomeScreen(homeNav) }
                screen<LibraryRoute> { entry -> LibraryScreen(libraryNav, initialPage = entry.toRoute<LibraryRoute>().page) }
                screen<FolderRoute> { entry ->
                    val route = entry.toRoute<FolderRoute>()
                    FoldersScreen(
                        nav = libraryNav,
                        onOpenFolder = { volume, path -> nav.navigate(FolderRoute(volume, path)) },
                        onBack = if (route.volume != null) ({ nav.popBackStack() }) else null,
                    )
                }
                screen<QueuesRoute> {
                    QueuesScreen(
                        onOpenQueue = { nav.navigate(QueueDetailRoute(it)) },
                        onSearch = { nav.navigate(SearchRoute) },
                        onSettings = { nav.navigate(SettingsRoute) },
                    )
                }
                screen<QueueDetailRoute> { QueueDetailScreen(libraryNav, onBack = { nav.popBackStack() }) }
                screen<AlbumRoute> { AlbumScreen(libraryNav, onBack = { nav.popBackStack() }) }
                screen<ArtistRoute> { ArtistScreen(libraryNav, onBack = { nav.popBackStack() }) }
                screen<GenreRoute> { GenreScreen(libraryNav, onBack = { nav.popBackStack() }) }
                screen<FavoritesRoute> { FavoritesScreen(libraryNav, onBack = { nav.popBackStack() }) }
                screen<CustomSmartPlaylistRoute> { CustomSmartPlaylistScreen(libraryNav, onBack = { nav.popBackStack() }) }
                screen<SmartPlaylistEditorRoute> { SmartPlaylistEditorScreen(onBack = { nav.popBackStack() }) }
                screen<SmartPlaylistRoute> { SmartPlaylistScreen(libraryNav, onBack = { nav.popBackStack() }) }
                screen<PlaylistRoute> { PlaylistScreen(libraryNav, onBack = { nav.popBackStack() }) }
                screen<SettingsRoute> {
                    SettingsScreen(
                        onBack = { nav.popBackStack() },
                        onOpenEqualizer = { nav.navigate(EqualizerRoute) },
                        onOpenDownloads = { nav.navigate(DownloadsRoute) },
                        onOpenDuplicates = { nav.navigate(DuplicatesRoute) },
                        onOpenDamagedFiles = { nav.navigate(DamagedFilesRoute) },
                        onOpenExcludedFolders = { nav.navigate(ExcludedFoldersRoute) },
                        onOpenStats = { nav.navigate(StatsRoute) },
                    )
                }
                screen<DuplicatesRoute> { DuplicatesScreen(onBack = { nav.popBackStack() }) }
                screen<DamagedFilesRoute> { DamagedFilesScreen(onBack = { nav.popBackStack() }) }
                screen<EqualizerRoute> { EqualizerScreen(onBack = { nav.popBackStack() }) }
                screen<DiscoverRoute> {
                    DiscoverScreen(
                        onOpenArtist = { name, seed -> nav.navigate(DiscoverArtistRoute(name, seed)) },
                        onOpenPlaylist = { url, title, subtitle, art, isMix -> nav.navigate(DiscoverPlaylistRoute(url, title, subtitle, art, isMix)) },
                        onOpenDownloads = { nav.navigate(DownloadsRoute) },
                        onOpenSettings = { nav.navigate(SettingsRoute) },
                    )
                }
                screen<DiscoverArtistRoute> { DiscoverArtistScreen(onBack = { nav.popBackStack() }) }
                screen<DiscoverPlaylistRoute> { DiscoverPlaylistScreen(onBack = { nav.popBackStack() }) }
                screen<DownloadsRoute> { DownloadsScreen(onBack = { nav.popBackStack() }) }
                screen<TagEditorRoute> { TagEditorScreen(onBack = { nav.popBackStack() }) }
                screen<LyricsEditorRoute> { LyricsEditorScreen(onBack = { nav.popBackStack() }) }
                screen<ExcludedFoldersRoute> { ExcludedFoldersScreen(onBack = { nav.popBackStack() }) }
                screen<StatsRoute> {
                    com.ferlagod.musika.ui.stats.StatsScreen(
                        onBack = { nav.popBackStack() },
                        onOpenAlbum = { nav.navigate(AlbumRoute(it)) },
                        onOpenArtist = { nav.navigate(ArtistRoute(it)) },
                        onOpenGenre = { nav.navigate(GenreRoute(it)) },
                    )
                }
            }
        }
            }
        }
        }
    }}}
}
