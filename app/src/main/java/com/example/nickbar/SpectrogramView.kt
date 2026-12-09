package com.example.nickbar

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.withFrameNanos
import androidx.media3.common.util.UnstableApi

private const val HISTORY_COLS = 600   // ~14 s de histórico

/** Espectrograma rolando da esquerda pra direita. Toque pra alternar linear/log. */
@UnstableApi
@Composable
fun Spectrogram(
    processor: SpectrumAudioProcessor,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    val rows = SpectrumAudioProcessor.ROWS
    val bitmap = remember {
        Bitmap.createBitmap(HISTORY_COLS, rows, Bitmap.Config.ARGB_8888)
            .also { it.eraseColor(SpectrumAudioProcessor.PALETTE[0]) }
    }
    val image = remember { bitmap.asImageBitmap() }
    var writePos by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(processor) {
        while (true) {
            withFrameNanos { }
            var changed = false
            val limit = System.nanoTime() - processor.delayMs * 1_000_000L
            while (true) {
                val tc = processor.columns.peek() ?: break
                if (tc.t > limit) break   // ainda não é hora de mostrar (sincronia com o som)
                processor.columns.poll()
                bitmap.setPixels(tc.pixels, 0, 1, writePos, 0, 1, rows)
                writePos = (writePos + 1) % HISTORY_COLS
                changed = true
            }
            if (changed) tick++
        }
    }

    Canvas(modifier.clickable(onClick = onClick)) {
        @Suppress("UNUSED_VARIABLE") val redraw = tick
        val scale = size.width / HISTORY_COLS
        val oldCols = HISTORY_COLS - writePos

        // trecho mais antigo (do ponteiro até o fim do buffer) fica à esquerda
        drawImage(
            image,
            srcOffset = IntOffset(writePos, 0),
            srcSize = IntSize(oldCols, rows),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize((oldCols * scale).toInt() + 1, size.height.toInt()),
        )
        // trecho mais novo (do início até o ponteiro) à direita
        if (writePos > 0) {
            drawImage(
                image,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(writePos, rows),
                dstOffset = IntOffset((oldCols * scale).toInt(), 0),
                dstSize = IntSize((writePos * scale).toInt() + 1, size.height.toInt()),
            )
        }
    }
}
