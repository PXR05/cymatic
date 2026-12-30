package com.pxr.cymatic.ui.components.wheel

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.navigation.compose.currentBackStackEntryAsState
import com.pxr.cymatic.R
import com.pxr.cymatic.ui.components.list.NavigationItem
import com.pxr.cymatic.ui.components.list.NavigationList
import com.pxr.cymatic.ui.components.pixelIcon
import com.pxr.cymatic.ui.components.screen.BaseScreen
import com.pxr.cymatic.ui.locals.LocalMediaController
import com.pxr.cymatic.ui.navigation.LEGACY_LYRICS_ROUTE
import com.pxr.cymatic.ui.navigation.MusicNavHost
import com.pxr.cymatic.ui.navigation.Screen
import com.pxr.cymatic.ui.screens.settings.InterfaceSettingsScreen
import com.pxr.cymatic.ui.state.PlaybackState

@Composable
internal fun WheelBrowser(
    state: WheelPlayerState,
    playback: PlaybackState,
    volume: Int,
    maxVolume: Int,
    overlay: @Composable () -> Unit,
) {
    val controller = LocalMediaController.current
    val currentEntry by state.nav.currentBackStackEntryAsState()
    val canGoBack =
        state.wheel.overlay != null ||
            state.wheel.pageBack != null ||
            currentEntry?.destination?.route != Screen.Home.route
    BackHandler(enabled = canGoBack, onBack = state::back)
    MusicNavHost(
        footer = {
            WheelPlaybackBar(
                title = controller?.currentMediaItem?.mediaMetadata?.title?.toString(),
                isPlaying = playback.isPlaying,
                onNowPlaying = state::nowPlaying,
            )
        },
        overlay = overlay,
        contentModifier =
            if (state.blocksBrowserInput) Modifier.clearAndSetSemantics {} else Modifier,
        home = { MainMenu(state) },
        settingsItems =
            listOf(
                NavigationItem("Interface", icon = pixelIcon(R.drawable.ic_pixel_interface)) {
                    state.open(Screen.InterfaceSettings.route)
                }
            ),
        additionalRoutes =
            mapOf(
                Screen.NowPlaying.route to
                        {
                            WheelNowPlaying(
                                playback,
                                volume,
                                maxVolume,
                                state.coverVisible,
                                lyricsVisible = state.lyricsVisible,
                                onToggleCover = state::toggleCover,
                                onToggleLyrics = state::toggleLyrics,
                                onSeek = { position ->
                                    controller?.takeIf {
                                        it.currentMediaItem?.mediaId == playback.currentMediaId
                                    }?.seekTo(position)
                                },
                                onSeekStart = { state.beginSeek(controller) },
                                onSeekEnd = { state.endSeek(controller) },
                            )
                        },
                Screen.QuickSettings.route to
                        {
                            WheelPlayerMenu(state, playback, controller, trackActions = false)
                        },
                Screen.TrackActions.route to
                        {
                            WheelPlayerMenu(state, playback, controller, trackActions = true)
                        },
                LEGACY_LYRICS_ROUTE to {
                    LaunchedEffect(state) { state.restoreLyricsRoute() }
                },
                Screen.Queue.route to { WheelQueueScreen(onNowPlaying = state::nowPlaying) },
                Screen.InterfaceSettings.route to { InterfaceSettingsScreen() },
                Screen.TextScrollingSettings.route to
                        {
                            InterfaceSettingsScreen(Screen.TextScrollingSettings.route)
                        },
            ),
    )
}

@Composable
private fun MainMenu(state: WheelPlayerState) {
    BaseScreen(title = "Main menu") {
        NavigationList(
            listOf(
                NavigationItem(
                    "Now Playing",
                    icon = pixelIcon(R.drawable.ic_pixel_headphone),
                    onClick = state::nowPlaying,
                ),
                NavigationItem(
                    "All Songs",
                    icon = pixelIcon(R.drawable.ic_pixel_music_note),
                    onClick = { state.open(Screen.AllSongs.createRoute()) },
                ),
                NavigationItem(
                    "Artists",
                    icon = pixelIcon(R.drawable.ic_pixel_artist),
                    onClick = { state.open(Screen.Artists.route) },
                ),
                NavigationItem(
                    "Albums",
                    icon = pixelIcon(R.drawable.ic_pixel_disc),
                    onClick = { state.open(Screen.Albums.route) },
                ),
                NavigationItem(
                    "Playlists",
                    icon = pixelIcon(R.drawable.ic_pixel_playlist),
                    onClick = { state.open(Screen.Playlists.route) },
                ),
                NavigationItem(
                    "Current Queue",
                    icon = pixelIcon(R.drawable.ic_pixel_queue),
                    onClick = { state.open(Screen.Queue.route) },
                ),
                NavigationItem(
                    "Settings",
                    icon = pixelIcon(R.drawable.ic_pixel_settings),
                    onClick = { state.open(Screen.Settings.route) },
                ),
            )
        )
    }
}
