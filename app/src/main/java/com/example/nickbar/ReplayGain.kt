package com.example.nickbar

import androidx.media3.common.C
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import kotlin.math.pow

internal enum class ReplayGainMode(val label: String) {
    OFF("Desligado"), TRACK("Faixa"), ALBUM("Álbum"),
}

@UnstableApi
internal fun replayGainFor(tracks: Tracks, mode: ReplayGainMode): Float {
    if (mode == ReplayGainMode.OFF) return 1f
    val tags = mutableMapOf<String, Float>()
    for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_AUDIO || !group.isSelected) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSelected(i)) continue
            val metadata = group.getTrackFormat(i).metadata ?: continue
            for (j in 0 until metadata.length()) {
                val (key, value) = when (val entry = metadata.get(j)) {
                    is VorbisComment -> entry.key to entry.value
                    is TextInformationFrame -> entry.description to entry.values.firstOrNull()
                    else -> continue
                }
                val name = key?.trim()?.lowercase() ?: continue
                if (!name.startsWith("replaygain_")) continue
                val number = value?.trim()?.substringBefore(' ')?.replace(',', '.')?.toFloatOrNull()
                if (number != null && number.isFinite()) tags[name] = number
            }
        }
    }
    val prefix = if (mode == ReplayGainMode.ALBUM && "replaygain_album_gain" in tags) {
        "replaygain_album"
    } else "replaygain_track"
    val db = tags["${prefix}_gain"] ?: return 1f
    val gain = 10f.pow(db.coerceIn(-30f, 15f) / 20f)
    val peak = tags["${prefix}_peak"]?.takeIf { it > 0f }
    return if (peak != null) minOf(gain, 1f / peak) else gain
}
