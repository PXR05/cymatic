package com.pxr.cymatic.ui.components.wheel

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.pxr.cymatic.R
import com.pxr.cymatic.data.library.artistDisplayTextOrNull
import com.pxr.cymatic.data.media.AudioRepository
import com.pxr.cymatic.data.model.AudioMetadata
import com.pxr.cymatic.data.store.RemoteSourceRegistry
import com.pxr.cymatic.playback.toAudioMetadata
import com.pxr.cymatic.sync.AudioStreamCapabilities
import com.pxr.cymatic.ui.components.PixelIcon
import com.pxr.cymatic.ui.components.ScrollingTrackText
import com.pxr.cymatic.ui.components.screen.WheelScreenHeader
import com.pxr.cymatic.ui.components.trackTextHeight
import com.pxr.cymatic.ui.locals.LocalInterfaceSettings
import com.pxr.cymatic.ui.locals.LocalMediaController
import com.pxr.cymatic.ui.screens.library.LyricsContent
import com.pxr.cymatic.ui.state.PlaybackState

@Composable
internal fun WheelNowPlaying(
    playback: PlaybackState,
    volume: Int,
    maxVolume: Int,
    coverVisible: Boolean,
    lyricsVisible: Boolean,
    onToggleCover: () -> Unit,
    onToggleLyrics: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekStart: () -> Unit = {},
    onSeekEnd: () -> Unit = {},
) {
    val metadata =
        playback.metadata ?: LocalMediaController.current?.currentMediaItem?.toAudioMetadata()
    val context = LocalContext.current
    val currentMediaId = playback.currentMediaId?.toLongOrNull()
    val currentSourceId by produceState<String?>(null, currentMediaId) {
        value = currentMediaId?.let {
            AudioRepository.getInstance(context).getAudioByIds(listOf(it)).firstOrNull()?.sourceId
        }
    }
    val remoteSources by RemoteSourceRegistry.sourcesFlow.collectAsState(
        initial = RemoteSourceRegistry.currentSources,
    )
    val compatError = remember(currentSourceId, remoteSources) {
        val id = currentSourceId ?: return@remember null
        remoteSources.firstOrNull { it.id == id }
            ?.extras
            ?.get(AudioStreamCapabilities.KEY_COMPATIBILITY_ERROR)
            ?.takeIf { it.isNotBlank() }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        WheelScreenHeader {
            Icon(
                painterResource(
                    if (playback.isPlaying) R.drawable.ic_pixel_play else R.drawable.ic_pixel_pause
                ),
                if (playback.isPlaying) "Playing" else "Paused",
                Modifier.size(18.dp),
            )
        }
        AnimatedContent(
            targetState = lyricsVisible,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds(),
            transitionSpec = {
                val direction = if (targetState) 1 else -1
                (fadeIn(tween(220, delayMillis = 35)) +
                        slideInVertically(tween(255)) { direction * (it / 18) }) togetherWith
                        (fadeOut(tween(150)) + slideOutVertically(tween(200)) { -direction * (it / 18) })
            },
            label = "Now Playing mode",
        ) { showLyrics ->
            if (showLyrics) {
                NowPlayingLyrics(
                    metadata = metadata,
                    playback = playback,
                    compatError = compatError,
                    inputEnabled = lyricsVisible,
                    onExitLyrics = onToggleLyrics,
                    onSeek = onSeek,
                )
            } else {
                NowPlayingTrack(
                    playback = playback,
                    metadata = metadata,
                    compatError = compatError,
                    volume = volume,
                    maxVolume = maxVolume,
                    coverVisible = coverVisible,
                    inputEnabled = !lyricsVisible,
                    onToggleCover = onToggleCover,
                    onShowLyrics = onToggleLyrics,
                    onSeek = onSeek,
                    onSeekStart = onSeekStart,
                    onSeekEnd = onSeekEnd,
                )
            }
        }
    }
}

@Composable
private fun NowPlayingTrackHeader(
    playback: PlaybackState,
    metadata: AudioMetadata?,
    compatError: String?,
    inputEnabled: Boolean,
    onShowLyrics: () -> Unit,
) {
    val format = when (val mime = metadata?.format?.substringAfterLast('/')?.uppercase()) {
        "MPEG" -> "MP3"
        else -> mime
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${(playback.queue.currentIndex + 1).coerceAtLeast(0)} OF ${playback.totalTracks}",
            modifier = Modifier.weight(1f),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.secondary,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WheelUsbIndicator(boxed = !format.isNullOrBlank())
            if (!format.isNullOrBlank()) FormatBadge(format)
            metadata?.bitRate?.takeIf { it > 0L }?.let { FormatBadge("${it / 1000}K") }
            if (compatError != null) {
                CompatWarningBadge(compatError, inputEnabled)
            }
            LyricsModeButton(
                fromLyrics = false,
                inputEnabled = inputEnabled,
                onClick = onShowLyrics
            )
        }
    }
}

@Composable
private fun NowPlayingLyrics(
    metadata: AudioMetadata?,
    playback: PlaybackState,
    compatError: String?,
    inputEnabled: Boolean,
    onExitLyrics: () -> Unit,
    onSeek: (Long) -> Unit,
) {
    val mediaId = playback.currentMediaId?.toLongOrNull()
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                ScrollingTrackText(
                    metadata?.title
                        ?: if (mediaId == null) "No track selected" else "Unknown title",
                    fontSize = 19.sp,
                    lineHeight = 24.sp,
                    height = trackTextHeight(19.sp, 24.sp, 1, FontWeight.SemiBold),
                    fontWeight = FontWeight.SemiBold,
                )
                val artist = metadata?.let(::artistDisplayTextOrNull)
                    ?: if (mediaId != null) "Unknown artist" else null
                if (artist != null) {
                    ScrollingTrackText(
                        artist,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        height = trackTextHeight(13.sp, 17.sp, 1),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
            if (compatError != null) {
                CompatWarningBadge(compatError, inputEnabled)
            }
            LyricsModeButton(
                fromLyrics = true,
                inputEnabled = inputEnabled,
                onClick = onExitLyrics,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Box(Modifier
            .weight(1f)
            .fillMaxWidth()) {
            key(mediaId) {
                LyricsContent(
                    mediaId = mediaId,
                    positionMs = playback.currentPositionMs,
                    durationMs = playback.durationMs,
                    isPlaying = playback.isPlaying,
                    inputEnabled = inputEnabled,
                    onExitLyrics = onExitLyrics,
                    onSeek = onSeek,
                )
            }
        }
    }
}

@Composable
private fun LyricsModeButton(
    fromLyrics: Boolean,
    inputEnabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(28.dp)
            .background(if (fromLyrics) colors.surfaceVariant else colors.onBackground)
            .clickable(enabled = inputEnabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        PixelIcon(
            resId = R.drawable.ic_pixel_music_note,
            contentDescription = if (fromLyrics) "Show track view" else "Show lyrics",
            size = 16.dp,
            tint = if (fromLyrics) colors.onBackground else colors.background,
        )
    }
}

@Composable
private fun CompatWarningBadge(
    message: String,
    inputEnabled: Boolean,
) {
    val context = LocalContext.current
    Box(
        Modifier
            .size(28.dp)
            .background(Color(0xFFF59E0B))
            .clickable(enabled = inputEnabled, role = Role.Button) {
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            },
        contentAlignment = Alignment.Center,
    ) {
        PixelIcon(
            resId = R.drawable.ic_pixel_warning,
            contentDescription = message,
            size = 16.dp,
            tint = Color(0xFF000000),
        )
    }
}

@Composable
private fun NowPlayingTrack(
    playback: PlaybackState,
    metadata: AudioMetadata?,
    compatError: String?,
    volume: Int,
    maxVolume: Int,
    coverVisible: Boolean,
    inputEnabled: Boolean,
    onToggleCover: () -> Unit,
    onShowLyrics: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekStart: () -> Unit,
    onSeekEnd: () -> Unit,
) {
    val toggleCover by rememberUpdatedState(onToggleCover)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerInput(inputEnabled) {
                if (inputEnabled) detectTapGestures(onDoubleTap = { toggleCover() })
            }
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 20.dp)
    ) {
        val compact = maxHeight < 300.dp
        val artistSize = if (compact) 18.sp else 20.sp
        val titleSize = if (compact) 26.sp else 30.sp
        val artistLineHeight = if (compact) 22.sp else 26.sp
        val titleLineHeight = if (compact) 30.sp else 36.sp
        val gap = if (compact) 6.dp else 8.dp
        val artistHeight = trackTextHeight(artistSize, artistLineHeight, 1)
        val titleHeight = trackTextHeight(titleSize, titleLineHeight, 1, FontWeight.SemiBold)
        val albumHeight = trackTextHeight(12.sp, 18.sp, 1)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            NowPlayingTrackHeader(playback, metadata, compatError, inputEnabled, onShowLyrics)
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement =
                    Arrangement.spacedBy(
                        gap / 2,
                        if (coverVisible) Alignment.Top else Alignment.CenterVertically,
                    ),
            ) {
                if (coverVisible) {
                    BoxWithConstraints(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(vertical = gap * 2),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Box(
                            Modifier
                                .size(minOf(maxWidth, maxHeight))
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (LocalInterfaceSettings.current.showIcons) {
                                PixelIcon(
                                    resId = R.drawable.ic_pixel_music_note,
                                    size = 32.dp,
                                    tint = MaterialTheme.colorScheme.secondary,
                                )
                            } else {
                                Text(
                                    "♪",
                                    fontSize = 28.sp,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            metadata?.artworkUri?.let {
                                AsyncImage(
                                    it,
                                    metadata.album ?: "Album cover",
                                    Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                        }
                    }
                }
                ScrollingTrackText(
                    metadata?.let(::artistDisplayTextOrNull) ?: "Browse your music",
                    fontSize = artistSize,
                    lineHeight = artistLineHeight,
                    height = artistHeight,
                )
                ScrollingTrackText(
                    metadata?.title ?: "No track selected",
                    fontSize = titleSize,
                    lineHeight = titleLineHeight,
                    height = titleHeight,
                )
                ScrollingTrackText(
                    metadata?.album ?: "",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    height = albumHeight,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            Spacer(Modifier.height(gap / 2))
            WheelPlaybackMeters(
                playback,
                volume,
                maxVolume,
                gap,
                onSeek,
                onSeekStart,
                onSeekEnd,
            )
        }
    }
}

@Composable
private fun FormatBadge(text: String) {
    val colors = MaterialTheme.colorScheme
    Text(
        text,
        modifier = Modifier
            .background(colors.onBackground)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        color = colors.background,
    )
}
