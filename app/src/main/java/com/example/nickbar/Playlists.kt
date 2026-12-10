package com.example.nickbar

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

internal const val FAVORITES_ID = "nickbar_favorites"

data class Playlist(
    val id: String,
    val name: String,
    val trackIds: List<Long>,
    val description: String = "",
    val cover: String? = null,
    val smartRules: SmartRules? = null,
)

/** Guarda as playlists num arquivo JSON dentro do app (playlists.json). */
class PlaylistStore(private val context: Context) {
    private val file = AtomicFile(File(context.filesDir, "playlists.json"))

    fun load(): List<Playlist> = try {
        val arr = JSONArray(file.openRead().bufferedReader().use { it.readText() })
        List(arr.length()) { index ->
            val entry = arr.getJSONObject(index)
            val ids = entry.getJSONArray("tracks")
            Playlist(
                id = entry.getString("id"),
                name = entry.getString("name"),
                trackIds = List(ids.length()) { ids.getLong(it) },
                description = entry.optString("description"),
                cover = entry.optString("cover").takeIf { it.isNotBlank() },
                smartRules = entry.optJSONObject("smartRules")?.let { SmartRules.read(it) },
            )
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun save(list: List<Playlist>) {
        val previous = latest
        latest = list
        writer.execute {
            val entries = JSONArray()
            for (playlist in list) {
                entries.put(JSONObject().put("id", playlist.id).put("name", playlist.name)
                    .put("tracks", JSONArray(playlist.trackIds)).put("description", playlist.description)
                    .put("cover", playlist.cover.orEmpty()).apply {
                        playlist.smartRules?.let { put("smartRules", it.toJson()) }
                    })
            }
            val output = runCatching { file.startWrite() }.getOrNull() ?: return@execute
            try {
                output.write(entries.toString().toByteArray(Charsets.UTF_8))
                file.finishWrite(output)
                val covers = list.mapNotNull(Playlist::cover).toSet()
                for (cover in previous.orEmpty().mapNotNull(Playlist::cover)) {
                    if (cover !in covers) PlaylistArtwork.delete(context, cover)
                }
            } catch (_: Exception) {
                file.failWrite(output)
            }
        }
    }

    fun current(): List<Playlist> = latest ?: load().also { latest = it }

    private companion object {
        val writer = Executors.newSingleThreadExecutor()
        @Volatile var latest: List<Playlist>? = null
    }
}
