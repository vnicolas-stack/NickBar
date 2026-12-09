package com.example.nickbar

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.flac.FlacExtractor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.roundToInt

/** Measures the size of encoded FLAC frames before any decoding or resampling. */
@UnstableApi
internal class FlacBitrateReader(context: Context, private val uri: Uri) : AutoCloseable {
    private val source = DefaultDataSource.Factory(context).createDataSource()
    private val extractor = FlacExtractor()
    private val position = PositionHolder()
    private var input: DefaultExtractorInput? = null
    private var seekMap: SeekMap? = null
    private var startUs = 0L
    private var firstUs = -1L
    private var lastUs = -1L
    private var intervalUs = 0L
    private var endUs = -1L
    private var bytes = 0L

    private val output = object : TrackOutput {
        private val scratch = ByteArray(8_192)

        override fun format(format: Format) = Unit

        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean): Int =
            sampleData(input, length, allowEndOfInput, 0)

        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
            val count = input.read(scratch, 0, minOf(length, scratch.size))
            if (count == C.RESULT_END_OF_INPUT && !allowEndOfInput) throw java.io.EOFException()
            return count
        }

        override fun sampleData(data: ParsableByteArray, length: Int) = data.skipBytes(length)

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) =
            data.skipBytes(length)

        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
            if (timeUs < startUs || endUs >= 0) return
            if (timeUs >= startUs + 1_000_000L) {
                endUs = timeUs
                return
            }
            if (firstUs < 0) firstUs = timeUs
            if (lastUs >= 0 && timeUs > lastUs) intervalUs = timeUs - lastUs
            lastUs = timeUs
            bytes += size
        }
    }

    init {
        extractor.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = output
            override fun endTracks() = Unit
            override fun seekMap(seekMap: SeekMap) { this@FlacBitrateReader.seekMap = seekMap }
        })
    }

    suspend fun measure(startUs: Long): Int? {
        val context = currentCoroutineContext()
        if (seekMap == null) {
            openAt(0L)
            for (attempt in 0 until 1_024) {
                context.ensureActive()
                if (seekMap != null || !read()) break
            }
        }
        val map = seekMap ?: return null
        if (!map.isSeekable && startUs > 0L) return null
        this.startUs = startUs
        firstUs = -1L
        lastUs = -1L
        intervalUs = 0L
        endUs = -1L
        bytes = 0L
        val point = map.getSeekPoints(startUs).first
        extractor.seek(point.position, startUs)
        openAt(point.position)

        for (attempt in 0 until 4_096) {
            context.ensureActive()
            val hasMore = read()
            if (!hasMore || endUs >= 0) {
                val measuredEnd = if (endUs >= 0) endUs else lastUs + intervalUs
                val duration = measuredEnd - firstUs
                return if (firstUs >= 0 && duration >= 100_000 && bytes > 0) {
                    (bytes * 8_000.0 / duration).roundToInt().takeIf { it > 0 }
                } else null
            }
        }
        return null
    }

    private fun openAt(offset: Long) {
        source.close()
        val remaining = source.open(DataSpec.Builder().setUri(uri).setPosition(offset).build())
        val length = if (remaining == C.LENGTH_UNSET.toLong()) C.LENGTH_UNSET.toLong() else offset + remaining
        input = DefaultExtractorInput(source, offset, length)
    }

    private fun read(): Boolean = when (extractor.read(checkNotNull(input), position)) {
        Extractor.RESULT_SEEK -> { openAt(position.position); true }
        Extractor.RESULT_END_OF_INPUT -> false
        else -> true
    }

    override fun close() {
        try { source.close() } finally { extractor.release() }
    }
}
