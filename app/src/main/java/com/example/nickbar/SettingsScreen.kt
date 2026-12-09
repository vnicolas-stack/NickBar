package com.example.nickbar

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import kotlin.math.roundToInt

private enum class SettingsSection(val titleRes: Int, val summaryRes: Int) {
    LIBRARY(R.string.nb_biblioteca, R.string.nb_pastas_de_musicas_e_atualizacao_da_lista),
    PLAYBACK(R.string.nb_reproducao, R.string.nb_crossfade_replaygain_e_temporizador_de_sono),
    VISUALIZER(R.string.nb_visualizador, R.string.nb_barras_espectrograma_e_escala),
    APPEARANCE(R.string.nb_aparencia, R.string.nb_cores_wallpaper_e_opacidade),
    LANGUAGE(R.string.nb_idioma, R.string.nb_idioma_da_interface),
    BACKUP(R.string.nb_backup, R.string.nb_importar_e_exportar_os_dados_do_nickbar),
}

@UnstableApi
@Composable
internal fun SettingsScreen(
    vm: PlayerViewModel,
    active: Boolean,
    importingWallpaper: Boolean,
    onPickWallpaper: () -> Unit,
    onPickFolder: () -> Unit,
    onRequestAudio: () -> Unit,
    audioGranted: Boolean,
    backupBusy: Boolean,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var section by rememberSaveable { mutableStateOf<SettingsSection?>(null) }
    var showPlaybackConfig by rememberSaveable { mutableStateOf(false) }
    val back: () -> Unit = { if (section == null) onClose() else section = null }
    BackHandler(enabled = active, onBack = back)
    if (showPlaybackConfig && section == SettingsSection.PLAYBACK) {
        CrossfadeSettings(vm.playbackSettings) { showPlaybackConfig = false }
    }
    CompositionLocalProvider(LocalContentColor provides TextMain) {
        Column(Modifier.fillMaxSize().background(Bg).safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBtn(Ico.BACK, back)
                Text(
                    ui(section?.titleRes ?: R.string.nb_configuracoes),
                    modifier = Modifier.padding(start = 8.dp),
                    color = TextMain, fontWeight = FontWeight.Bold, fontSize = 24.sp,
                )
            }
            HorizontalDivider(color = PanelHi)
            AnimatedContent(
                targetState = section,
                modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(),
                transitionSpec = { pageMotion(targetState != null) },
                label = "Settings section",
            ) { currentSection ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                    when (currentSection) {
                        null -> for (entry in SettingsSection.entries) {
                            Row(
                                Modifier.fillMaxWidth().clickable { section = entry }.padding(horizontal = 24.dp, vertical = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(ui(entry.titleRes), color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                    Text(ui(entry.summaryRes), color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                                }
                                Text("›", color = Accent, fontSize = 22.sp, modifier = Modifier.padding(start = 12.dp))
                            }
                            HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = PanelHi)
                        }
                        SettingsSection.LIBRARY -> {
                        Text(
                            if (vm.musicFolders.isEmpty()) ui(R.string.nb_biblioteca_do_aparelho)
                            else ui(R.string.nb_1_s_de_2_s_pastas, vm.musicFolders.size, MAX_MUSIC_FOLDERS),
                            color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp),
                        )
                        for (folder in vm.musicFolders) {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    musicFolderLabel(folder),
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    color = TextMain,
                                    maxLines = 2,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    fontSize = 14.sp,
                                )
                                SettingsButton(onClick = { vm.removeMusicFolder(folder) }) { Text(ui(R.string.nb_remover)) }
                            }
                        }
                        SettingsButton(
                            enabled = vm.musicFolders.size < MAX_MUSIC_FOLDERS,
                            onClick = onPickFolder,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        ) { Text(ui(R.string.nb_adicionar_pasta)) }
                        if (!audioGranted && vm.musicFolders.isEmpty()) {
                            SettingsButton(onClick = onRequestAudio, modifier = Modifier.padding(horizontal = 12.dp)) {
                                Text(ui(R.string.nb_permitir_acesso_ao_audio))
                            }
                        }

                        SettingsButton(
                            enabled = !vm.libraryLoading && (audioGranted || vm.musicFolders.isNotEmpty()),
                            onClick = { vm.load(audioGranted, refresh = true) },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        ) { Text(ui(R.string.nb_atualizar_biblioteca)) }
                        }
                        SettingsSection.PLAYBACK -> {
                        SettingsButton(
                            onClick = { showPlaybackConfig = true },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        ) { Text("Crossfade") }
                        PlaybackSettings(vm.playbackSettings)
                        }
                        SettingsSection.VISUALIZER -> {
                        SettingsChoice(ui(R.string.nb_barras), vm.visualizer == Viz.BARS) { vm.changeVisualizer(Viz.BARS) }
                        SettingsChoice(ui(R.string.nb_espectrograma), vm.visualizer == Viz.SPECTROGRAM) { vm.changeVisualizer(Viz.SPECTROGRAM) }

                        SettingsLabel(ui(R.string.nb_escala_do_espectrograma))
                        SettingsChoice(ui(R.string.nb_logaritmica), vm.logScale) { vm.changeLogScale(true) }
                        SettingsChoice("Linear", !vm.logScale) { vm.changeLogScale(false) }
                        }
                        SettingsSection.APPEARANCE -> {
                        NickTheme.entries.filter { it != NickTheme.WALLPAPER }.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { theme ->
                                    FilterChip(selected = NickThemeStore.selected.value == theme,
                                        onClick = { NickThemeStore.choose(context, theme) },
                                        label = { Text(localizedLabel(theme.label), color = theme.accent) },
                                        modifier = Modifier.weight(1f),
                                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = PanelHi, containerColor = Panel))
                                }
                            }
                        }
                        val wallpaper = NickThemeStore.wallpaper.value
                        val wallpaperSelected = NickThemeStore.selected.value == NickTheme.WALLPAPER
                        if (wallpaper != null) {
                            SettingsChoice(localizedLabel(NickTheme.WALLPAPER.label), wallpaperSelected) {
                                NickThemeStore.choose(context, NickTheme.WALLPAPER)
                            }
                        }
                        SettingsButton(
                            onClick = onPickWallpaper,
                            enabled = !importingWallpaper,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        ) {
                            Text(
                                when {
                                    importingWallpaper -> ui(R.string.nb_carregando_imagem)
                                    wallpaper == null -> ui(R.string.nb_escolher_wallpaper)
                                    else -> ui(R.string.nb_trocar_wallpaper)
                                },
                            )
                        }
                        if (wallpaperSelected && wallpaper != null) {
                            val opacity = NickThemeStore.wallpaperOpacity.floatValue
                            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                                Text(ui(R.string.nb_opacidade_do_fundo_1_s, (opacity * 100f).roundToInt()), color = TextDim, fontSize = 13.sp)
                                Slider(
                                    value = opacity,
                                    onValueChange = NickThemeStore::setWallpaperOpacity,
                                    valueRange = 0f..0.35f,
                                    onValueChangeFinished = { NickThemeStore.saveWallpaperOpacity(context) },
                                )
                            }
                        }
                        }
                        SettingsSection.LANGUAGE -> {
                            val activity = context as? android.app.Activity
                            val selectedTag = AppLanguage.choice(context)
                            val options = listOf(
                                "" to ui(R.string.nb_idioma_do_sistema),
                                "pt-BR" to "Português (Brasil)",
                                "en" to "English",
                            )
                            for ((tag, name) in options) {
                                SettingsChoice(name, selectedTag == tag) {
                                    if (activity != null && tag != selectedTag) {
                                        AppLanguage.choose(activity, tag)
                                    }
                                }
                            }
                        }
                        SettingsSection.BACKUP -> {
                        SettingsButton(enabled = !backupBusy, onClick = onExportBackup, modifier = Modifier.padding(horizontal = 12.dp)) {
                            Text(ui(R.string.nb_exportar_backup))
                        }
                        SettingsButton(enabled = !backupBusy, onClick = onImportBackup, modifier = Modifier.padding(horizontal = 12.dp)) {
                            Text(ui(R.string.nb_importar_backup))
                        }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsLabel(title: String) {
    Text(title, color = TextDim, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
}

@Composable
private fun SettingsChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}
