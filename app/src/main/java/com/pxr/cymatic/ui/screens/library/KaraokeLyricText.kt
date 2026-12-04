package com.pxr.cymatic.ui.screens.library

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.sp
import com.pxr.cymatic.sync.LyricLine
import com.pxr.cymatic.sync.LyricWord

private val cjkLyricRuns = Regex("""[\p{sc=Han}\p{sc=Hiragana}\p{sc=Katakana}\p{sc=Hangul}]+""")

@Composable
internal fun rememberSpacedLyrics(text: String): AnnotatedString = remember(text) {
    buildAnnotatedString {
        append(text)
        val spacing = SpanStyle(letterSpacing = 1.sp)
        for (run in cjkLyricRuns.findAll(text)) {
            addStyle(spacing, run.range.first, run.range.last + 1)
        }
    }
}

@Composable
internal fun KaraokeLyricText(
    line: LyricLine,
    positionMs: Long?,
    color: Color,
    highlightColor: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    var layout by remember(line) { mutableStateOf<TextLayoutResult?>(null) }
    val position by rememberUpdatedState(positionMs)
    val karaoke = remember(line, highlightColor) {
        Modifier.drawWithCache {
            val measured = layout
            val words = if (measured == null) emptyList() else {
                line.words.mapIndexed { index, word ->
                    val end = word.endMs
                        ?: line.words.getOrNull(index + 1)?.startMs?.takeIf { it > word.startMs }
                        ?: line.endMs?.takeIf { it > word.startMs }
                        ?: word.startMs
                    MeasuredLyricWord(word.startMs, end, measured.measureWord(word))
                }
            }
            onDrawWithContent {
                drawContent()
                val time = position
                if (measured != null && time != null) {
                    val highlight = Path()
                    words.forEach { it.addHighlight(highlight, time) }
                    if (!highlight.isEmpty) {
                        clipPath(highlight) { drawText(measured, color = highlightColor) }
                    }
                }
            }
        }
    }
    Text(
        text = rememberSpacedLyrics(line.text),
        style = style,
        color = color,
        modifier = if (line.words.isEmpty()) modifier else modifier.then(karaoke),
        onTextLayout = { if (line.words.isNotEmpty()) layout = it },
    )
}

private data class LyricWordFragment(val path: Path, val rightToLeft: Boolean)

private data class MeasuredLyricWord(
    val startMs: Long,
    val endMs: Long,
    val fragments: List<LyricWordFragment>,
) {
    fun addHighlight(target: Path, positionMs: Long) {
        if (positionMs < startMs) return
        if (positionMs >= endMs) {
            fragments.forEach { target.addPath(it.path) }
            return
        }
        val fraction = (positionMs - startMs).toFloat() / (endMs - startMs)
        var remaining =
            fragments.sumOf { it.path.getBounds().width.toDouble() }.toFloat() * fraction
        for (fragment in fragments) {
            if (remaining <= 0f) break
            val bounds = fragment.path.getBounds()
            if (remaining >= bounds.width) {
                target.addPath(fragment.path)
            } else {
                val visible = if (fragment.rightToLeft) bounds.copy(left = bounds.right - remaining)
                else bounds.copy(right = bounds.left + remaining)
                val mask = Path().apply { addRect(visible) }
                target.addPath(Path.combine(PathOperation.Intersect, fragment.path, mask))
            }
            remaining -= bounds.width
        }
    }
}

private fun TextLayoutResult.measureWord(word: LyricWord): List<LyricWordFragment> {
    val firstRow = getLineForOffset(word.textStart)
    val lastRow = getLineForOffset(word.textEnd - 1)
    return (firstRow..lastRow).mapNotNull { row ->
        val start = maxOf(word.textStart, getLineStart(row))
        val end = minOf(word.textEnd, getLineEnd(row, visibleEnd = true))
        if (start >= end) null else {
            LyricWordFragment(
                getPathForRange(start, end),
                getBidiRunDirection(start) == ResolvedTextDirection.Rtl
            )
        }
    }
}
