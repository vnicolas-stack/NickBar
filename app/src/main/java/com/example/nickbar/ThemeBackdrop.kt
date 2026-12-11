package com.example.nickbar

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal const val FULL_TURN = 6.2831855f

@Composable
internal fun rememberBackdropPhase(animated: Boolean, duration: Int): State<Float> {
    if (!animated) return remember { mutableFloatStateOf(0f) }
    val motion = rememberInfiniteTransition(label = "Backdrop motion")
    return motion.animateFloat(
        initialValue = 0f,
        targetValue = FULL_TURN,
        animationSpec = infiniteRepeatable(tween(duration, easing = LinearEasing)),
        label = "Backdrop phase",
    )
}

private data class ThemeParticle(val x: Float, val y: Float, val phase: Float, val radius: Float)

private val themeParticles = Random(73).let { random ->
    List(25) {
        ThemeParticle(random.nextFloat(), random.nextFloat(), random.nextFloat() * FULL_TURN, 1f + random.nextFloat() * 2.6f)
    }
}

@Composable
internal fun Modifier.themeBackdrop(visible: Boolean = true): Modifier {
    if (!visible) return this
    val phase = rememberBackdropPhase(NickThemeStore.backdropAnimated.value, duration = 18000)
    val accent = Accent
    return drawWithCache {
        val glow = Brush.radialGradient(
            listOf(accent.copy(alpha = 0.16f), Color.Transparent),
            center = Offset(size.width * 0.79f, size.height * 0.14f),
            radius = (size.maxDimension * 0.73f).coerceAtLeast(1f),
        )
        val lowerGlow = Brush.radialGradient(
            listOf(accent.copy(alpha = 0.09f), Color.Transparent),
            center = Offset(size.width * 0.06f, size.height * 0.86f),
            radius = (size.maxDimension * 0.50f).coerceAtLeast(1f),
        )
        val densityScale = density
        val stroke = Stroke(width = densityScale * 0.75f)
        onDrawBehind {
            drawRect(glow)
            drawRect(lowerGlow)
            val angle = phase.value
            themeParticles.forEachIndexed { index, particle ->
                val orbit = angle + particle.phase
                val center = Offset(
                    (particle.x + 0.016f * cos(orbit)) * size.width,
                    (particle.y + 0.026f * sin(orbit)) * size.height,
                )
                val radius = particle.radius * densityScale
                val opacity = 0.15f + 0.05f * cos(orbit)
                if (index % 4 == 0) drawCircle(accent.copy(alpha = opacity + 0.06f), radius, center, style = stroke)
                else drawCircle(accent.copy(alpha = opacity), radius, center)
            }
        }
    }
}
