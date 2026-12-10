package com.example.nickbar

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlin.math.roundToLong

internal object OnlineLyrics {
    private const val MAX_BYTES = 1_000_000
    private const val RETRY_MISS_AFTER_MS = 24 * 60 * 60 * 1000L
    private const val LEGACY_CACHE_DIRECTORY = "lrclib"
    private const val LRCLIB = "https://lrclib.net/api/get"
    private const val LYRICS_OVH = "https://api.lyrics.ovh/v1"
    private val useExternal = BuildConfig.USE_EXTERNAL_LYRICS
    private val catalog = BuildConfig.LYRICS_ENDPOINT
    // Separate catalog-only entries from results that can come from external sources.
    private val ownCacheSuffix = "catalog-" + MessageDigest.getInstance("SHA-256")
        .digest("$catalog|false".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    private val locks = Array(16) { Mutex() }

    // Called from Dispatchers.IO. Keep downloads separate from user-written lyrics.
    suspend fun find(context: Context, track: Track): String {
        if (catalog.isBlank() && !useExternal) return ""
        val artist = track.artist.trim()
        val title = track.title.trim()
        if (artist.isEmpty() || artist == "Artista desconhecido" || title.isEmpty() || track.durationMs <= 0) return ""
        val album = track.album.trim().takeUnless { it == "Álbum desconhecido" }.orEmpty()
        val fingerprint = listOf(track.uri.toString(), artist, title, album, track.durationMs.toString()).joinToString("\u0000")
        val digest = MessageDigest.getInstance("SHA-256").digest(fingerprint.toByteArray(Charsets.UTF_8))
        val key = digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return locks[(digest[0].toInt() and 0xff) % locks.size].withLock {
            val directory = File(context.noBackupFilesDir, LEGACY_CACHE_DIRECTORY).apply { mkdirs() }
            val catalogOnly = File(directory, "$key.$ownCacheSuffix")
            val target = if (useExternal) File(directory, "${catalogOnly.name}.external-v1") else catalogOnly
            val atomic = AtomicFile(target)
            val cached = readCache(atomic)
            if (!cached.isNullOrEmpty()) return@withLock cached
            val previous = if (useExternal) readCache(AtomicFile(catalogOnly)).orEmpty() else ""
            val age = System.currentTimeMillis() - target.lastModified()
            if (cached != null && age in 0L until RETRY_MISS_AFTER_MS) return@withLock previous

            val duration = (track.durationMs / 1000.0).roundToLong()
            val own = if (catalog.isBlank()) "" else tryRequest(metadataUri(catalog, title, artist, album, duration), ::preferredLyrics)
            val lrclib = if (useExternal && quality(own.orEmpty()) < 3) {
                tryRequest(metadataUri(LRCLIB, title, artist, album, duration), ::preferredLyrics)
            } else ""
            val best = listOf(own.orEmpty(), lrclib.orEmpty(), previous).maxByOrNull(::quality).orEmpty()
            // Lyrics.ovh only provides plain text, so it cannot improve an existing match.
            val backup = if (useExternal && best.isBlank()) {
                val uri = Uri.parse(LYRICS_OVH).buildUpon().appendPath(artist).appendPath(title).build()
                tryRequest(uri) { it.lyricText("lyrics") }
            } else ""
            val raw = best.ifBlank { backup.orEmpty() }
            // Retry a temporarily unavailable source on a later lookup.
            if (own == null || lrclib == null || backup == null) return@withLock raw
            val bytes = raw.toByteArray(Charsets.UTF_8)
            if (bytes.size <= MAX_BYTES) {
                try {
                    val output = atomic.startWrite()
                    try {
                        output.write(bytes)
                        atomic.finishWrite(output)
                    } catch (error: IOException) {
                        atomic.failWrite(output)
                        throw error
                    }
                } catch (_: IOException) {
                    // The fetched lyrics can still be displayed when disk writes fail.
                }
            }
            raw
        }
    }

    private fun readCache(file: AtomicFile): String? = try {
        file.openRead().use { it.readLimited(MAX_BYTES).toString(Charsets.UTF_8) }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun quality(raw: String): Int {
        if (raw.isBlank()) return 0
        val lines = LyricsRepository.parseTimed(raw)
        if (lines.isEmpty()) return 1
        return if (lines.any { it.parts.isNotEmpty() }) 3 else 2
    }

    private fun JSONObject.lyricText(field: String): String =
        if (isNull(field)) "" else optString(field).trim()

    private fun preferredLyrics(json: JSONObject): String {
        if (json.optBoolean("instrumental")) return ""
        val precise = json.lyricText("lyricsfile")
        val synced = json.lyricText("syncedLyrics")
        val timed = listOf(precise, synced)
            .map { it to quality(it) }
            .filter { (_, rank) -> rank >= 2 }
            .maxByOrNull { (_, rank) -> rank }
        return timed?.first ?: json.lyricText("plainLyrics")
    }

    private fun tryRequest(uri: Uri, decode: (JSONObject) -> String): String? =
        try {
            request(uri, decode)
        } catch (_: IOException) {
            null
        } catch (_: org.json.JSONException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun metadataUri(endpoint: String, title: String, artist: String, album: String, duration: Long): Uri =
        Uri.parse(endpoint).buildUpon()
            .appendQueryParameter("track_name", title)
            .appendQueryParameter("artist_name", artist)
            .appendQueryParameter("album_name", album)
            .appendQueryParameter("duration", duration.toString())
            .build()

    // An empty string is a confirmed miss. Null represents a temporary failure.
    private fun request(uri: Uri, decode: (JSONObject) -> String): String? {
        val connection = URL(uri.toString()).openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5000
            connection.readTimeout = 7000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "NickBar/${BuildConfig.VERSION_NAME} (https://github.com/$NICKBAR_REPOSITORY)")
            return when (connection.responseCode) {
                404 -> ""
                200 -> {
                    val json = connection.inputStream.use {
                        JSONObject(it.readLimited(MAX_BYTES).toString(Charsets.UTF_8))
                    }
                    decode(json)
                }
                else -> null
            }
        } finally {
            connection.disconnect()
        }
    }
}
