package com.example.nickbar

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import java.io.File
import java.io.InputStream
import java.util.Locale

private const val MAX_LRC_BYTES = 1_000_000

internal fun findLocalLyrics(context: Context, track: Track): String? {
    val resolver = context.contentResolver
    val fileName = track.fileName
    if (fileName.isBlank()) return null
    val targetName = fileName.substringBeforeLast('.') + ".lrc"
    val folder = track.documentFolder
    if (folder != null) {
        val result = readFolderLyrics(context, folder, listOf(targetName), tree = false)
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

internal fun findReservedLyrics(context: Context, track: Track, folder: Uri?): String? {
    if (folder == null) return null
    val stem = track.fileName.substringBeforeLast('.').ifBlank { track.title }.takeIf(String::isNotBlank)
        ?: return null
    return readFolderLyrics(context, folder, listOf("lrc", "ttml", "lyricsfile", "txt").map { "$stem.$it" }, tree = true)
}

private fun readFolderLyrics(context: Context, folder: Uri, names: List<String>, tree: Boolean): String? =
    runCatching {
        val resolver = context.contentResolver
        val id = if (tree) DocumentsContract.getTreeDocumentId(folder) else DocumentsContract.getDocumentId(folder)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, id)
        val orderedKeys = names.map { it.lowercase(Locale.ROOT) }
        val wanted = orderedKeys.toHashSet()
        val found = mutableMapOf<String, String>()
        val projection = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        resolver.query(children, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext() && found.size < wanted.size) {
                if (cursor.getString(2) == Document.MIME_TYPE_DIR) continue
                val fileId = cursor.getString(0) ?: continue
                val name = cursor.getString(1)?.lowercase(Locale.ROOT) ?: continue
                if (name in wanted) found.putIfAbsent(name, fileId)
            }
        }
        orderedKeys.firstNotNullOfOrNull { key ->
            val fileId = found[key] ?: return@firstNotNullOfOrNull null
            runCatching {
                val uri = DocumentsContract.buildDocumentUriUsingTree(folder, fileId)
                resolver.openInputStream(uri)?.use(::readLrc)?.takeIf(String::isNotBlank)
            }.getOrNull()
        }
    }.getOrNull()

internal fun readLrc(stream: InputStream): String? {
    val data = stream.readLimited(MAX_LRC_BYTES)
    val charset = when {
        data.size >= 2 && data[0] == 0xFF.toByte() && data[1] == 0xFE.toByte() -> Charsets.UTF_16LE
        data.size >= 2 && data[0] == 0xFE.toByte() && data[1] == 0xFF.toByte() -> Charsets.UTF_16BE
        else -> Charsets.UTF_8
    }
    return data.toString(charset).removePrefix("\uFEFF").trim()
}
