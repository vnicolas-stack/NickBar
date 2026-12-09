package com.example.nickbar

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import java.io.File
import java.io.InputStream

private const val MAX_LRC_BYTES = 1_000_000

internal fun findLocalLyrics(context: Context, track: Track): String? {
    val resolver = context.contentResolver
    val fileName = track.fileName
    if (fileName.isBlank()) return null
    val targetName = fileName.substringBeforeLast('.') + ".lrc"
    val folder = track.documentFolder
    if (folder != null) {
        val result = runCatching {
            val id = DocumentsContract.getDocumentId(folder)
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, id)
            val projection = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME)
            val uri = resolver.query(children, projection, null, null, null)?.use { cursor ->
                var found: Uri? = null
                while (cursor.moveToNext()) {
                    if (cursor.getString(1)?.equals(targetName, ignoreCase = true) == true) {
                        found = DocumentsContract.buildDocumentUriUsingTree(folder, cursor.getString(0))
                        break
                    }
                }
                found
            }
            uri?.let { resolver.openInputStream(it)?.use(::readLrc) }
        }.getOrNull()
        if (!result.isNullOrBlank()) return result
    }
    return runCatching {
        val filePath = resolver.query(track.uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: return null
        val parent = File(filePath).parentFile ?: return null
        val lrc = File(parent, targetName).takeIf(File::isFile)
            ?: parent.listFiles()?.firstOrNull { it.isFile && it.name.equals(targetName, ignoreCase = true) }
        lrc?.inputStream()?.use(::readLrc)
    }.getOrNull()
}

internal fun readLrc(stream: InputStream): String? {
    val data = stream.readLimited(MAX_LRC_BYTES)
    val charset = when {
        data.size >= 2 && data[0] == 0xFF.toByte() && data[1] == 0xFE.toByte() -> Charsets.UTF_16LE
        data.size >= 2 && data[0] == 0xFE.toByte() && data[1] == 0xFF.toByte() -> Charsets.UTF_16BE
        else -> Charsets.UTF_8
    }
    return data.toString(charset).removePrefix("\uFEFF").trim()
}
