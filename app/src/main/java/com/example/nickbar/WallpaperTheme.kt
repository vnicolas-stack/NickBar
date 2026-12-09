package com.example.nickbar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.AtomicFile
import androidx.compose.ui.graphics.Color
import java.io.File
import kotlin.math.roundToInt

internal class WallpaperTheme(val image: Bitmap, val accent: Color) {
    companion object {
        private fun file(context: Context) = AtomicFile(File(context.filesDir, "theme_wallpaper.jpg"))

        fun restore(context: Context): WallpaperTheme? =
            file(context).openRead().use { input ->
                BitmapFactory.decodeStream(input)?.let { WallpaperTheme(it, wallpaperAccent(it)) }
            }

        fun saveFromUri(context: Context, uri: Uri): WallpaperTheme {
            val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val scale = minOf(1f, 1440f / maxOf(info.size.width, info.size.height))
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1),
                )
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetColorSpace(android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB))
            }
            val target = file(context)
            val output = target.startWrite()
            try {
                check(image.compress(Bitmap.CompressFormat.JPEG, 88, output))
                target.finishWrite(output)
            } catch (error: Exception) {
                target.failWrite(output)
                throw error
            }
            // Use the saved pixels for the same palette before and after relaunch.
            return checkNotNull(restore(context))
        }
    }
}

private fun wallpaperAccent(image: Bitmap): Color {
    val sample = Bitmap.createScaledBitmap(image, 48, 48, true)
    val pixels = IntArray(sample.width * sample.height)
    sample.getPixels(pixels, 0, sample.width, 0, 0, sample.width, sample.height)
    if (sample !== image) sample.recycle()

    val hsv = FloatArray(3)
    val weights = FloatArray(18)
    val saturation = FloatArray(weights.size)
    for (pixel in pixels) {
        if (android.graphics.Color.alpha(pixel) < 128) continue
        android.graphics.Color.colorToHSV(pixel, hsv)
        if (hsv[1] < 0.16f || hsv[2] < 0.10f) continue
        val bucket = (hsv[0] / 20f).toInt().coerceIn(weights.indices)
        val weight = hsv[1] * (0.4f + hsv[2])
        weights[bucket] += weight
        saturation[bucket] += hsv[1] * weight
    }
    val dominant = weights.indices.maxBy { weights[it] }
    if (weights[dominant] == 0f) return NickTheme.GRAY.accent
    return Color.hsv(
        hue = dominant * 20f + 10f,
        saturation = (saturation[dominant] / weights[dominant]).coerceIn(0.30f, 0.62f),
        value = 1f,
    )
}
