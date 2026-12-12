package com.ferlagod.musika.ui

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.AppSettings
import com.ferlagod.musika.domain.model.ThemeMode
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import com.ferlagod.musika.ui.common.UiMessages
import com.ferlagod.musika.ui.folders.FoldersScreen
import com.ferlagod.musika.ui.library.AlbumScreen
import com.ferlagod.musika.ui.library.ArtistScreen
import com.ferlagod.musika.ui.library.GenreScreen
import com.ferlagod.musika.ui.library.FavoritesScreen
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
import com.ferlagod.musika.ui.navigation.PlaylistRoute
import com.ferlagod.musika.ui.navigation.GenreRoute
import com.ferlagod.musika.ui.navigation.LibraryRoute
import com.ferlagod.musika.ui.navigation.HomeRoute
import com.ferlagod.musika.ui.navigation.SearchRoute
import com.ferlagod.musika.ui.search.SearchScreen
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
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
    val messages: UiMessages,
) : ViewModel() {
    val settings: StateFlow<AppSettings?> = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _openPlayer = MutableStateFlow(false)
    /** `true` cuando la notificación pidió abrir el reproductor y aún no se ha atendido. */
    val openPlayer: StateFlow<Boolean> = _openPlayer

    fun requestOpenPlayer() { _openPlayer.value = true }
    fun consumeOpenPlayer() { _openPlayer.value = false }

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
            Scaffold { _ ->
                PermissionScreen { ok ->
                    if (ok) vm.onPermissionGranted()
                    granted = ok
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

    LaunchedEffect(Unit) {
        appVm.messages.messages.collect { m ->
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(context.resources.getString(m.res, *m.args.toTypedArray()))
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

    // Iconos de la barra de estado según el fondo real: el de la app o, desplegado, el del reproductor.
    // derivedStateOf: solo recompone al cruzar la mitad, no en cada fotograma del gesto.
    val playerOnTop by remember { derivedStateOf { sheet.fraction > 0.5f } }
    SystemBarsAppearance(
        lightBackground = if (playerOnTop && playerState.queueSize > 0) palette.secondary.luminance() > 0.5f else colors.background.luminance() > 0.5f,
    )


    ArtworkAccentTheme(accentSeed) {
    // Las filas de canciones animan su indicador cuando suena algo
    CompositionLocalProvider(
        LocalPlaybackActive provides playerState.showPause,
        LocalSwipeToQueue provides (appSettings?.swipeToQueue ?: true),
    ) {
    // «Añadir a una lista…» disponible en cualquier pantalla, también en el reproductor
    PlaylistPickerHost {
        PlayerSheetScaffold(
            state = sheet,
            showPlayer = playerState.queueSize > 0,
            showChrome = !fullScreenRoute,
            miniContainerColor = miniColor,
            artworkUri = currentTrack?.contentUri,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                // Barra inferior al estilo YouTube Music: mismo fondo que la app y sin la «píldora».
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
                    topLevels.forEach { top ->
                        val selected = destination?.hierarchy?.any { it.hasRoute(top.routeClass) } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                // Si ya estamos dentro de esta pestaña (p. ej. en el ecualizador abierto desde
                                // Inicio), se vuelve a su raíz en vez de restaurar la subpantalla guardada.
                                val root = nav.currentBackStack.value
                                    .lastOrNull { it.destination.hasRoute(top.routeClass) }
                                if (root != null) nav.popBackStack(root.destination.id, inclusive = false)
                                else navigateTopLevel(top.route)
                            },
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
            },
            mini = { expand -> MiniPlayer(player, onOpen = expand) },
            full = {
                NowPlayingScreen(
                    vm = player,
                    palette = palette,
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
            // Transiciones cortas (la predeterminada es un fundido de 700 ms, que hace la app lenta)
            NavHost(
                nav,
                startDestination = HomeRoute,
                modifier = Modifier.fillMaxSize().padding(padding),
                enterTransition = { fadeIn(tween(220, delayMillis = 40)) + scaleIn(tween(260), initialScale = 0.97f) },
                exitTransition = { fadeOut(tween(120)) },
                popEnterTransition = { fadeIn(tween(220, delayMillis = 40)) + scaleIn(tween(260), initialScale = 1.03f) },
                popExitTransition = { fadeOut(tween(120)) },
            ) {
                composable<SearchRoute> {
                    SearchScreen(
                        libraryNav,
                        onBack = { nav.popBackStack() },
                        onOpenFolder = { volume, path -> nav.navigate(FolderRoute(volume, path)) },
                    )
                }
                composable<HomeRoute> { HomeScreen(homeNav) }
                composable<LibraryRoute> { entry -> LibraryScreen(libraryNav, initialPage = entry.toRoute<LibraryRoute>().page) }
                composable<FolderRoute> { entry ->
                    val route = entry.toRoute<FolderRoute>()
                    FoldersScreen(
                        nav = libraryNav,
                        onOpenFolder = { volume, path -> nav.navigate(FolderRoute(volume, path)) },
                        onBack = if (route.volume != null) ({ nav.popBackStack() }) else null,
                    )
                }
                composable<QueuesRoute> { QueuesScreen(onOpenQueue = { nav.navigate(QueueDetailRoute(it)) }) }
                composable<QueueDetailRoute> { QueueDetailScreen(libraryNav, onBack = { nav.popBackStack() }) }
                composable<AlbumRoute> { AlbumScreen(libraryNav, onBack = { nav.popBackStack() }) }
                composable<ArtistRoute> { ArtistScreen(libraryNav, onBack = { nav.popBackStack() }) }
                composable<GenreRoute> { GenreScreen(libraryNav, onBack = { nav.popBackStack() }) }
                composable<FavoritesRoute> { FavoritesScreen(libraryNav, onBack = { nav.popBackStack() }) }
                composable<PlaylistRoute> { PlaylistScreen(libraryNav, onBack = { nav.popBackStack() }) }
                composable<SettingsRoute> {
                    SettingsScreen(
                        onBack = { nav.popBackStack() },
                        onOpenEqualizer = { nav.navigate(EqualizerRoute) },
                        onOpenDownloads = { nav.navigate(DownloadsRoute) },
                        onOpenDuplicates = { nav.navigate(DuplicatesRoute) },
                        onOpenExcludedFolders = { nav.navigate(ExcludedFoldersRoute) },
                        onOpenStats = { nav.navigate(StatsRoute) },
                    )
                }
                composable<DuplicatesRoute> { DuplicatesScreen(onBack = { nav.popBackStack() }) }
                composable<EqualizerRoute> { EqualizerScreen(onBack = { nav.popBackStack() }) }
                composable<DiscoverRoute> {
                    DiscoverScreen(
                        onOpenArtist = { name, seed -> nav.navigate(DiscoverArtistRoute(name, seed)) },
                        onOpenPlaylist = { url, title, subtitle, art -> nav.navigate(DiscoverPlaylistRoute(url, title, subtitle, art)) },
                        onOpenDownloads = { nav.navigate(DownloadsRoute) },
                    )
                }
                composable<DiscoverArtistRoute> { DiscoverArtistScreen(onBack = { nav.popBackStack() }) }
                composable<DiscoverPlaylistRoute> { DiscoverPlaylistScreen(onBack = { nav.popBackStack() }) }
                composable<DownloadsRoute> { DownloadsScreen(onBack = { nav.popBackStack() }) }
                composable<TagEditorRoute> { TagEditorScreen(onBack = { nav.popBackStack() }) }
                composable<LyricsEditorRoute> { LyricsEditorScreen(onBack = { nav.popBackStack() }) }
                composable<ExcludedFoldersRoute> { ExcludedFoldersScreen(onBack = { nav.popBackStack() }) }
                composable<StatsRoute> {
                    com.ferlagod.musika.ui.stats.StatsScreen(
                        onBack = { nav.popBackStack() },
                        onOpenAlbum = { nav.navigate(AlbumRoute(it)) },
                        onOpenArtist = { nav.navigate(ArtistRoute(it)) },
                        onOpenGenre = { nav.navigate(GenreRoute(it)) },
                    )
                }
            }
        }
    }}}
}
