package com.example.nickbar

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.constructor.SafeConstructor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class LyricPart(
    val timeMs: Long,
    val text: String,
    val endMs: Long? = null,
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val parts: List<LyricPart> = emptyList(),
)

data class LyricsResult(
    val lines: List<LyricLine>,
    val plainText: String = "",
    val message: String = "",
    val isFromLrclib: Boolean = false,
)

object LyricsRepository {
    private const val PREFS = "nickbar_lyrics"
    private const val MANUAL_PREFIX = "manual_"
    private const val OFFSET_PREFIX = "offset_"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    suspend fun load(context: Context, track: Track, embedded: String?, lyricsFolder: Uri? = null): LyricsResult =
        withContext(Dispatchers.IO) {
            val saved = getManual(context, track).ifBlank { embedded.orEmpty() }
            val raw = if (track.isOnline) saved else saved
                .ifBlank { mp4Lyrics(context, track).orEmpty() }
                .ifBlank { findLocalLyrics(context, track).orEmpty() }
                .ifBlank { findReservedLyrics(context, track, lyricsFolder).orEmpty() }
            if (raw.isNotBlank()) return@withContext fromRaw(raw)
            val online = OnlineLyrics.find(context, track)
            fromRaw(online).copy(isFromLrclib = online.isNotBlank())
        }

    fun getManual(context: Context, track: Track): String = prefs(context).getString(MANUAL_PREFIX + cacheKey(track), "").orEmpty()

    fun saveManual(context: Context, track: Track, text: String) {
        val editor = prefs(context).edit()
        val key = MANUAL_PREFIX + cacheKey(track)
        if (text.isBlank()) editor.remove(key) else editor.putString(key, text.trim())
        editor.apply()
    }

    fun fromRaw(raw: String): LyricsResult {
        val lines = parseTimed(raw)
        return if (lines.isNotEmpty()) LyricsResult(lines) else LyricsResult(emptyList(), raw)
    }

    fun getOffsetMs(context: Context, trackId: Long): Long =
        prefs(context).getLong(OFFSET_PREFIX + trackId, 0L)

    fun saveOffsetMs(context: Context, trackId: Long, value: Long) {
        prefs(context).edit().putLong(OFFSET_PREFIX + trackId, value).apply()
    }

    private fun cacheKey(track: Track): String =
        "${track.artist}|${track.title}|${track.album}".lowercase(Locale.ROOT).hashCode().toString()

    fun parseTimed(raw: String): List<LyricLine> {
        if (raw.trimStart().startsWith("<") && raw.contains("<tt")) return parseTtml(raw)
        if (raw.contains("lines:") && raw.contains("start_ms:")) {
            try {
                val opts = LoaderOptions().apply { maxAliasesForCollections = 10; codePointLimit = 2_000_000 }
                val root = Yaml(SafeConstructor(opts)).load<Any>(raw) as? Map<*, *> ?: return emptyList()
                val rows = root["lines"] as? List<*> ?: return emptyList()
                return rows.mapNotNull { row ->
                    val m = row as? Map<*, *> ?: return@mapNotNull null
                    val start = (m["start_ms"] as? Number)?.toLong() ?: return@mapNotNull null
                    val text = m["text"] as? String ?: return@mapNotNull null
                    val parts = (m["words"] as? List<*>)?.mapNotNull word@{ item ->
                        val w = item as? Map<*, *> ?: return@word null
                        val t = (w["start_ms"] as? Number)?.toLong() ?: return@word null
                        val tx = w["text"] as? String ?: return@word null
                        LyricPart(t, tx, (w["end_ms"] as? Number)?.toLong())
                    }.orEmpty()
                    LyricLine(start, text, if (parts.joinToString("") { it.text }.trim() == text.trim()) parts else emptyList())
                }.sortedBy { it.timeMs }
            } catch (e: Exception) { Log.w("NickBarLyrics", "Lyricsfile inválido", e); return emptyList() }
        }
        return parseLrc(raw)
    }

    private fun parseTtml(raw: String): List<LyricLine> {
        fun stamp(v: String): Long? {
            val s = v.trim()
            if (s.endsWith("ms")) return s.dropLast(2).toDoubleOrNull()?.toLong()
            if (s.endsWith("s")) return s.dropLast(1).toDoubleOrNull()?.let { (it * 1000).toLong() }
            val nums = s.split(':').map { it.toDoubleOrNull() ?: return null }
            if (nums.size !in 2..3) return null
            return (nums.fold(0.0) { a, b -> a * 60 + b } * 1000).toLong()
        }
        return try {
            // Reject DTDs and external entities before parsing user-provided XML.
            if (raw.contains("<!DOCTYPE", true) || raw.contains("<!ENTITY", true)) return emptyList()
            val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true; isExpandEntityReferences = false }
            val doc = factory.newDocumentBuilder().parse(org.xml.sax.InputSource(java.io.StringReader(raw)))
            val rows = doc.getElementsByTagNameNS("*", "p")
            (0 until rows.length).mapNotNull { i ->
                val row = rows.item(i) as org.w3c.dom.Element
                val start = stamp(row.getAttribute("begin")) ?: return@mapNotNull null
                val parts = mutableListOf<LyricPart>()
                val children = row.childNodes
                for (j in 0 until children.length) {
                    val node = children.item(j)
                    if (node is org.w3c.dom.Element && node.localName == "span") {
                        val t = stamp(node.getAttribute("begin"))
                        if (t != null) parts += LyricPart(t, node.textContent, stamp(node.getAttribute("end")))
                    } else if (node.nodeType == org.w3c.dom.Node.TEXT_NODE && parts.isNotEmpty()) {
                        val last = parts.last(); parts[parts.lastIndex] = last.copy(text = last.text + node.textContent)
                    }
                }
                val text = row.textContent.trim()
                LyricLine(start, text, if (parts.joinToString("") { it.text }.trim() == text) parts else emptyList())
            }.sortedBy { it.timeMs }
        } catch (e: Exception) { Log.w("NickBarLyrics", "TTML inválido", e); emptyList() }
    }

    private const val LRC_TIMESTAMP = """(?:\d{1,4}:\d{1,2}:\d{1,2}\.\d+|\d{1,6}:\d{1,2}(?:[.:]\d+)?)"""
    private val lineTimestamp = Regex("""\[($LRC_TIMESTAMP)\]""")
    private val wordTimestamp = Regex("""<($LRC_TIMESTAMP)>""")
    private val lrcHeader = Regex("""\[[A-Za-z][A-Za-z0-9_-]*:[^\]]*\]""")

    private fun lrcTimeMs(stamp: String): Long {
        val fields = stamp.split(':')
        val hasHours = fields.size == 3 && '.' in fields.last()
        val minutes = fields[if (hasHours) 1 else 0].toLong()
        val hours = if (hasHours) fields[0].toLong() else 0L
        val secondsAndFraction = if (hasHours) fields[2].split('.') else
            fields.drop(1).flatMap { it.split('.') }
        val seconds = secondsAndFraction[0].toLong()
        val millis = secondsAndFraction.getOrNull(1)?.take(3)?.padEnd(3, '0')?.toLong() ?: 0L
        return hours * 3_600_000L + minutes * 60_000L + seconds * 1000L + millis
    }

    fun parseLrc(raw: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()

        for (row in raw.lineSequence()) {
            val times = lineTimestamp.findAll(row).map { lrcTimeMs(it.groupValues[1]) }.toList()
            if (times.isEmpty()) continue

            val body = lrcHeader.replace(lineTimestamp.replace(row, ""), "").trim()
            val markers = wordTimestamp.findAll(body).toList()
            val text = wordTimestamp.replace(body, "").trim().ifBlank { "♪" }
            val parts = mutableListOf<LyricPart>()
            val firstMarker = markers.firstOrNull()
            if (firstMarker != null) {
                val prefix = body.substring(0, firstMarker.range.first)
                if (prefix.isNotBlank()) {
                    val firstStart = lrcTimeMs(firstMarker.groupValues[1])
                    parts += LyricPart(minOf(times.first(), firstStart), prefix, firstStart)
                }

                for ((index, marker) in markers.withIndex()) {
                    val next = markers.getOrNull(index + 1)
                    val segment = body.substring(marker.range.last + 1, next?.range?.first ?: body.length)
                    if (segment.isEmpty()) continue
                    val start = lrcTimeMs(marker.groupValues[1])
                    parts += LyricPart(start, segment, next?.let { lrcTimeMs(it.groupValues[1]) })
                }
            }

            if (parts.isNotEmpty()) {
                parts[0] = parts.first().copy(text = parts.first().text.trimStart())
                parts[parts.lastIndex] = parts.last().copy(text = parts.last().text.trimEnd())
            }

            for (time in times) {
                val shift = time - times.first()
                lines += LyricLine(time, text, parts.map { part ->
                    part.copy(timeMs = part.timeMs + shift, endMs = part.endMs?.plus(shift))
                }.filter { it.text.isNotEmpty() })
            }
        }

        return lines.sortedBy { it.timeMs }
    }

    /** Quando o LRC não tem timestamps por palavra, distribui a linha aproximadamente. */
    fun estimatedParts(line: LyricLine, nextTimeMs: Long): List<LyricPart> {
        if (line.parts.isNotEmpty()) return line.parts
        val words = Regex("""\S+\s*""").findAll(line.text).map { it.value }.toList()
        if (words.isEmpty()) return emptyList()

        val span = (nextTimeMs - line.timeMs).coerceIn(600L, 10_000L) * 0.94
        val total = words.sumOf { max(1, it.trim().length) }.toFloat()
        var acc = 0f
        return words.map { word ->
            val result = LyricPart(line.timeMs + (span * acc / total).toLong(), word)
            acc += max(1, word.trim().length)
            result
        }
    }
}
