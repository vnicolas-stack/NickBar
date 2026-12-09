package com.example.nickbar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
internal fun AnimatedNickBarTitle(modifier: Modifier = Modifier) {
    val title = "NickBar"
    val style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold)
    val measurer = rememberTextMeasurer()
    val letters = remember(measurer) { title.map { measurer.measure(it.toString(), style) } }
    val totalWidth = letters.sumOf { it.size.width }
    val progress = remember { Animatable(0f) }
    val accent = Accent

    LaunchedEffect(Unit) {
        delay(5500L)
        while (true) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(durationMillis = 1400, easing = LinearEasing))
            delay(5100L)
        }
    }

    Canvas(modifier.height(44.dp).semantics { contentDescription = title }) {
        val phase = progress.value
        val waveWidth = 27.dp.toPx()
        val shineX = phase * (totalWidth + 2 * waveWidth) - waveWidth
        var x = 0f
        for (letter in letters) {
            val distance = x + letter.size.width / 2f - shineX
            val intensity = (1f - abs(distance) / waveWidth).coerceIn(0f, 1f)
            val bob = sin(distance / waveWidth * PI).toFloat() * intensity * 2.5.dp.toPx()
            drawText(
                letter,
                color = lerp(accent, Color.White, intensity * 0.7f),
                topLeft = Offset((size.width - totalWidth) / 2f + x, (size.height - letter.size.height) / 2f + bob),
            )
            x += letter.size.width
        }
    }
}
