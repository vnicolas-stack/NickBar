package com.example.nickbar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReleaseUpdateDialog(update: GitHubUpdate, onDismiss: () -> Unit, onDownload: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(window) {
            window?.setWindowAnimations(R.style.NickBarDialogWindowMotion)
        }
        BoxWithConstraints(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 620.dp).fillMaxWidth().heightIn(max = maxHeight),
                shape = RoundedCornerShape(18.dp),
                color = Panel,
                contentColor = TextMain,
                border = BorderStroke(1.dp, PanelHi),
                shadowElevation = 8.dp,
            ) {
                Column {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Surface(
                            shape = RoundedCornerShape(8.dp), color = PanelHi, contentColor = Accent,
                            border = BorderStroke(1.dp, Accent.copy(alpha = 0.34f)),
                        ) {
                            Text(update.version, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                        }
                        Text(ui(R.string.nb_update_release_title), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                    HorizontalDivider(color = PanelHi)
                    Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth()
                            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (update.notes.isBlank()) Text(ui(R.string.nb_update_no_notes), color = TextDim)
                        else ReleaseNotes(update.notes)
                    }
                    HorizontalDivider(color = PanelHi)
                    FlowRow(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        TextButton(onClick = onDismiss) { Text(ui(R.string.nb_update_later), color = TextDim) }
                        SettingsButton(onClick = onDownload) { Text(ui(R.string.nb_update_download)) }
                    }
                }
            }
        }
    }
}

private val releaseHeading = Regex("""#{1,6}\s+(.+)""")
private val releaseBullet = Regex("""([-+*]|\d+\.)\s+(.+)""")
private val releaseInline = Regex("""\*\*([^*]+)\*\*|`([^`]+)`|\[([^\]]+)\]\([^)]+\)""")

@Composable
private fun ReleaseNotes(notes: String) {
    val lines = remember(notes) { notes.lineSequence().map(String::trim).toList() }
    for (line in lines) {
        if (line.isEmpty() || line == "---") continue
        val heading = releaseHeading.matchEntire(line)?.groupValues?.get(1)
        val bullet = releaseBullet.matchEntire(line)?.groupValues
        when {
            heading != null -> Text(
                text = formatReleaseLine(heading),
                modifier = Modifier.padding(top = 5.dp, bottom = 2.dp),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
            bullet != null -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(bullet[1].takeIf { it.endsWith('.') } ?: "•", color = Accent)
                Text(formatReleaseLine(bullet[2]), modifier = Modifier.weight(1f), fontSize = 14.sp)
            }
            else -> Text(formatReleaseLine(line), fontSize = 14.sp)
        }
    }
}

private fun formatReleaseLine(text: String) = buildAnnotatedString {
    var index = 0
    for (match in releaseInline.findAll(text)) {
        append(text.substring(index, match.range.first))
        when {
            match.groups[1] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(match.groupValues[1]) }
            match.groups[2] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(match.groupValues[2]) }
            else -> append(match.groupValues[3])
        }
        index = match.range.last + 1
    }
    append(text.substring(index))
}
