package com.example.nickbar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
internal fun SmartPlaylistEditor(playlist: Playlist?, close: () -> Unit, save: (String, SmartRules) -> Unit) {
    val old = playlist?.smartRules
    var name by rememberSaveable(playlist?.id) { mutableStateOf(playlist?.name.orEmpty()) }
    var format by rememberSaveable(playlist?.id) { mutableStateOf(old?.format.orEmpty()) }
    var favorites by rememberSaveable(playlist?.id) { mutableStateOf(old?.favoritesOnly == true) }
    var added by rememberSaveable(playlist?.id) { mutableStateOf(old?.addedDays?.takeIf { it > 0 }?.toString().orEmpty()) }
    var unplayed by rememberSaveable(playlist?.id) { mutableStateOf(old?.unplayedDays?.takeIf { it > 0 }?.toString().orEmpty()) }
    val addedDays = added.toIntOrNull() ?: 0
    val unplayedDays = unplayed.toIntOrNull() ?: 0

    NickBarDialog(
        onDismissRequest = close,
        title = { Text(ui(R.string.nb_smart_playlist)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(ui(R.string.nb_smart_rule_help))
                OutlinedTextField(name, { name = it.take(120) }, label = { Text(ui(R.string.nb_nome_da_playlist)) },
                    singleLine = true)
                OutlinedTextField(format, { format = it.filter(Char::isLetterOrDigit).take(12) },
                    label = { Text(ui(R.string.nb_smart_format)) }, singleLine = true)
                OutlinedTextField(added, { added = it.filter { c -> c in '0'..'9' }.take(3) },
                    label = { Text(ui(R.string.nb_smart_added_days)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = addedDays > 365)
                OutlinedTextField(unplayed, { unplayed = it.filter { c -> c in '0'..'9' }.take(3) },
                    label = { Text(ui(R.string.nb_smart_unplayed_days)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = unplayedDays > 365)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(ui(R.string.nb_smart_favorites), Modifier.weight(1f))
                    Switch(checked = favorites, onCheckedChange = { favorites = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                save(name.trim(), SmartRules(format.uppercase(Locale.ROOT), addedDays, favorites, unplayedDays))
                close()
            }, enabled = name.isNotBlank() && addedDays <= 365 && unplayedDays <= 365) {
                Text(ui(R.string.nb_salvar))
            }
        },
        dismissButton = { TextButton(onClick = close) { Text(ui(R.string.nb_cancelar)) } },
        containerColor = PanelHi,
    )
}

@UnstableApi
@Composable
internal fun LibraryShortcuts(vm: PlayerViewModel) {
    var showDuplicates by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(
        onClick = { showDuplicates = true },
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 5.dp),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Accent.copy(alpha = 0.42f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Accent),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(ui(R.string.nb_duplicates), fontSize = 12.sp)
    }
    if (showDuplicates) DuplicatesDialog(vm) { showDuplicates = false }
}

@UnstableApi
@Composable
private fun DuplicatesDialog(vm: PlayerViewModel, close: () -> Unit) {
    var groups by rememberSaveable { mutableStateOf<Int?>(null) }
    var results by remember { mutableStateOf<List<List<Track>>?>(null) }
    val library = vm.tracks
    LaunchedEffect(library) {
        val found = withContext(Dispatchers.Default) { findDuplicateGroups(library) }
        results = found
        groups = groups?.takeIf { it in found.indices }
    }
    val matches = results
    val group = groups?.let { matches?.getOrNull(it) }
    NickBarDialog(
        onDismissRequest = close,
        title = { Text(ui(R.string.nb_duplicates)) },
        text = {
            when {
                matches == null -> Text(ui(R.string.nb_buscando))
                matches.isEmpty() -> Text(ui(R.string.nb_duplicates_empty))
                group == null -> LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(matches.size) { index ->
                        val tracks = matches[index]
                        val first = tracks.first()
                        Column(Modifier.fillMaxWidth().clickable { groups = index }.padding(vertical = 10.dp)) {
                            Text(first.title, fontWeight = FontWeight.SemiBold)
                            Text("${first.artist} · ${ui(R.string.nb_1_s_musicas, tracks.size)}", color = TextDim, fontSize = 12.sp)
                        }
                        HorizontalDivider(color = Panel)
                    }
                }
                else -> LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(group, key = Track::id) { track ->
                        Column(Modifier.fillMaxWidth().clickable { vm.playFrom(group, track) }.padding(vertical = 10.dp)) {
                            Text(track.fileName, fontWeight = FontWeight.SemiBold)
                            val quality = if (track.bitrateKbps > 0) " · ${track.bitrateKbps} kbps" else ""
                            Text("${track.format}$quality · ${fmtTime(track.durationMs)}", color = TextDim, fontSize = 12.sp)
                            Text(track.album, color = TextDim, fontSize = 12.sp)
                        }
                        HorizontalDivider(color = Panel)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (group != null) groups = null else close() }) {
                Text(ui(if (group != null) R.string.nb_voltar else R.string.nb_fechar))
            }
        },
        containerColor = PanelHi,
    )
}

@UnstableApi
@Composable
internal fun SegmentLoopDialog(vm: PlayerViewModel, close: () -> Unit) {
    val playback = vm.playbackSettings
    val loop = playback.loop.value
    var error by rememberSaveable { mutableStateOf(false) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    NickBarDialog(
        onDismissRequest = close,
        title = { Text(ui(R.string.nb_loop_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(ui(R.string.nb_loop_help))
                val duration = (vm.current?.durationMs ?: 0L).coerceAtLeast(1L).toFloat()
                Slider(
                    value = (scrub ?: vm.positionMs.toFloat()).coerceIn(0f, duration),
                    onValueChange = { scrub = it },
                    onValueChangeFinished = { scrub?.let { vm.seekTo(it.toLong()) }; scrub = null },
                    valueRange = 0f..duration,
                    enabled = loop?.end == null && duration > 1f,
                )
                val start = loop?.start?.let(::fmtTime) ?: "—"
                val end = loop?.end?.let(::fmtTime) ?: "—"
                Text("A  $start     B  $end", color = Accent)
                TextButton(onClick = { playback.setLoopStart(); error = false }) {
                    Text(ui(R.string.nb_loop_start, fmtTime(vm.positionMs)))
                }
                TextButton(enabled = loop != null, onClick = { error = !playback.setLoopEnd() }) {
                    Text(ui(R.string.nb_loop_end, fmtTime(vm.positionMs)))
                }
                if (error) Text(ui(R.string.nb_loop_invalid))
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(ui(R.string.nb_concluir)) } },
        dismissButton = {
            if (loop != null) TextButton(onClick = { playback.clearLoop(); error = false }) {
                Text(ui(R.string.nb_loop_clear))
            }
        },
        containerColor = PanelHi,
    )
}
