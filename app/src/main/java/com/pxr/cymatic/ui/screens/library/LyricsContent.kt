package com.pxr.cymatic.ui.screens.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pxr.cymatic.R
import com.pxr.cymatic.sync.LibraryLyrics
import com.pxr.cymatic.sync.LyricLine
import com.pxr.cymatic.sync.TrackLyrics
import com.pxr.cymatic.ui.components.PixelIcon
import com.pxr.cymatic.ui.components.common.LoadingState
import com.pxr.cymatic.ui.components.common.LocalWheelNavigation
import com.pxr.cymatic.ui.components.common.LocalWheelOverlay
import com.pxr.cymatic.ui.components.common.ReadingContent
import com.pxr.cymatic.ui.components.common.WheelActions
import com.pxr.cymatic.ui.theme.pixelFontForText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.abs

@Composable
internal fun LyricsContent(
    mediaId: Long?,
    positionMs: Long,
    durationMs: Long?,
    isPlaying: Boolean,
    inputEnabled: Boolean,
    onExitLyrics: () -> Unit,
    onSeek: (Long) -> Unit,
) {
    val context = LocalContext.current
    val result by produceState<Result<TrackLyrics>?>(null, mediaId, context) {
        if (mediaId == null) return@produceState
        value = try {
            Result.success(LibraryLyrics.load(context, mediaId))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    val lyrics = result?.getOrNull()
    val lyricsText = remember(lyrics) {
        lyrics?.plainText ?: lyrics?.lines?.joinToString("\n") { it.text }
    }
    val lyricsFont = pixelFontForText(lyricsText, lyrics?.languageTag)
    val lines =
        remember(lyrics, durationMs) { lyrics?.lines.orEmpty().withInstrumentalGaps(durationMs) }
    if (lyrics != null && !lyrics.instrumental && lines.isNotEmpty()) {
        TimedLyricsContent(lyrics, lines, positionMs, lyricsFont, isPlaying, inputEnabled, onSeek)
        return
    }

    val plainText = lyrics?.takeUnless { it.instrumental }?.plainText
    when {
        mediaId == null -> CenteredLyricsMessage("No track is playing.")
        result == null -> LoadingState()
        lyrics == null -> CenteredLyricsMessage("Couldn’t load lyrics right now.")
        plainText == null -> CenteredLyricsMessage(
            if (lyrics.instrumental) "Instrumental track" else "No lyrics available for this track."
        )

        else -> ReadingContent(onExitLyrics, wheelEnabled = inputEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(rememberSpacedLyrics(plainText), fontFamily = lyricsFont)
                lyrics.attribution?.let { LyricsAttribution(it) }
            }
        }
    }
}

private fun List<LyricLine>.withInstrumentalGaps(durationMs: Long?): List<LyricLine> {
    if (none { it.text.isNotBlank() }) return emptyList()
    return buildList {
        var gapStart: Long? = 0L
        for (line in this@withInstrumentalGaps) {
            if (line.text.isBlank()) {
                val previous = lastOrNull()
                if (previous != null && line.startMs > previous.startMs &&
                    (previous.endMs?.let { line.startMs < it } ?: true)
                ) {
                    set(lastIndex, previous.copy(endMs = line.startMs))
                    gapStart = line.startMs
                }
                continue
            }
            val start = gapStart
            if (start != null && line.startMs - start >= MinimumInstrumentalGapMs) {
                add(LyricLine("", start, line.startMs))
            }
            gapStart = line.endMs ?: line.words.lastOrNull()?.endMs
            add(if (gapStart == line.endMs) line else line.copy(endMs = gapStart))
        }
        val start = gapStart
        if (start != null && durationMs != null && durationMs - start >= MinimumInstrumentalGapMs) {
            add(LyricLine("", start, durationMs))
        }
    }
}

private const val MinimumInstrumentalGapMs = 4_000L
private const val LyricEmphasisDurationMs = 190

@Composable
private fun TimedLyricsContent(
    lyrics: TrackLyrics,
    lines: List<LyricLine>,
    positionMs: Long,
    lyricsFont: FontFamily?,
    isPlaying: Boolean,
    inputEnabled: Boolean,
    onSeek: (Long) -> Unit,
) {
    val listState = rememberLazyListState()
    val wheel = LocalWheelNavigation.current
    val overlay = LocalWheelOverlay.current
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    var selectedIndex by remember { mutableStateOf<Int?>(null) }
    var touchBrowsing by remember { mutableStateOf(false) }
    var seekPreview by remember { mutableStateOf<Int?>(null) }
    val activeIndex = lines.indexOfLast { it.startMs <= positionMs }
    val playingIndex = seekPreview ?: activeIndex.coerceAtLeast(0)
    val highlightedIndex = seekPreview ?: activeIndex
    val latestPlayingIndex by rememberUpdatedState(playingIndex)
    val latestOnSeek by rememberUpdatedState(onSeek)

    fun focusedIndex(): Int {
        selectedIndex?.let { return it }
        if (touchBrowsing) {
            val layout = listState.layoutInfo
            val centered = layout.visibleItemsInfo.asSequence()
                .filter { it.index in lines.indices }
                .minByOrNull { item -> abs(item.offset + item.size / 2f - layout.center) }
            if (centered != null) return centered.index
        }
        return latestPlayingIndex
    }

    fun seek(index: Int) {
        seekPreview = index
        selectedIndex = null
        touchBrowsing = false
        latestOnSeek(lines[index].startMs)
    }

    LaunchedEffect(seekPreview) {
        val requested = seekPreview ?: return@LaunchedEffect
        delay(750L)
        if (seekPreview == requested) seekPreview = null
    }
    LaunchedEffect(activeIndex) {
        if (activeIndex == seekPreview) seekPreview = null
    }
    LaunchedEffect(isDragged) {
        if (isDragged) {
            selectedIndex = null
            touchBrowsing = true
        }
    }

    DisposableEffect(wheel, overlay, lines, listState, inputEnabled) {
        val actions = WheelActions(
            onRotate = { steps ->
                if (steps != 0) {
                    selectedIndex = (focusedIndex().toLong() + steps)
                        .coerceIn(0L, lines.lastIndex.toLong())
                        .toInt()
                    touchBrowsing = false
                }
            },
            onSelect = { seek(focusedIndex()) },
            onContext = {
                selectedIndex = null
                touchBrowsing = false
            },
        )
        if (inputEnabled) wheel?.register(actions, overlay)
        onDispose { wheel?.unregister(actions) }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val centeredIndex = if (isDragged || touchBrowsing) null else selectedIndex ?: playingIndex
        LaunchedEffect(centeredIndex, maxHeight) {
            if (centeredIndex != null) {
                val enteringGap = selectedIndex == null && seekPreview == null &&
                    lines[centeredIndex].text.isBlank()
                listState.animateLyricToCenter(centeredIndex, quick = enteringGap)
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = inputEnabled,
            contentPadding = PaddingValues(vertical = maxHeight / 2),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(lines.size) { index ->
                val line = lines[index]
                if (line.text.isBlank()) {
                    InstrumentalGap(
                        active = index == highlightedIndex,
                        isPlaying = isPlaying,
                        wheelSelected = index == selectedIndex,
                        inputEnabled = inputEnabled,
                        onSeek = { seek(index) },
                    )
                } else {
                    TimedLyricRow(
                        line = line,
                        lyricsFont = lyricsFont,
                        active = index == highlightedIndex,
                        past = index < highlightedIndex,
                        activePositionMs = if (index == highlightedIndex) {
                            seekPreview?.let { lines[it].startMs } ?: positionMs
                        } else null,
                        wheelSelected = index == selectedIndex,
                        inputEnabled = inputEnabled,
                        onSeek = { seek(index) },
                    )
                }
            }
            lyrics.attribution?.let { attribution ->
                item { LyricsAttribution(attribution, Modifier.padding(horizontal = 24.dp)) }
            }
        }
    }
}

private val LazyListLayoutInfo.center: Float
    get() = (viewportStartOffset + viewportEndOffset) / 2f

private suspend fun LazyListState.animateLyricToCenter(index: Int, quick: Boolean) {
    snapshotFlow { layoutInfo.totalItemsCount }.first { it > index }
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) {
        if (quick) scrollToItem(index) else animateScrollToItem(index)
    }
    val layout = layoutInfo
    val item = layout.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val delta = item.offset + item.size / 2f - layout.center
    if (abs(delta) > 0.5f) {
        val stiffness = if (quick) Spring.StiffnessMedium else Spring.StiffnessMediumLow * 1.25f
        animateScrollBy(delta, spring(stiffness = stiffness))
    }
}

@Composable
private fun TimedLyricRow(
    line: LyricLine,
    lyricsFont: FontFamily?,
    active: Boolean,
    past: Boolean,
    activePositionMs: Long?,
    wheelSelected: Boolean,
    inputEnabled: Boolean,
    onSeek: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val scale by animateFloatAsState(
        if (active) 1f else 0.8f,
        tween(LyricEmphasisDurationMs),
        label = "Lyric size",
    )
    val color by animateColorAsState(
        when {
            active && line.words.isEmpty() -> colors.primary
            past && !wheelSelected -> colors.onSurfaceVariant.copy(alpha = 0.5f)
            else -> colors.onSurfaceVariant
        },
        tween(LyricEmphasisDurationMs),
        label = "Lyric color",
    )
    val startEdge = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 0f else 1f
    val style = MaterialTheme.typography.headlineSmall
    KaraokeLyricText(
        line = line,
        positionMs = activePositionMs,
        color = color,
        highlightColor = colors.primary,
        style = style.copy(
            fontFamily = lyricsFont ?: pixelFontForText(line.text) ?: style.fontFamily,
            fontWeight = FontWeight.Bold,
        ),
        modifier = seekableLyricRow(active, wheelSelected, inputEnabled, "Seek to lyric", onSeek)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(startEdge, 0.5f)
            },
    )
}

@Composable
private fun CenteredLyricsMessage(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun InstrumentalGap(
    active: Boolean,
    isPlaying: Boolean,
    wheelSelected: Boolean,
    inputEnabled: Boolean,
    onSeek: () -> Unit,
) {
    val lift = if (active && isPlaying && inputEnabled) {
        rememberInfiniteTransition(label = "Instrumental note").animateFloat(
            initialValue = 0f,
            targetValue = 2f,
            animationSpec = infiniteRepeatable(tween(460), RepeatMode.Reverse),
            label = "Note lift",
        )
    } else null
    val color by animateColorAsState(
        if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
        tween(LyricEmphasisDurationMs),
        label = "Instrumental gap",
    )
    Box(
        seekableLyricRow(
            active,
            wheelSelected,
            inputEnabled,
            "Seek to instrumental break",
            onSeek
        )
    ) {
        PixelIcon(
            resId = R.drawable.ic_pixel_music_note_filled,
            contentDescription = "Instrumental break",
            modifier = if (lift == null) Modifier else Modifier.graphicsLayer {
                translationY = -lift.value.dp.toPx()
            },
            size = 28.dp,
            tint = color,
        )
    }
}

@Composable
private fun seekableLyricRow(
    active: Boolean,
    wheelSelected: Boolean,
    inputEnabled: Boolean,
    actionLabel: String,
    onSeek: () -> Unit,
): Modifier {
    val highlight by animateColorAsState(
        if (wheelSelected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
        tween(160),
        label = "Lyric selection",
    )
    return Modifier
        .fillMaxWidth()
        .background(highlight)
        .clickable(
            enabled = inputEnabled,
            onClickLabel = actionLabel,
            role = Role.Button,
            onClick = onSeek
        )
        .semantics {
            selected = wheelSelected
            if (active) stateDescription = "Current"
        }
        .padding(horizontal = 24.dp, vertical = 8.dp)
}

@Composable
private fun LyricsAttribution(attribution: String, modifier: Modifier = Modifier) {
    Text(
        attribution,
        modifier = modifier.padding(top = 8.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.secondary,
    )
}
