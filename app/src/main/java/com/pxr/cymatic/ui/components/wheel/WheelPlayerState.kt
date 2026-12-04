package com.pxr.cymatic.ui.components.wheel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.media3.session.MediaController
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.currentBackStackEntryAsState
import com.pxr.cymatic.data.store.SettingsStore
import com.pxr.cymatic.data.store.WheelPageState
import com.pxr.cymatic.data.store.currentWheelPageState
import com.pxr.cymatic.data.store.setWheelPageState
import com.pxr.cymatic.data.store.wheelPageStateFlow
import com.pxr.cymatic.ui.components.common.WheelNavigation
import com.pxr.cymatic.ui.navigation.LEGACY_LYRICS_ROUTE
import com.pxr.cymatic.ui.navigation.Screen
import com.pxr.cymatic.ui.navigation.legacyPlayerRoutes
import com.pxr.cymatic.ui.navigation.resolveScreenRoute
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

internal const val MUSIC_BROWSER_ROUTE = "wheel_music"

internal enum class WheelPanel {
    BROWSER,
    NOW_PLAYING,
    QUICK_SETTINGS,
    TRACK_ACTIONS;

    val isPlaybackMenu: Boolean
        get() = this == QUICK_SETTINGS || this == TRACK_ACTIONS
}

internal class WheelPlayerState(
    var nav: NavHostController,
    var wheel: WheelNavigation,
    panel: WheelPanel = WheelPanel.BROWSER,
    previousPanel: WheelPanel = WheelPanel.BROWSER,
    coverVisible: Boolean = true,
    coverDefault: Boolean = true,
    lyricsVisible: Boolean = false,
    browserRoute: String = Screen.AllSongs.createRoute(),
    browserRoot: String = libraryRoot(browserRoute),
    internal var needsBackStackRestore: Boolean = false,
) {
    var panel by mutableStateOf(panel)
        private set

    var previousPanel by mutableStateOf(previousPanel)
        private set

    var coverVisible by mutableStateOf(coverVisible)
        private set

    var lyricsVisible by mutableStateOf(lyricsVisible)
        private set

    var coverDefault by mutableStateOf(coverDefault)
        private set

    var browserRoute by mutableStateOf(browserRoute.currentLibraryRoute())
        private set

    var browserRoot by
    mutableStateOf(
        if (browserRoot == MUSIC_BROWSER_ROUTE) libraryRoot(this.browserRoute) else browserRoot
    )
        private set

    private var seeking = false
    private var resumeAfterSeek = false
    private var seekPositionMs: Long? = null

    val blocksBrowserInput: Boolean
        get() = wheel.overlay != null

    val controlsTransport: Boolean
        get() = panel == WheelPanel.NOW_PLAYING && !blocksBrowserInput

    val usesNowPlayingControls: Boolean
        get() = controlsTransport && !lyricsVisible

    val showingLyrics: Boolean
        get() = panel == WheelPanel.NOW_PLAYING && lyricsVisible

    fun beginSeek(controller: MediaController?) {
        val player = controller ?: return
        if (seeking) return
        seeking = true
        resumeAfterSeek = player.isPlaying || player.playWhenReady
        seekPositionMs = player.currentPosition
        if (resumeAfterSeek) player.pause()
    }

    fun seekBy(controller: MediaController?, durationMs: Long?, deltaMs: Long) {
        val player = controller ?: return
        beginSeek(player)
        val base = seekPositionMs ?: player.currentPosition
        val next = (base + deltaMs).coerceIn(0L, durationMs ?: Long.MAX_VALUE)
        seekPositionMs = next
        player.seekTo(next)
    }

    fun endSeek(controller: MediaController?) {
        if (!seeking) return
        val shouldResume = resumeAfterSeek
        seeking = false
        resumeAfterSeek = false
        seekPositionMs = null
        if (shouldResume) {
            controller?.prepare()
            controller?.play()
        }
    }

    fun clearDialogs() {
        wheel.clearOverlays()
    }

    fun rememberBrowser(entry: NavBackStackEntry?) {
        wheel.activeOwner = entry
        panel = entry?.destination?.route.routePanel()
        previousPanel = nav.previousBackStackEntry?.destination?.route.routePanel()
        val route = entry?.musicBrowserRoute()?.currentLibraryRoute() ?: return
        browserRoute = route
        browserRoot = libraryRoot(route)
    }

    fun mainMenu() {
        val previous = nav.currentBackStackEntry
        if (
            nav.currentDestination?.route != Screen.Home.route &&
            !nav.popBackStack(Screen.Home.route, false, saveState = true)
        ) {
            nav.navigate(Screen.Home.route) {
                popUpTo(nav.graph.id) { saveState = true }
                launchSingleTop = true
            }
        }
        if (nav.currentBackStackEntry === previous) clearDialogs()
    }

    fun back() {
        when {
            wheel.overlay != null -> wheel.overlay?.onDismiss?.invoke()
            wheel.pageBack != null -> wheel.pageBack?.invoke()
            nav.currentDestination?.route == Screen.Home.route -> Unit
            else -> if (!nav.popBackStack()) mainMenu()
        }
    }

    fun nowPlaying() {
        if (panel.isPlaybackMenu && previousPanel == WheelPanel.NOW_PLAYING) {
            nav.popBackStack()
            return
        }
        val route = nav.currentDestination?.route
        if (route == Screen.NowPlaying.route) {
            clearDialogs()
            return
        }
        nav.navigate(Screen.NowPlaying.route) {
            if (panel.isPlaybackMenu || route == LEGACY_LYRICS_ROUTE) {
                nav.currentDestination?.id?.let { popUpTo(it) { inclusive = true } }
            }
            launchSingleTop = true
        }
    }

    fun lyrics() {
        lyricsVisible = true
        nowPlaying()
    }

    fun restoreLyricsRoute() {
        if (nav.currentDestination?.route != LEGACY_LYRICS_ROUTE) return
        nav.popBackStack()
        lyrics()
    }

    fun toggleLyrics() {
        if (panel == WheelPanel.NOW_PLAYING) lyricsVisible = !lyricsVisible else lyrics()
    }

    fun browse() {
        val previous = nav.currentBackStackEntry
        if (nav.currentBackStackEntry?.musicBrowserRoute() != null) {
            clearDialogs()
            return
        }
        if (!nav.popBackStack(browserRoute, false)) {
            nav.navigate(browserRoot) {
                launchSingleTop = true
                restoreState = true
            }
        }
        if (nav.currentBackStackEntry === previous) clearDialogs()
    }

    fun quickSettings() = open(Screen.QuickSettings.route)

    fun trackActions() = open(Screen.TrackActions.route)

    fun open(route: String) {
        val previous = nav.currentBackStackEntry
        nav.navigate(route) { launchSingleTop = true }
        if (nav.currentBackStackEntry === previous) clearDialogs()
    }

    fun toggleCover() {
        coverVisible = !coverVisible
    }

    fun updateCoverDefault(visible: Boolean) {
        if (coverDefault == visible) return
        coverDefault = visible
        coverVisible = visible
    }

    internal fun applyPersistedState(saved: WheelPageState) {
        browserRoute = saved.browserRoute.currentLibraryRoute()
        browserRoot = libraryRoot(browserRoute)
        lyricsVisible = saved.lyricsVisible
    }
}

private fun String.currentLibraryRoute(): String =
    if (this == MUSIC_BROWSER_ROUTE) Screen.AllSongs.createRoute() else this

private fun libraryRoot(route: String): String =
    when (route.substringBefore('/').substringBefore('?')) {
        "artist",
        "artists" -> Screen.Artists.route

        "album",
        "albums" -> Screen.Albums.route

        "playlist",
        "playlists" -> Screen.Playlists.route

        else -> Screen.AllSongs.createRoute()
    }

private fun String.toWheelPanel(): WheelPanel =
    if (this == "LYRICS") WheelPanel.NOW_PLAYING
    else WheelPanel.entries.firstOrNull { it.name == this } ?: WheelPanel.BROWSER

@Composable
internal fun rememberWheelPlayerState(
    nav: NavHostController,
    wheel: WheelNavigation,
    coverDefault: Boolean,
): WheelPlayerState {
    val saver =
        remember(nav, wheel) {
            listSaver<WheelPlayerState, Any>(
                save = {
                    listOf(
                        it.panel.name,
                        it.previousPanel.name,
                        it.coverVisible,
                        it.browserRoute,
                        it.browserRoot,
                        it.coverDefault,
                        it.lyricsVisible,
                    )
                },
                restore = {
                    WheelPlayerState(
                        nav = nav,
                        wheel = wheel,
                        panel = (it[0] as String).toWheelPanel(),
                        previousPanel = (it[1] as String).toWheelPanel(),
                        coverVisible = it[2] as Boolean,
                        coverDefault = it.getOrNull(5) as? Boolean ?: coverDefault,
                        lyricsVisible = it.getOrNull(6) as? Boolean
                            ?: ("LYRICS" in it.take(2)),
                        browserRoute = it[3] as String,
                        browserRoot = it[4] as String,
                        needsBackStackRestore = false,
                    )
                },
            )
        }
    val state =
        rememberSaveable(saver = saver) {
            val saved = SettingsStore.currentWheelPageState
            WheelPlayerState(
                nav = nav,
                wheel = wheel,
                panel = saved?.panel?.toWheelPanel() ?: WheelPanel.BROWSER,
                previousPanel = saved?.previousPanel?.toWheelPanel() ?: WheelPanel.BROWSER,
                coverVisible = coverDefault,
                coverDefault = coverDefault,
                lyricsVisible = saved?.lyricsVisible == true,
                browserRoute = saved?.browserRoute ?: Screen.AllSongs.createRoute(),
                browserRoot = saved?.browserRoot ?: Screen.AllSongs.createRoute(),
                needsBackStackRestore = true,
            )
        }
    state.nav = nav
    state.wheel = wheel
    state.wheel.activeOwner = nav.currentBackStackEntry
    LaunchedEffect(coverDefault) { state.updateCoverDefault(coverDefault) }
    val entry by nav.currentBackStackEntryAsState()
    DisposableEffect(nav, state) {
        val listener = NavController.OnDestinationChangedListener { _, _, _ ->
            state.rememberBrowser(nav.currentBackStackEntry)
        }
        nav.addOnDestinationChangedListener(listener)
        onDispose { nav.removeOnDestinationChangedListener(listener) }
    }

    LaunchedEffect(state, nav) {
        snapshotFlow { entry }.filterNotNull().first()
        val navigator =
            runCatching { nav.navigatorProvider.getNavigator<ComposeNavigator>("composable") }
                .getOrNull() ?: return@LaunchedEffect
        if (state.needsBackStackRestore) {
            val saved =
                SettingsStore.currentWheelPageState ?: SettingsStore.wheelPageStateFlow.first()
            if (saved != null) {
                val currentRoutes = navigator.backStack.value.mapNotNull { it.resolvedRoute() }
                if (currentRoutes.size <= 1 && saved.backStack.isNotEmpty()) {
                    saved.backStack
                        .migrateLyricsRoute()
                        .filterNot { it == MUSIC_BROWSER_ROUTE }
                        .dropWhile { it == Screen.Home.route }
                        .forEach { route ->
                            runCatching { nav.navigate(route) { launchSingleTop = true } }
                        }
                }
                if (currentRoutes.size <= 1) {
                    legacyPlayerRoutes(saved.panel, saved.previousPanel, saved.backStack).forEach {
                        nav.navigate(it)
                    }
                }
                state.applyPersistedState(saved)
            }
            state.needsBackStackRestore = false
        }
        combine(
            snapshotFlow {
                WheelPageState(
                    panel = state.panel.name,
                    previousPanel = state.previousPanel.name,
                    browserRoute = state.browserRoute,
                    browserRoot = state.browserRoot,
                    lyricsVisible = state.lyricsVisible,
                )
            },
            navigator.backStack,
        ) { pageState, backStackEntries ->
            val routes =
                backStackEntries
                    .mapNotNull { it.resolvedRoute() }
                    .migrateLyricsRoute()
                    .ifEmpty {
                        listOf(Screen.Home.route)
                    }
            pageState.copy(backStack = routes)
        }
            .distinctUntilChanged()
            .collectLatest { pageState -> SettingsStore.setWheelPageState(pageState) }
    }
    return state
}

private fun List<String>.migrateLyricsRoute(): List<String> = buildList {
    for (route in this@migrateLyricsRoute) {
        if (route == LEGACY_LYRICS_ROUTE) {
            while (lastOrNull().routePanel().isPlaybackMenu) removeAt(lastIndex)
            if (lastOrNull() != Screen.NowPlaying.route) add(Screen.NowPlaying.route)
        } else {
            add(route)
        }
    }
}

private fun NavBackStackEntry.resolvedRoute(): String? {
    musicBrowserRoute()?.let {
        return it
    }
    return resolveScreenRoute(destination.route ?: return null) { arguments?.getString(it) }
}

private fun NavBackStackEntry.musicBrowserRoute(): String? {
    val artist = arguments?.getString("artistName")
    val album = arguments?.getString("albumName")
    val scrollId = arguments?.getString("scrollId")?.toLongOrNull()
    return when (destination.route) {
        MUSIC_BROWSER_ROUTE -> MUSIC_BROWSER_ROUTE
        Screen.AllSongs.route -> Screen.AllSongs.createRoute(scrollId)
        Screen.Artists.route -> Screen.Artists.route
        Screen.ArtistAlbums.route -> artist?.let { Screen.ArtistAlbums.createRoute(it) }
        Screen.ArtistSongs.route -> artist?.let { Screen.ArtistSongs.createRoute(it, scrollId) }
        Screen.ArtistAlbumSongs.route ->
            if (artist != null && album != null) {
                Screen.ArtistAlbumSongs.createRoute(artist, album, scrollId)
            } else {
                null
            }

        Screen.Albums.route -> Screen.Albums.route
        Screen.AlbumSongs.route -> album?.let { Screen.AlbumSongs.createRoute(it, scrollId) }
        Screen.Playlists.route -> Screen.Playlists.route
        Screen.PlaylistSongs.route ->
            arguments?.getString("playlistId")?.toLongOrNull()?.let {
                Screen.PlaylistSongs.createRoute(it, scrollId)
            }

        else -> null
    }
}

private fun String?.routePanel(): WheelPanel =
    when (this) {
        Screen.NowPlaying.route, LEGACY_LYRICS_ROUTE -> WheelPanel.NOW_PLAYING
        Screen.QuickSettings.route -> WheelPanel.QUICK_SETTINGS
        Screen.TrackActions.route -> WheelPanel.TRACK_ACTIONS
        else -> WheelPanel.BROWSER
    }
