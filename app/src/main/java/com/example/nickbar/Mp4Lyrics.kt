package com.example.nickbar

import android.content.Context
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

private val LYRICS_ATOM = 0xa96c7972.toInt()
private const val TEMPO_ATOM = 0x746d706f  // tmpo
internal val mp4MetadataFormats = setOf("M4A", "MP4", "ALAC", "M4B")

// Metadata may follow the audio payload. Traverse atom sizes without reading unrelated data.
internal fun mp4Lyrics(context: Context, track: Track): String? =
    readMp4Metadata(context, track, LYRICS_ATOM) { channel, payload, size ->
        if (size !in 9L..1_000_008L) return@readMp4Metadata null
        val encoding = channel.bytesAt(payload, 4).int and 0xffffff
        val data = channel.bytesAt(payload + 8, (size - 8).toInt()).array()
        data.toString(if (encoding == 2) Charsets.UTF_16BE else Charsets.UTF_8).trimEnd('\u0000')
    }

internal fun mp4Tempo(context: Context, track: Track): Double? =
    readMp4Metadata(context, track, TEMPO_ATOM) { channel, payload, size ->
        if (size != 10L) return@readMp4Metadata null
        (channel.bytesAt(payload + 8, 2).short.toInt() and 0xffff).takeIf { it > 0 }?.toDouble()
    }

private fun <T> readMp4Metadata(
    context: Context,
    track: Track,
    atom: Int,
    readData: (FileChannel, Long, Long) -> T?,
): T? {
    if (track.format !in mp4MetadataFormats) return null
    return runCatching {
        context.contentResolver.openAssetFileDescriptor(track.uri, "r")?.use { fd ->
            FileInputStream(fd.fileDescriptor).channel.use { channel ->
                val end = if (fd.declaredLength >= 0) fd.startOffset + fd.declaredLength else channel.size()
                findAtomData(channel, fd.startOffset, end, 0, atom, false, readData)
            }
        }
    }.getOrNull()
}

private fun FileChannel.bytesAt(offset: Long, count: Int): ByteBuffer {
    val buffer = ByteBuffer.allocate(count)
    while (buffer.hasRemaining()) {
        if (read(buffer, offset + buffer.position()) <= 0) throw java.io.EOFException()
    }
    buffer.flip()
    return buffer
}

private fun <T> findAtomData(
    channel: FileChannel, start: Long, end: Long, depth: Int, atom: Int, found: Boolean,
    readData: (FileChannel, Long, Long) -> T?,
): T? {
    if (depth > 7) return null
    var pos = start
    while (end - pos >= 8) {
        val header = channel.bytesAt(pos, 8)
        var size = header.int.toLong() and 0xffffffffL
        val type = header.int
        var head = 8
        if (size == 1L) {
            if (end - pos < 16) return null
            size = channel.bytesAt(pos + 8, 8).long
            head = 16
        } else if (size == 0L) size = end - pos
        if (size < head || size > end - pos) return null
        val payload = pos + head
        val next = pos + size
        when (type) {
            0x64617461 -> if (found) readData(channel, payload, next - payload)?.let { return it }
            0x6d6f6f76, 0x75647461, 0x6d657461, 0x696c7374, atom -> {
                val body = payload + if (type == 0x6d657461) 4 else 0
                findAtomData(channel, body, next, depth + 1, atom, type == atom, readData)?.let { return it }
            }
        }
        pos = next
    }
    return null
}
