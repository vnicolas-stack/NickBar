package com.example.nickbar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val EDITED_TEMPO = "nickbar_edited_tempo"

private val tempoText = Regex("""([0-9]+(?:[.,][0-9]+)?)\s*(?:BPM)?""", RegexOption.IGNORE_CASE)

internal fun parseTempo(text: String?): Double? = tempoText.matchEntire(text?.trim().orEmpty())
    ?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }

@UnstableApi
private fun embeddedTempo(tracks: Tracks): Double? {
    for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_AUDIO || !group.isSelected) continue
        for (trackIndex in 0 until group.length) {
            if (!group.isTrackSelected(trackIndex)) continue
            val metadata = group.getTrackFormat(trackIndex).metadata ?: continue
            for (index in 0 until metadata.length()) {
                val value = when (val entry = metadata[index]) {
                    is VorbisComment -> entry.value.takeIf { entry.key.equals("BPM", true) }
                    is TextInformationFrame -> entry.values.firstOrNull().takeIf {
                        entry.id == "TBPM" || entry.id == "TBP" || entry.description.equals("BPM", true)
                    }
                    else -> null
                }
                parseTempo(value)?.let { return it }
            }
        }
    }
    return null
}

@UnstableApi
@Composable
internal fun rememberPlaybackTempo(player: Player, track: Track): State<Double?> {
    val context = LocalContext.current
    val tempo = remember(player, track.uri) { mutableStateOf<Double?>(null) }
    val editedTempo = remember(player, track.uri) { mutableStateOf<String?>(null) }
    val revision = CoverLoader.revision(track.uri)
    val fileTempo = produceState<Double?>(null, track.uri, revision) {
        if (track.format in mp4MetadataFormats) {
            value = withContext(Dispatchers.IO) { mp4Tempo(context, track) }
        }
    }
    DisposableEffect(player, track.uri) {
        fun refresh() {
            val item = player.currentMediaItem?.takeIf { it.localConfiguration?.uri == track.uri }
            editedTempo.value = item?.mediaMetadata?.extras?.getString(EDITED_TEMPO)
            tempo.value = if (item != null) embeddedTempo(player.currentTracks) else null
        }
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_TRACKS_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_MEDIA_METADATA_CHANGED, Player.EVENT_TIMELINE_CHANGED)) refresh()
            }
        }
        player.addListener(listener)
        refresh()
        onDispose { player.removeListener(listener) }
    }
    return remember(tempo, fileTempo, editedTempo) {
        derivedStateOf {
            val edited = editedTempo.value
            if (edited != null) parseTempo(edited) else fileTempo.value ?: tempo.value
        }
    }
}
