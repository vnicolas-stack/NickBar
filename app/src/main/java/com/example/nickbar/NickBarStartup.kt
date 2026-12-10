package com.example.nickbar

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import java.io.File

@Composable
internal fun NickBarStartup(
    updates: NickBarUpdateModel,
    introRun: Int,
    screen: @Composable (ready: Boolean) -> Unit,
) {
    var showIntro by remember(introRun) { mutableStateOf(introRun != 0) }
    var ready by remember(introRun) { mutableStateOf(introRun == 0) }
    var permissionsReady by rememberSaveable { mutableStateOf(introRun == 0) }
    LaunchedEffect(showIntro, introRun) {
        if (!showIntro) {
            if (!ready) delay(180)
            ready = true
            permissionsReady = true
        }
    }
    LaunchedEffect(ready, introRun) {
        if (ready && BuildConfig.GITHUB_UPDATES) {
            delay(950)
            updates.checkOnOpen(reopened = introRun > 1)
        }
    }

    Box(Modifier.fillMaxSize()) {
        screen(permissionsReady)
        if (ready && BuildConfig.GITHUB_UPDATES) {
            UpdateOverlay(updates, Modifier.align(Alignment.TopCenter))
        }
        AnimatedVisibility(visible = showIntro, exit = fadeOut(tween(180))) {
            Intro { showIntro = false }
        }
    }
}

@Composable
private fun Intro(onComplete: () -> Unit) {
    val rise = remember { Animatable(0f) }
    val shine = remember { Animatable(0f) }
    BackHandler { onComplete() }
    LaunchedEffect(Unit) {
        rise.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
        shine.animateTo(1f, tween(410, easing = LinearEasing))
        onComplete()
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Bg).safeDrawingPadding().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent().changes.forEach { it.consume() }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val titleSize = (maxWidth.value * 0.17f / fontScale).coerceIn(18f, 72f).sp
        NickBarTitle(
            progress = shine.asState(),
            fontSize = titleSize,
            lineHeight = 150.dp,
            modifier = Modifier.fillMaxWidth().graphicsLayer {
                translationY = 40.dp.toPx() * (1f - rise.value)
                alpha = rise.value
            },
        )
    }
}

@Composable
private fun UpdateOverlay(updates: NickBarUpdateModel, modifier: Modifier) {
    val state by updates.state.collectAsState()
    val context = LocalContext.current
    fun install(apk: File) {
        try {
            check(apk.isFile)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
            context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
            updates.dismiss()
        } catch (_: ActivityNotFoundException) {
            updates.installationFailed()
        } catch (_: SecurityException) {
            updates.installationFailed()
        } catch (_: IllegalStateException) {
            updates.installationFailed()
        } catch (_: IllegalArgumentException) {
            updates.installationFailed()
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val ready = updates.state.value as? UpdateState.Ready
        if (ready != null && context.packageManager.canRequestPackageInstalls()) install(ready.apk)
    }

    val status = when (val now = state) {
        UpdateState.Checking -> ui(R.string.nb_update_checking)
        is UpdateState.Notice -> ui(now.message)
        is UpdateState.Downloading -> ui(R.string.nb_update_progress, now.progress)
        else -> null
    }
    if (status != null) {
        Surface(
            modifier = modifier.safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp)
                .semantics { if (state !is UpdateState.Downloading) liveRegion = LiveRegionMode.Polite },
            shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
            color = PanelHi,
            contentColor = TextMain,
            shadowElevation = 4.dp,
        ) { Text(status, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) }
    }

    when (val now = state) {
        is UpdateState.Available -> ReleaseUpdateDialog(
            update = now.update,
            onDismiss = updates::dismiss,
            onDownload = { updates.download(now.update) },
        )
        is UpdateState.Ready -> NickBarDialog(
            onDismissRequest = updates::dismiss,
            title = { Text(ui(R.string.nb_update_ready)) },
            text = { Text(ui(R.string.nb_update_installer)) },
            confirmButton = {
                TextButton(onClick = {
                    if (context.packageManager.canRequestPackageInstalls()) install(now.apk)
                    else try {
                        permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}")))
                    } catch (_: ActivityNotFoundException) {
                        updates.installationFailed()
                    }
                }) { Text(ui(R.string.nb_update_install)) }
            },
            dismissButton = { TextButton(onClick = updates::dismiss) { Text(ui(R.string.nb_update_later)) } },
            containerColor = PanelHi,
        )
        else -> Unit
    }
}
