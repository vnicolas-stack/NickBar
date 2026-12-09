package com.example.nickbar

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal class LibrarySnapshot(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "music_library_snapshot.json"))

    @Synchronized
    fun read(source: Pair<Boolean, List<Uri>>): List<Track>? = runCatching {
        val snapshot = JSONObject(file.openRead().bufferedReader().use { it.readText() })
        if (snapshot.getInt("version") != 1 ||
            snapshot.getBoolean("audioPermission") != source.first ||
            snapshot.getJSONArray("folders").toString() != foldersJson(source).toString()
        ) return@runCatching null
        val tracks = snapshot.getJSONArray("tracks")
        List(tracks.length()) { index ->
            val item = tracks.getJSONObject(index)
            Track(
                id = item.getLong("id"),
                uri = Uri.parse(item.getString("uri")),
                title = item.getString("title"),
                artist = item.getString("artist"),
                album = item.getString("album"),
                durationMs = item.getLong("duration"),
                trackNumber = item.getInt("number"),
                year = item.getInt("year"),
                sizeBytes = item.getLong("size"),
                fileName = item.getString("file"),
                bitrateKbps = item.getInt("bitrate"),
                genre = item.getString("genre"),
                albumId = item.getLong("albumId"),
                documentFolder = item.optString("folder").takeIf(String::isNotBlank)?.let(Uri::parse),
            )
        }
    }.getOrNull()

    @Synchronized
    fun write(source: Pair<Boolean, List<Uri>>, tracks: List<Track>) {
        val items = JSONArray()
        for (track in tracks) {
            items.put(JSONObject()
                .put("id", track.id).put("uri", track.uri.toString()).put("title", track.title)
                .put("artist", track.artist).put("album", track.album).put("duration", track.durationMs)
                .put("number", track.trackNumber).put("year", track.year).put("size", track.sizeBytes)
                .put("file", track.fileName).put("bitrate", track.bitrateKbps).put("genre", track.genre)
                .put("albumId", track.albumId).put("folder", track.documentFolder?.toString().orEmpty()))
        }
        val output = file.startWrite()
        try {
            val snapshot = JSONObject().put("version", 1).put("audioPermission", source.first)
                .put("folders", foldersJson(source)).put("tracks", items)
            output.write(snapshot.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
    }

    private fun foldersJson(source: Pair<Boolean, List<Uri>>) = JSONArray(source.second.map(Uri::toString))
}
