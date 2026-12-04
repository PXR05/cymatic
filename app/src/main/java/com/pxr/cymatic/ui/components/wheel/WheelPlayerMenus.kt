package com.pxr.cymatic.ui.components.wheel

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.pxr.cymatic.R
import com.pxr.cymatic.data.media.AudioRepository
import com.pxr.cymatic.playback.cycleRepeat
import com.pxr.cymatic.sync.LibraryLyrics
import com.pxr.cymatic.ui.components.list.NavigationItem
import com.pxr.cymatic.ui.components.list.NavigationList
import com.pxr.cymatic.ui.components.pixelIcon
import com.pxr.cymatic.ui.components.screen.BaseScreen
import com.pxr.cymatic.ui.navigation.Screen
import com.pxr.cymatic.ui.state.PlaybackState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun WheelPlayerMenu(
    state: WheelPlayerState,
    playback: PlaybackState,
    controller: MediaController?,
    trackActions: Boolean = state.panel == WheelPanel.TRACK_ACTIONS,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mediaId = playback.currentMediaId?.toLongOrNull()
    val refreshableId by produceState<Long?>(null, mediaId, trackActions) {
        value = if (trackActions || mediaId == null) null else {
            AudioRepository.getInstance(context).getAudioByIds(listOf(mediaId)).firstOrNull()
                ?.takeIf { it.sourceId != null && it.remoteId != null }?.id
        }
    }
    var refetching by remember { mutableStateOf(false) }

    BaseScreen(
        title = if (trackActions) "Track actions" else "Quick settings",
        onBackClick = state::back,
    ) {
        NavigationList(
            buildList {
                add(
                    NavigationItem(
                        "Shuffle",
                        subLabel = if (playback.isShuffling) "On" else "Off",
                        icon = pixelIcon(R.drawable.ic_pixel_shuffle),
                        checked = playback.isShuffling,
                        onClick = { controller?.shuffleModeEnabled = !playback.isShuffling },
                    )
                )
                add(
                    NavigationItem(
                        "Repeat",
                        icon = pixelIcon(R.drawable.ic_pixel_repeat),
                        checked = playback.repeatMode != Player.REPEAT_MODE_OFF,
                        subLabel =
                            when (playback.repeatMode) {
                                Player.REPEAT_MODE_ONE -> "One track"
                                Player.REPEAT_MODE_ALL -> "All tracks"
                                else -> "Off"
                            },
                        onClick = { controller?.cycleRepeat() },
                    )
                )
                add(
                    NavigationItem(
                        "Current Queue",
                        icon = pixelIcon(R.drawable.ic_pixel_queue),
                        onClick = { state.open(Screen.Queue.route) },
                    )
                )
                add(
                    NavigationItem(
                        "Equalizer",
                        icon = pixelIcon(R.drawable.ic_pixel_equalizer),
                        onClick = { state.open(Screen.EQSettings.route) },
                    )
                )
                if (trackActions) {
                    add(
                        NavigationItem(
                            "Lyrics",
                            icon = pixelIcon(R.drawable.ic_pixel_text),
                            enabled = playback.currentMediaId?.toLongOrNull() != null,
                            onClick = state::lyrics,
                        )
                    )
                    add(
                        NavigationItem(
                            "Add to Playlist",
                            icon = pixelIcon(R.drawable.ic_pixel_add),
                            enabled = playback.currentMediaId?.toLongOrNull() != null,
                            onClick = {
                                playback.currentMediaId?.toLongOrNull()?.let {
                                    state.open(Screen.AddToPlaylist.createRoute(it))
                                }
                            },
                        )
                    )
                    add(
                        NavigationItem(
                            "Track Info",
                            icon = pixelIcon(R.drawable.ic_pixel_info),
                            enabled = playback.currentMediaId?.toLongOrNull() != null,
                            onClick = {
                                playback.currentMediaId?.toLongOrNull()?.let {
                                    state.open(Screen.SongInfo.createRoute(it))
                                }
                            },
                        )
                    )
                    add(
                        NavigationItem(
                            "Output info",
                            icon = pixelIcon(R.drawable.ic_pixel_speaker),
                            onClick = { state.open(Screen.OutputInfo.route) },
                        )
                    )
                }
                if (!trackActions) {
                    add(
                        NavigationItem(
                            "Refetch Lyrics",
                            subLabel = if (refetching) "Refreshing…" else null,
                            icon = pixelIcon(R.drawable.ic_pixel_refresh),
                            enabled = mediaId != null && mediaId == refreshableId && !refetching,
                            onClick = {
                                if (mediaId != null && mediaId == refreshableId && !refetching) {
                                    refetching = true
                                    scope.launch {
                                        try {
                                            LibraryLyrics.refetch(context, mediaId)
                                            if (controller?.currentMediaItem?.mediaId?.toLongOrNull() == mediaId) {
                                                state.lyrics()
                                            }
                                        } catch (error: CancellationException) {
                                            throw error
                                        } catch (_: Exception) {
                                            Toast.makeText(
                                                context,
                                                "Couldn’t refresh lyrics.",
                                                Toast.LENGTH_SHORT
                                            )
                                                .show()
                                        } finally {
                                            refetching = false
                                        }
                                    }
                                }
                            },
                        )
                    )
                }
                add(
                    NavigationItem(
                        "Return",
                        icon = pixelIcon(R.drawable.ic_pixel_back),
                        onClick = state::back,
                    )
                )
            }
        )
    }
}
