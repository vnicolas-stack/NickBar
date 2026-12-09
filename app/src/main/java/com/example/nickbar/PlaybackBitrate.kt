package com.example.nickbar

import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val WINDOW_MS = 1_000L
private const val MAX_SAMPLES = 4_096

@UnstableApi
@Composable
internal fun rememberPlaybackBitrate(vm: PlayerViewModel, track: Track): State<Int?> {
    val context = LocalContext.current
    return produceState<Int?>(null, vm, track) {
        value = null
        if (track.format == "FLAC") {
            try {
                FlacBitrateReader(context, track.uri).use { reader ->
                    snapshotFlow { vm.positionMs.coerceAtLeast(0) / WINDOW_MS }
                        .conflate()
                        .collect { second ->
                            value = withContext(Dispatchers.IO) { reader.measure(second * WINDOW_MS * 1_000L) }
                        }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                value = null
            }
            return@produceState
        }
        val extractor = MediaExtractor()
        try {
            val selected = withContext(Dispatchers.IO) {
                extractor.setDataSource(context, track.uri, null)
                val index = (0 until extractor.trackCount).firstOrNull {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                } ?: return@withContext false
                extractor.selectTrack(index)
                true
            }
            if (!selected) return@produceState

            snapshotFlow { vm.positionMs.coerceAtLeast(0) / WINDOW_MS }
                .conflate()
                .collect { second ->
                    value = withContext(Dispatchers.IO) { measureKbps(extractor, second * WINDOW_MS * 1_000L) }
                }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Some file providers or codecs cannot expose seekable samples.
            value = null
        } finally {
            extractor.release()
        }
    }
}

private suspend fun measureKbps(extractor: MediaExtractor, startUs: Long): Int? {
    val context = currentCoroutineContext()
    extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
    val endUs = startUs + WINDOW_MS * 1_000L
    var firstUs = -1L
    var lastUs = -1L
    var stepUs = 0L
    var bytes = 0L

    repeat(MAX_SAMPLES) {
        context.ensureActive()
        val timestamp = extractor.sampleTime
        if (timestamp < 0 || timestamp >= endUs) {
            val measuredEndUs = if (timestamp >= 0) timestamp else lastUs + stepUs
            val elapsedUs = measuredEndUs - firstUs
            return if (firstUs >= 0 && elapsedUs >= 100_000 && bytes > 0) {
                (bytes * 8_000.0 / elapsedUs).roundToInt().takeIf { it > 0 }
            } else null
        }
        if (timestamp >= startUs) {
            val size = extractor.sampleSize
            if (size < 0) return null
            if (firstUs < 0) firstUs = timestamp
            if (lastUs >= 0 && timestamp > lastUs) stepUs = timestamp - lastUs
            lastUs = timestamp
            bytes += size
        }
        extractor.advance()
    }
    return null
}
