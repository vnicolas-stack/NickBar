package com.example.nickbar

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.AtomicFile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import java.text.Normalizer
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import javax.net.ssl.HttpsURLConnection
import kotlin.math.abs
import kotlin.math.roundToLong

internal object OnlineLyrics {
    private const val MAX_BYTES = 1_000_000
    private const val RECHECK_AFTER_MS = 24 * 60 * 60 * 1000L
    private const val MAX_DURATION_DIFFERENCE_SECONDS = 2.0
    private const val CACHE_DIRECTORY = "lrclib-v3"
    private const val LRCLIB = "https://lrclib.net/api/get"
    private const val LRCLIB_SEARCH = "https://lrclib.net/api/search"
    private const val LRCLIB_APP_ID = "BHdlGWuV4ql8EGqyBbvs6FLAB9Ar-m-jyTqfqosgSak"
    const val LRCLIB_AUTHORIZATION_URL = "https://lrclib.net/developers/authorizations/$LRCLIB_APP_ID"
    private val locks = Array(16) { Mutex() }
    private val lrclibLock = Mutex()
    private var lrclibRetryAtMs = 0L
    private val diacritics = Regex("\\p{M}+")
    private val separators = Regex("[^\\p{L}\\p{N}]+")

    private data class SearchMatch(
        val lyrics: String,
        val quality: Int,
        val sameAlbum: Boolean,
        val durationDifference: Double,
    )

    // Called from Dispatchers.IO. Keep downloads separate from user-written lyrics.
    suspend fun find(context: Context, track: Track): String {
        if (!BuildConfig.USE_EXTERNAL_LYRICS) return ""
        val artist = track.artist.trim()
        val title = track.title.trim()
        if (artist.isEmpty() || artist == "Artista desconhecido" || title.isEmpty() || track.durationMs <= 0) return ""
        val album = track.album.trim().takeUnless { it == "Álbum desconhecido" }.orEmpty()
        val fingerprint = listOf(track.uri.toString(), artist, title, album, track.durationMs.toString()).joinToString("\u0000")
        val digest = MessageDigest.getInstance("SHA-256").digest(fingerprint.toByteArray(Charsets.UTF_8))
        val key = digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return locks[(digest[0].toInt() and 0xff) % locks.size].withLock {
            // Older cache entries don't identify their source.
            val directory = File(context.noBackupFilesDir, CACHE_DIRECTORY).apply { mkdirs() }
            val target = File(directory, key)
            val atomic = AtomicFile(target)
            val cached = readCache(atomic)
            if (cached != null && quality(cached) == 3) return@withLock cached
            val age = System.currentTimeMillis() - target.lastModified()
            if (cached != null && age in 0L until RECHECK_AFTER_MS) return@withLock cached
            val duration = track.durationMs / 1000.0
            val lrclib = findLrclib(title, artist, album, duration) ?: return@withLock cached.orEmpty()
            val raw = if (quality(lrclib) >= quality(cached.orEmpty())) lrclib else cached.orEmpty()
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

    private suspend fun findLrclib(
        title: String,
        artist: String,
        album: String,
        duration: Double,
    ): String? {
        val exact = tryRequest(metadataUri(LRCLIB, title, artist, album, duration.roundToLong())) {
            preferredLyrics(JSONObject(it))
        } ?: return null
        if (quality(exact) >= 2) return exact

        val searchUri = trackUri(LRCLIB_SEARCH, title, artist).build()
        val searched = tryRequest(searchUri) {
            selectSearchMatch(JSONArray(it), title, artist, album, duration)
        }
        // Keep a usable exact result even when the secondary lookup fails.
        if (searched == null) return exact.takeIf { it.isNotBlank() }
        return listOf(exact, searched).maxByOrNull(::quality).orEmpty()
    }

    private fun selectSearchMatch(
        results: JSONArray,
        title: String,
        artist: String,
        album: String,
        duration: Double,
    ): String {
        val matchTitle = matchText(title)
        val matchArtist = matchText(artist)
        val matchAlbum = matchText(album)
        if (matchTitle.isBlank() || matchArtist.isBlank()) return ""

        return (0 until results.length()).asSequence().mapNotNull { index ->
            val record = results.optJSONObject(index) ?: return@mapNotNull null
            if (matchText(record.optString("trackName")) != matchTitle ||
                matchText(record.optString("artistName")) != matchArtist
            ) return@mapNotNull null
            val difference = abs(record.optDouble("duration", Double.NaN) - duration)
            if (!difference.isFinite() || difference > MAX_DURATION_DIFFERENCE_SECONDS) return@mapNotNull null
            val lyrics = preferredLyrics(record)
            if (lyrics.isBlank()) return@mapNotNull null
            val sameAlbum = matchAlbum.isNotBlank() && matchText(record.optString("albumName")) == matchAlbum
            SearchMatch(lyrics, quality(lyrics), sameAlbum, difference)
        }.maxWithOrNull(
            compareBy<SearchMatch> { it.quality }
                .thenBy { it.sameAlbum }
                .thenByDescending { it.durationDifference }
        )?.lyrics.orEmpty()
    }

    private fun matchText(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFKD).lowercase()
            .replace(diacritics, "").replace(separators, " ").trim()

    private suspend fun tryRequest(uri: Uri, decode: (String) -> String): String? =
        try {
            lrclibLock.withLock {
                if (SystemClock.elapsedRealtime() < lrclibRetryAtMs) null
                else request(uri, decode)
            }
        } catch (_: IOException) {
            null
        } catch (_: org.json.JSONException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun metadataUri(endpoint: String, title: String, artist: String, album: String, duration: Long): Uri =
        trackUri(endpoint, title, artist)
            .apply { if (album.isNotBlank()) appendQueryParameter("album_name", album) }
            .appendQueryParameter("duration", duration.toString())
            .build()

    private fun trackUri(endpoint: String, title: String, artist: String): Uri.Builder =
        Uri.parse(endpoint).buildUpon()
            .appendQueryParameter("track_name", title)
            .appendQueryParameter("artist_name", artist)

    // An empty string is a confirmed miss. Null represents a temporary failure.
    private fun request(uri: Uri, decode: (String) -> String): String? {
        val connection = URL(uri.toString()).openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5000
            connection.readTimeout = 7000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "NickBar/${BuildConfig.VERSION_NAME} (https://github.com/$NICKBAR_REPOSITORY)")
            connection.setRequestProperty("Lrclib-App-Id", LRCLIB_APP_ID)
            val statusCode = connection.responseCode
            if (statusCode == 429 || statusCode == 503) {
                val now = SystemClock.elapsedRealtime()
                val delay = retryDelayMs(connection.getHeaderField("Retry-After"), statusCode)
                lrclibRetryAtMs = now + delay.coerceAtMost(Long.MAX_VALUE - now)
            }
            return when (statusCode) {
                404 -> ""
                200 -> connection.inputStream.use { decode(it.readLimited(MAX_BYTES).toString(Charsets.UTF_8)) }
                else -> null
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun retryDelayMs(header: String?, statusCode: Int): Long {
        val value = header?.trim()
        val seconds = value?.toLongOrNull()
        if (seconds != null && seconds >= 0) {
            return seconds.coerceAtMost(Long.MAX_VALUE / 1000L) * 1000L
        }
        if (!value.isNullOrEmpty()) {
            try {
                val date = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)
                return (date.toInstant().toEpochMilli() - System.currentTimeMillis()).coerceAtLeast(0L)
            } catch (_: DateTimeParseException) {
                // Fall back when the server did not send a valid Retry-After.
            }
        }
        return if (statusCode == 429) 60_000L else 1_000L
    }
}
