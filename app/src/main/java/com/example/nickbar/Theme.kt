package com.example.nickbar

import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

enum class NickTheme(val label: String, val accent: Color) {
    PURPLE("Roxo", Color(0xFFB57BFF)), GREEN("Verde", Color(0xFF66D99A)),
    BLUE("Azul", Color(0xFF75B9FF)), RED("Vermelho", Color(0xFFFF3535)),
    PINK("Rosa", Color(0xFFFF90C8)), ORANGE("Laranja", Color(0xFFFFB36B)),
    TEAL("Turquesa", Color(0xFF62DCD5)), GRAY("Cinza", Color(0xFFC6CAD2)),
    WALLPAPER("Tema do wallpaper", Color(0xFFB57BFF))
}
object NickThemeStore {
    private const val MAX_WALLPAPER_OPACITY = 0.35f

    val selected = mutableStateOf(NickTheme.PURPLE)
    internal val wallpaper = mutableStateOf<WallpaperTheme?>(null)
    internal val backdropAnimated = mutableStateOf(true)
    val wallpaperOpacity = mutableFloatStateOf(0.18f)

    private fun preferences(context: Context) =
        context.getSharedPreferences("nickbar_appearance", Context.MODE_PRIVATE)

    fun restore(context: Context) {
        val preferences = preferences(context)
        val name = preferences.getString("theme", "PURPLE")
        selected.value = NickTheme.entries.firstOrNull { it.name == name } ?: NickTheme.PURPLE
        setWallpaperOpacity(preferences.getFloat("wallpaper_opacity", 0.18f))
        backdropAnimated.value = preferences.getBoolean("backdrop_animated", true)
    }

    suspend fun restoreWallpaper(context: Context) {
        if (wallpaper.value != null) return
        val saved = withContext(Dispatchers.IO) {
            try {
                WallpaperTheme.restore(context)
            } catch (_: IOException) {
                null
            }
        }
        if (wallpaper.value == null) wallpaper.value = saved
    }

    fun choose(context: Context, theme: NickTheme) {
        selected.value = theme
        preferences(context).edit().putString("theme", theme.name).apply()
    }

    fun saveBackdropAnimation(context: Context, enabled: Boolean) {
        backdropAnimated.value = enabled
        preferences(context).edit().putBoolean("backdrop_animated", enabled).apply()
    }

    fun setWallpaperOpacity(value: Float) {
        wallpaperOpacity.floatValue = value.coerceIn(0f, MAX_WALLPAPER_OPACITY)
    }

    fun saveWallpaperOpacity(context: Context) {
        preferences(context).edit().putFloat("wallpaper_opacity", wallpaperOpacity.floatValue).apply()
    }
}
private fun tone(original: Long, base: Color, amount: Float): Color =
    if (NickThemeStore.selected.value == NickTheme.PURPLE) Color(original) else lerp(base, Accent, amount)
val Accent: Color
    get() {
        val theme = NickThemeStore.selected.value
        return if (theme == NickTheme.WALLPAPER) NickThemeStore.wallpaper.value?.accent ?: theme.accent
        else theme.accent
    }
val Bg: Color get() = tone(0xFF0B0612, Color.Black, .055f)
val Panel: Color get() = tone(0xFF150C21, Color.Black, .11f)
val PanelHi: Color get() = tone(0xFF241238, Color.Black, .21f)
val TextMain: Color get() = tone(0xFFEDE3FF, Color.White, .13f)
val TextDim: Color get() = tone(0xFF9A88B8, Color(0xFF9A9A9A), .25f)
val OnAccentColor: Color get() = tone(0xFF1A0733, Color.Black, .13f)

@Composable
fun PurpleTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    remember(context) { NickThemeStore.restore(context) }
    LaunchedEffect(context) { NickThemeStore.restoreWallpaper(context) }
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Accent, onPrimary = OnAccentColor, background = Bg, surface = Panel,
        onBackground = TextMain, onSurface = TextMain, surfaceVariant = PanelHi,
        onSurfaceVariant = TextDim, surfaceContainer = PanelHi, surfaceContainerHigh = PanelHi,
        surfaceContainerLow = Panel, secondary = Accent, onSecondary = OnAccentColor,
        secondaryContainer = PanelHi, onSecondaryContainer = TextMain,
        tertiary = Accent, onTertiary = OnAccentColor, outline = TextDim,
    ), shapes = Shapes(extraSmall = RoundedCornerShape(16.dp)), content = content)
}
