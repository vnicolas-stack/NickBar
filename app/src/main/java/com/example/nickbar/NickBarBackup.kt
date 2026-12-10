package com.example.nickbar

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream

internal object NickBarBackup {
    private const val MAX_BYTES = 12_000_000
    private const val TAGS = "nickbar_tags"
    private const val LYRICS = "nickbar_lyrics"

    fun export(context: Context, uri: Uri, playlists: List<Playlist>) {
        val entries = JSONArray()
        for (playlist in playlists) {
            entries.put(JSONObject().put("id", playlist.id).put("name", playlist.name)
                .put("tracks", JSONArray(playlist.trackIds)).put("description", playlist.description).apply {
                    playlist.smartRules?.let { put("smartRules", it.toJson()) }
                })
        }
        val backup = JSONObject()
            .put("format", "NickBar")
            .put("version", 1)
            .put("playlists", entries)
            .put("tags", JSONObject(preferences(context, TAGS).all.filterValues { it is String }))
            .put("lyrics", JSONObject(preferences(context, LYRICS).all.filter { (key, value) ->
                key.startsWith("manual_") && value is String || key.startsWith("offset_") && value is Long
            }))
        val bytes = backup.toString(2).toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_BYTES)
        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
    }

    fun importBackup(context: Context, uri: Uri): List<Playlist> {
        val content = checkNotNull(context.contentResolver.openInputStream(uri)).use { it.readLimited(MAX_BYTES) }
        val backup = JSONObject(content.toString(Charsets.UTF_8).removePrefix("\uFEFF"))
        require(backup.getString("format") == "NickBar" && backup.getInt("version") == 1)

        val array = backup.getJSONArray("playlists")
        val playlists = List(array.length()) { index ->
            val entry = array.getJSONObject(index)
            val id = entry.getString("id")
            val name = entry.getString("name")
            require(id.isNotBlank() && name.isNotBlank())
            val ids = entry.getJSONArray("tracks")
            Playlist(id, name, List(ids.length()) { ids.getLong(it) }.distinct(),
                entry.optString("description").take(500),
                smartRules = entry.optJSONObject("smartRules")?.let { SmartRules.read(it) })
        }
        val tags = backup.getJSONObject("tags")
        val lyrics = backup.getJSONObject("lyrics")
        merge(context, TAGS, tags) { key, value ->
            if (key.substringAfterLast('/') in setOf("title", "artist", "album", "genre") && value is String) value else null
        }
        merge(context, LYRICS, lyrics) { key, value ->
            when {
                key.startsWith("manual_") && value is String -> value
                key.startsWith("offset_") && value is Number -> value.toLong().coerceIn(-30_000L, 30_000L)
                else -> null
            }
        }
        return playlists
    }

    private fun merge(context: Context, name: String, json: JSONObject, supported: (String, Any) -> Any?) {
        val preferences = preferences(context, name)
        val edit = preferences.edit()
        for (key in json.keys()) {
            if (preferences.contains(key)) continue
            when (val value = supported(key, json.get(key))) {
                is String -> edit.putString(key, value)
                is Long -> edit.putLong(key, value)
            }
        }
        check(edit.commit())
    }

    private fun preferences(context: Context, name: String) =
        context.getSharedPreferences(name, Context.MODE_PRIVATE)
}

internal fun InputStream.readLimited(maxBytes: Int): ByteArray {
    val result = ByteArrayOutputStream()
    val chunk = ByteArray(8192)
    while (true) {
        val count = read(chunk)
        if (count < 0) break
        require(result.size() <= maxBytes - count)
        result.write(chunk, 0, count)
    }
    return result.toByteArray()
}
