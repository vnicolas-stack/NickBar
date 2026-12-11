package com.example.nickbar

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import kotlin.math.max

/** Analisador de espectro em barras, com "picos" que caem devagar. */
@UnstableApi
@Composable
fun SpectrumBars(processor: SpectrumAudioProcessor, modifier: Modifier = Modifier) {
    val n = SpectrumAudioProcessor.BARS
    val levels = remember { FloatArray(n) }
    val peaks = remember { FloatArray(n) }
    var tick by remember { mutableIntStateOf(0) }
    var selectedBar by remember { mutableIntStateOf(-1) }
    var displayedFrame by remember(processor) { mutableStateOf<TimedBars?>(null) }
    var showingLevels by remember { mutableStateOf(false) }
    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    }

    LaunchedEffect(processor) {
        var last = 0L
        var lastFrameNs = 0L
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.1f)
            last = now

            // sem áudio novo há 150 ms (pausado) = barras descem até zero
            val nowNs = System.nanoTime()
            val limit = nowNs - processor.delayMs * 1_000_000L
            while (true) {
                val f = processor.barFrames.peek() ?: break
                if (f.t > limit) break   // ainda não é hora de mostrar (sincronia com o som)
                processor.barFrames.poll()
                displayedFrame = f
                lastFrameNs = nowNs
            }
            val fresh = nowNs - lastFrameNs < 150_000_000L
            showingLevels = fresh
            val target = displayedFrame?.levels
            var changed = false
            for (i in 0 until n) {
                val t = if (fresh) target?.get(i) ?: 0f else 0f
                if (levels[i] > 0f || peaks[i] > 0f || t > 0f) changed = true
                levels[i] = if (t > levels[i]) t else max(t, levels[i] - dt * 1.4f)
                peaks[i] = if (levels[i] >= peaks[i]) levels[i] else max(0f, peaks[i] - dt * 0.35f)
            }
            if (changed) tick++
        }
    }

    fun barAt(x: Float, width: Int): Int =
        if (width > 0) (x / width * n).toInt().coerceIn(0, n - 1) else -1

    Canvas(
        modifier
            .pointerInput(n) {
                detectTapGestures { point ->
                    val bar = barAt(point.x, size.width)
                    selectedBar = if (selectedBar == bar) -1 else bar
                }
            }
            .pointerInput(n) {
                detectDragGestures(
                    onDragStart = { point -> selectedBar = barAt(point.x, size.width) },
                ) { change, _ ->
                    change.consume()
                    selectedBar = barAt(change.position.x, size.width)
                }
            },
    ) {
        @Suppress("UNUSED_VARIABLE") val redraw = tick
        val slot = size.width / n
        val barW = slot * 0.7f
        textPaint.textSize = 10.sp.toPx()
        val lineHeight = textPaint.descent() - textPaint.ascent()
        val axisHeight = max(18.dp.toPx(), lineHeight + 6.dp.toPx())
        val graphTop = if (selectedBar >= 0) axisHeight else 3.dp.toPx()
        val graphBottom = (size.height - axisHeight).coerceAtLeast(graphTop)
        val graphHeight = graphBottom - graphTop
        if (graphHeight <= 0f || slot <= 0f) return@Canvas
        val brush = Brush.verticalGradient(
            colors = listOf(TextMain, Accent, PanelHi),
            startY = graphTop,
            endY = graphBottom,
        )
        val peakH = 2.dp.toPx()
        if (selectedBar in 0 until n) {
            drawRect(
                Accent.copy(alpha = 0.18f),
                topLeft = Offset(selectedBar * slot, graphTop),
                size = Size(slot, graphHeight),
            )
        }
        for (i in 0 until n) {
            val x = i * slot + (slot - barW) / 2f
            val h = levels[i] * graphHeight
            if (h > 0f) {
                drawRect(brush, topLeft = Offset(x, graphBottom - h), size = Size(barW, h))
            }
            if (peaks[i] > 0.02f) {
                val y = (graphBottom - peaks[i] * graphHeight - peakH - 2.dp.toPx()).coerceAtLeast(graphTop)
                drawRect(TextMain, topLeft = Offset(x, y), size = Size(barW, peakH))
            }
        }
        val frame = displayedFrame
        drawLine(TextDim.copy(alpha = 0.35f), Offset(0f, graphBottom), Offset(size.width, graphBottom))
        if (frame != null) {
            textPaint.color = TextMain.toArgb()
            val axis = drawContext.canvas.nativeCanvas
            val edge = 6.dp.toPx()
            val labelGap = 6.dp.toPx()
            val baseline = graphBottom + (axisHeight - textPaint.ascent() - textPaint.descent()) / 2f
            val lastLabel = "${SpectrumAudioProcessor.barFrequency(n - 0.5f, frame.sampleRate).roundToInt()} Hz"
            val lastLabelStart = size.width - edge - textPaint.measureText(lastLabel)
            val labelCount = (size.width / 56.dp.toPx()).toInt().coerceIn(2, 8)
            var previousRight = edge - labelGap
            for (index in 0 until labelCount - 1) {
                val bar = index * (n - 1) / (labelCount - 1)
                val frequency = SpectrumAudioProcessor.barFrequency(bar + 0.5f, frame.sampleRate)
                val label = "${frequency.roundToInt()} Hz"
                val halfText = textPaint.measureText(label) / 2f
                val x = ((bar + 0.5f) * slot).coerceAtLeast(edge + halfText)
                val right = x + halfText
                if (right > size.width - edge) continue
                if (index != 0 && (x - halfText < previousRight + labelGap || right + labelGap > lastLabelStart)) continue
                axis.drawText(label, x, baseline, textPaint)
                previousRight = right
            }
            if (lastLabelStart >= previousRight + labelGap) {
                axis.drawText(lastLabel, (lastLabelStart + size.width - edge) / 2f, baseline, textPaint)
            }

            if (selectedBar in 0 until n) {
                val binHz = frame.sampleRate.toFloat() / SpectrumAudioProcessor.FFT_SIZE
                val lastBin = SpectrumAudioProcessor.FFT_SIZE / 2 - 1
                val lowHz = SpectrumAudioProcessor.barFrequency(selectedBar.toFloat(), frame.sampleRate)
                val highHz = SpectrumAudioProcessor.barFrequency(selectedBar + 1f, frame.sampleRate)
                val from = ((lowHz / binHz).toInt().coerceIn(1, lastBin) * binHz).roundToInt()
                val to = ((highHz / binHz).toInt().coerceIn(1, lastBin) * binHz).roundToInt()
                val band = if (from == to) "$from Hz" else "$from–$to Hz"
                val dbfs = frame.peakDbfs[selectedBar]
                val reading = if (showingLevels && dbfs > -90f) {
                    val peakHz = (frame.peakBins[selectedBar] * binHz).roundToInt()
                    "$peakHz Hz  ·  ${dbfs.roundToInt()} dBFS"
                } else {
                    "—"
                }
                val readingBaseline = (axisHeight - textPaint.ascent() - textPaint.descent()) / 2f
                axis.drawText("$band  |  $reading", size.width / 2f, readingBaseline, textPaint)
            }
        }
    }
}
