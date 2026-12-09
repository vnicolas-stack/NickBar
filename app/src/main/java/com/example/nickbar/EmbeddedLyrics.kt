package com.example.nickbar

import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment

@UnstableApi
internal fun embeddedLyrics(tracks: Tracks): String? {
    for (group in tracks.groups) for (i in 0 until group.length) {
        if (!group.isTrackSelected(i)) continue
        val metadata = group.getTrackFormat(i).metadata ?: continue
        for (j in 0 until metadata.length()) {
            val value = when (val frame = metadata[j]) {
                is VorbisComment -> frame.value.takeIf { isLyricsKey(frame.key) }
                is TextInformationFrame -> frame.values.joinToString("\n").takeIf { isLyricsKey(frame.description) }
                is BinaryFrame -> when (frame.id) {
                    "USLT", "ULT" -> decodeUslt(frame.data)
                    "SYLT", "SLT" -> decodeSylt(frame.data)
                    else -> null
                }
                else -> null
            }
            if (!value.isNullOrBlank()) return value.trim()
        }
    }
    return null
}

private fun isLyricsKey(key: String?) = key?.uppercase(java.util.Locale.ROOT) in
    setOf("LYRICS", "UNSYNCEDLYRICS", "SYNCEDLYRICS", "UNSYNCED LYRICS")

private fun decodeUslt(bytes: ByteArray): String? {
    if (bytes.size !in 6..1_000_000) return null
    val charset = when (bytes[0].toInt()) {
        0 -> Charsets.ISO_8859_1
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> return null
    }
    val step = if (bytes[0].toInt() in 1..2) 2 else 1
    var i = 4
    while (i + step <= bytes.size) {
        if (bytes[i].toInt() == 0 && (step == 1 || bytes[i + 1].toInt() == 0)) {
            val start = i + step
            return String(bytes, start, bytes.size - start, charset).trimEnd('\u0000')
        }
        i += step
    }
    return null
}

// ID3 timestamp format 2 uses absolute milliseconds; format 1 uses MPEG frames.
private fun decodeSylt(bytes: ByteArray): String? {
    if (bytes.size !in 12..1_000_000 || bytes[4].toInt() != 2) return null
    val encoding = when (bytes[0].toInt()) {
        0 -> Charsets.ISO_8859_1
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> return null
    }
    val width = if (bytes[0].toInt() in 1..2) 2 else 1
    var cursor = 6
    fun readText(): String? {
        val start = cursor
        while (cursor + width <= bytes.size) {
            val end = cursor
            cursor += width
            if (bytes[end].toInt() == 0 && (width == 1 || bytes[end + 1].toInt() == 0))
                return String(bytes, start, end - start, encoding)
        }
        return null
    }
    readText() ?: return null
    return buildString {
        while (cursor < bytes.size) {
            val word = readText() ?: break
            if (cursor + 4 > bytes.size) break
            val ms = java.nio.ByteBuffer.wrap(bytes, cursor, 4).int.toLong() and 0xffffffffL
            cursor += 4
            if (word.isNotBlank()) appendLine(java.lang.String.format(java.util.Locale.ROOT,
                "[%02d:%02d.%03d]%s", ms / 60000, ms / 1000 % 60, ms % 1000, word.trim()))
        }
    }.takeIf(String::isNotBlank)
}
