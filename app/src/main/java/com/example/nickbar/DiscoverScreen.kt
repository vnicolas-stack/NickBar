package com.example.nickbar

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@UnstableApi
@Composable
internal fun DiscoverScreen(
    active: Boolean,
    vm: PlayerViewModel,
    onLibraryChanged: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val resultsScroll = rememberLazyListState()
    val downloadsScroll = rememberLazyListState()
    var query by rememberSaveable { mutableStateOf("") }
    var showDownloads by rememberSaveable { mutableStateOf(false) }
    var downloadableOnly by rememberSaveable { mutableStateOf(false) }
    var filtersOpen by remember { mutableStateOf(false) }
    var searchedTerm by remember { mutableStateOf("") }
    var nextOffset by remember { mutableStateOf<Int?>(null) }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(emptyList<AudiusTrack>()) }
    var downloads by remember { mutableStateOf(emptyList<Track>()) }
    var notice by remember { mutableStateOf<Int?>(null) }
    var openingId by remember { mutableStateOf<String?>(null) }
    var playJob by remember { mutableStateOf<Job?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var downloading by remember { mutableStateOf<AudiusTrack?>(null) }
    var progress by remember { mutableStateOf<Int?>(null) }

    suspend fun refreshDownloads() {
        downloads = withContext(Dispatchers.IO) { MusicRepository.queryDownloads(context) }
    }

    LaunchedEffect(active, showDownloads) {
        if (active) {
            try {
                refreshDownloads()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                notice = R.string.nb_discover_files_error
            }
        } else {
            filtersOpen = false
            playJob?.cancel()
        }
    }

    fun search(more: Boolean = false) {
        val term = if (more) searchedTerm else query.trim()
        val offset = if (more) (nextOffset ?: return) else 0
        if (term.isBlank() || searching) return
        focus.clearFocus()
        notice = null
        if (!more) {
            results = emptyList()
            searchedTerm = ""
            nextOffset = null
            resultsScroll.requestScrollToItem(0)
        }
        searching = true
        scope.launch {
            try {
                val page = AudiusCatalog.search(term, offset)
                val previous = results
                results = (previous + page.tracks).distinctBy(AudiusTrack::id)
                searchedTerm = term
                nextOffset = page.nextOffset?.takeIf { offset == 0 || results.size > previous.size }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                notice = R.string.nb_discover_search_error
            } finally {
                searching = false
            }
        }
    }

    fun play(item: AudiusTrack) {
        if (openingId != null) return
        if (vm.current?.audiusId == item.id && !vm.onlinePlaybackError) {
            onOpenPlayer()
            return
        }
        notice = null
        openingId = item.id
        playJob = scope.launch {
            try {
                vm.playAudius(item, AudiusCatalog.streamUrl(item.id))
                onOpenPlayer()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                notice = R.string.nb_discover_play_error
            } finally {
                openingId = null
            }
        }
    }

    fun download(item: AudiusTrack) {
        if (downloading != null) return
        downloading = item
        progress = null
        notice = null
        downloadJob = scope.launch {
            try {
                AudiusCatalog.download(context, item) { percentage ->
                    withContext(Dispatchers.Main) { progress = percentage }
                }
                onLibraryChanged()
                refreshDownloads()
                notice = R.string.nb_discover_saved
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                notice = R.string.nb_discover_download_error
            } finally {
                downloading = null
                progress = null
            }
        }
    }

    if (!active) return
    val shown = if (downloadableOnly) results.filter(AudiusTrack::canDownload) else results
    Column(Modifier.fillMaxSize()) {
        Text(ui(R.string.nb_discover_title), color = TextMain, fontSize = 24.sp,
            fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            DiscoverChip(ui(R.string.nb_discover_online), !showDownloads) { showDownloads = false }
            DiscoverChip(ui(R.string.nb_discover_downloaded), showDownloads) { showDownloads = true }
        }
        if (!showDownloads) {
            val searchLabel = ui(R.string.nb_buscar)
            val filterLabel = ui(R.string.nb_discover_filters)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(120) },
                    placeholder = { Text(ui(R.string.nb_discover_query)) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    trailingIcon = {
                        IconBtn(Ico.SEARCH, { search() },
                            tint = if (query.isNotBlank() && !searching) Accent else TextDim,
                            modifier = Modifier.semantics { contentDescription = searchLabel })
                    },
                )
                Box {
                    IconBtn(Ico.FILTER, { filtersOpen = true },
                        tint = if (downloadableOnly) Accent else TextDim,
                        modifier = Modifier.semantics { contentDescription = filterLabel })
                    DropdownMenu(expanded = filtersOpen, onDismissRequest = { filtersOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(ui(R.string.nb_discover_download_filter)) },
                            leadingIcon = { Checkbox(checked = downloadableOnly, onCheckedChange = null) },
                            onClick = {
                                downloadableOnly = !downloadableOnly
                                filtersOpen = false
                            },
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = if (showDownloads) downloadsScroll else resultsScroll,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            downloading?.let { track ->
                item(key = "download-progress") {
                    DiscoverCard {
                        Text(ui(R.string.nb_discover_downloading, track.title), color = TextMain)
                        val percent = progress
                        if (percent == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent)
                        else LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth(), color = Accent)
                        TextButton(onClick = { downloadJob?.cancel() }) {
                            Text(ui(R.string.nb_cancelar), color = Accent)
                        }
                    }
                }
            }
            notice?.let { id ->
                item(key = "notice") { Text(ui(id), color = TextDim, fontSize = 13.sp) }
            }

            if (showDownloads) {
                item(key = "download-folder") {
                    Text(ui(R.string.nb_discover_folder, NICKBAR_DOWNLOAD_FOLDER.trimEnd('/')), color = TextDim, fontSize = 13.sp)
                }
                if (downloads.isEmpty()) {
                    item(key = "downloads-empty") { Text(ui(R.string.nb_discover_downloads_empty), color = TextDim) }
                }
                items(downloads, key = { "local-${it.id}" }) { track ->
                    DiscoverCard {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(track, 56.dp)
                            Column(Modifier.weight(1f)) {
                                DiscoverTrackTitle(track.title, track.artist)
                            }
                        }
                        TextButton(onClick = {
                            vm.playFrom(downloads, track)
                            onOpenPlayer()
                        }) {
                            Text(ui(R.string.nb_discover_listen), color = Accent)
                        }
                    }
                }
            } else {
                if (searchedTerm.isEmpty() && !searching && notice == null) {
                    item(key = "search-help") { Text(ui(R.string.nb_discover_search_help), color = TextDim) }
                }
                if (searchedTerm.isNotEmpty() && shown.isEmpty() && !searching) {
                    item(key = "search-empty") {
                        val message = if (downloadableOnly && results.isNotEmpty())
                            R.string.nb_discover_no_download_results else R.string.nb_discover_no_results
                        Text(ui(message), color = TextDim)
                    }
                }
                items(shown, key = AudiusTrack::id) { item ->
                    val saved = downloads.firstOrNull { it.fileName.substringBeforeLast('.').endsWith(" [${item.id}]") }
                    AudiusTrackCard(
                        track = item,
                        opening = item.id == openingId,
                        playAvailable = openingId == null,
                        saved = saved != null,
                        downloadAvailable = downloading == null,
                        onPlay = {
                            if (saved == null) play(item)
                            else {
                                vm.playFrom(downloads, saved)
                                onOpenPlayer()
                            }
                        },
                        onDownload = { download(item) },
                        onSource = {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.source)))
                            } catch (_: ActivityNotFoundException) {
                                notice = R.string.nb_nenhum_navegador_disponivel
                            }
                        },
                    )
                }
                if (searching) {
                    item(key = "search-loading") {
                        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Accent)
                        }
                    }
                } else if (nextOffset != null) {
                    item(key = "search-more") {
                        TextButton(onClick = { search(more = true) }) {
                            Text(ui(R.string.nb_discover_load_more), color = Accent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Panel, labelColor = TextDim,
            selectedContainerColor = PanelHi, selectedLabelColor = Accent,
        ),
    )
}

@Composable
private fun DiscoverCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        color = Panel, border = BorderStroke(1.dp, PanelHi),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            content()
        }
    }
}

@Composable
private fun DiscoverTrackTitle(title: String, artist: String) {
    Text(title, color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(artist, color = TextDim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudiusTrackCard(
    track: AudiusTrack,
    opening: Boolean,
    playAvailable: Boolean,
    saved: Boolean,
    downloadAvailable: Boolean,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onSource: () -> Unit,
) {
    DiscoverCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(null, 64.dp, artwork = track.artwork)
            Column(Modifier.weight(1f)) {
                DiscoverTrackTitle(track.title, track.artist)
                val details = listOfNotNull(
                    track.album.takeIf(String::isNotBlank),
                    track.durationMs.takeIf { it > 0 }?.let(::fmtTime),
                ).joinToString(" · ")
                if (details.isNotBlank()) {
                    Text(details, color = TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (track.canStream || saved) {
                TextButton(onClick = onPlay, enabled = playAvailable) {
                    Text(ui(if (opening) R.string.nb_discover_buffering else R.string.nb_discover_listen),
                        color = if (playAvailable) Accent else TextDim)
                }
            }
            if (track.canDownload && !saved) {
                TextButton(onClick = onDownload, enabled = downloadAvailable) { Text(ui(R.string.nb_discover_download)) }
            }
            TextButton(onClick = onSource) { Text(ui(R.string.nb_discover_source), color = TextDim) }
        }
        if (!track.canStream && !saved) Text(ui(R.string.nb_discover_stream_unavailable), color = TextDim, fontSize = 12.sp)
        if (saved) Text(ui(R.string.nb_discover_already_saved), color = TextDim, fontSize = 12.sp)
    }
}
