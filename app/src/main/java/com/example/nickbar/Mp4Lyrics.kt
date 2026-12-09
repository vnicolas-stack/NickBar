package com.example.nickbar

import android.content.Context
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

// The lyrics atom can be after the audio payload. Skip unrelated atoms by size.
internal fun mp4Lyrics(context: Context, track: Track): String? {
    if (track.format !in setOf("M4A", "MP4", "ALAC", "M4B")) return null
    return runCatching {
        context.contentResolver.openAssetFileDescriptor(track.uri, "r")?.use { fd ->
            FileInputStream(fd.fileDescriptor).channel.use { channel ->
                val end = if (fd.declaredLength >= 0) fd.startOffset + fd.declaredLength else channel.size()
                lyricsAtom(channel, fd.startOffset, end, 0, false)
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

private fun lyricsAtom(channel: FileChannel, start: Long, end: Long, depth: Int, lyrics: Boolean): String? {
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
            0x64617461 -> if (lyrics && next - payload in 9L..1_000_008L) {
                val encoding = channel.bytesAt(payload, 4).int and 0xffffff
                val data = channel.bytesAt(payload + 8, (next - payload - 8).toInt()).array()
                return data.toString(if (encoding == 2) Charsets.UTF_16BE else Charsets.UTF_8).trimEnd('\u0000')
            }
            0x6d6f6f76, 0x75647461, 0x6d657461, 0x696c7374, 0xa96c7972.toInt() -> {
                val body = payload + if (type == 0x6d657461) 4 else 0
                lyricsAtom(channel, body, next, depth + 1, type == 0xa96c7972.toInt())?.let { return it }
            }
        }
        pos = next
    }
    return null
}
