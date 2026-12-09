package com.example.nickbar

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class TimedTextRange(val start: Int, val end: Int, val fromMs: Long, val toMs: Long)

@Composable
internal fun GlowingLyricLine(line: LyricLine, nextLineMs: Long, positionMs: () -> Long) {
    val parts = remember(line, nextLineMs) { LyricsRepository.estimatedParts(line, nextLineMs) }
    val text = remember(parts, line.text) {
        parts.joinToString("") { it.text }.ifBlank { line.text }
    }
    val ranges = remember(parts, nextLineMs) {
        var offset = 0
        parts.mapIndexed { index, part ->
            val start = offset
            offset += part.text.length
            val nextStart = parts.getOrNull(index + 1)?.timeMs ?: nextLineMs
            val endTime = (part.endMs ?: nextStart).coerceAtMost(nextStart)
            TimedTextRange(start, offset, part.timeMs, endTime.coerceAtLeast(part.timeMs + 1))
        }
    }
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    val accent = Accent
    val bright = lerp(accent, Color.White, 0.78f)
    Text(
        text = text,
        color = TextMain,
        fontWeight = FontWeight.Bold,
        fontSize = 25.sp,
        lineHeight = 34.sp,
        textAlign = TextAlign.Center,
        onTextLayout = { layout = it },
        modifier = Modifier.fillMaxWidth().drawWithCache {
            val measured = layout
            val slices = if (measured == null) emptyList() else ranges.map { range ->
                (0 until measured.lineCount).mapNotNull { row ->
                    val start = maxOf(range.start, measured.getLineStart(row))
                    val end = minOf(range.end, measured.getLineEnd(row, visibleEnd = true))
                    if (start >= end) return@mapNotNull null
                    val path = measured.getPathForRange(start, end)
                    val bounds = path.getBounds()
                    if (bounds.width <= 0f) return@mapNotNull null
                    val rtl = measured.getBidiRunDirection(start) == ResolvedTextDirection.Rtl
                    LyricSlice(path, bounds.left, bounds.right, rtl)
                }
            }
            val glowWidth = 13.dp.toPx()
            onDrawWithContent {
                drawContent()
                if (measured == null) return@onDrawWithContent
                val now = positionMs()
                val index = ranges.indexOfLast { it.fromMs <= now }
                if (index < 0) return@onDrawWithContent

                val range = ranges[index]
                val part = slices[index]
                val complete = now >= range.toMs
                val filledEnd = if (complete) range.end else range.start
                if (filledEnd > 0) {
                    clipPath(measured.getPathForRange(0, filledEnd)) {
                        drawText(measured, color = accent)
                    }
                }
                if (!complete) {
                    val fraction = (now - range.fromMs).toFloat() / (range.toMs - range.fromMs)
                    var distance = fraction * part.sumOf { it.width.toDouble() }.toFloat()
                    for (slice in part) {
                        if (distance >= slice.width) {
                            clipPath(slice.path) { drawText(measured, color = accent) }
                            distance -= slice.width
                            continue
                        }
                        val step = distance.coerceAtLeast(0f)
                        val tip = if (slice.rtl) slice.right - step else slice.left + step
                        val brush = if (slice.rtl) {
                            Brush.horizontalGradient(
                                0f to Color.Transparent, 0.38f to bright, 1f to accent,
                                startX = tip - glowWidth * 0.45f, endX = tip + glowWidth,
                            )
                        } else {
                            Brush.horizontalGradient(
                                0f to accent, 0.62f to bright, 1f to Color.Transparent,
                                startX = tip - glowWidth, endX = tip + glowWidth * 0.45f,
                            )
                        }
                        clipPath(slice.path) { drawText(measured, brush = brush) }
                        break
                    }
                }
            }
        },
    )
}

private data class LyricSlice(val path: Path, val left: Float, val right: Float, val rtl: Boolean) {
    val width: Float get() = right - left
}
