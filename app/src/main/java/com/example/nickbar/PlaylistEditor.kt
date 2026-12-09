package com.example.nickbar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

internal object PlaylistArtwork {
    private val filename = Regex("playlist-[a-f0-9-]{36}\\.jpg")
    fun file(context: Context, name: String?): File? =
        name?.takeIf(filename::matches)?.let { File(context.filesDir, it) }

    fun delete(context: Context, name: String?) {
        file(context, name)?.delete()
    }

    fun save(context: Context, uri: Uri): String {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val scale = minOf(1f, 720f / maxOf(info.size.width, info.size.height))
            decoder.setTargetSize(
                (info.size.width * scale).roundToInt().coerceAtLeast(1),
                (info.size.height * scale).roundToInt().coerceAtLeast(1),
            )
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val name = "playlist-${UUID.randomUUID()}.jpg"
        val target = checkNotNull(file(context, name))
        try {
            target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            return name
        } catch (error: Exception) {
            target.delete()
            throw error
        } finally {
            bitmap.recycle()
        }
    }
}

@Composable
internal fun PlaylistCover(playlist: Playlist, fallback: Track?, size: Dp) {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, playlist.cover, size) {
        value = withContext(Dispatchers.IO) {
            PlaylistArtwork.file(context, playlist.cover)?.let {
                val options = BitmapFactory.Options().apply { inSampleSize = if (size <= 64.dp) 4 else 2 }
                BitmapFactory.decodeFile(it.path, options)?.asImageBitmap()
            }
        }
    }
    val artwork = image
    if (artwork == null) Cover(fallback, size)
    else Image(artwork, null, Modifier.size(size).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
}

@Composable
internal fun PlaylistEditor(playlist: Playlist, dismiss: () -> Unit, save: (String, String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember(playlist.id) { mutableStateOf(playlist.name) }
    var description by remember(playlist.id) { mutableStateOf(playlist.description) }
    var picked by remember(playlist.id) { mutableStateOf<Uri?>(null) }
    var removeCover by remember(playlist.id) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            picked = uri
            removeCover = false
            failed = false
        }
    }
    NickBarDialog(
        onDismissRequest = { if (!saving) dismiss() },
        title = { Text(ui(R.string.nb_editar_playlist)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it.take(100) }, label = { Text(ui(R.string.nb_nome)) },
                    singleLine = true, enabled = playlist.id != FAVORITES_ID && !saving)
                OutlinedTextField(description, { description = it.take(500) }, label = { Text(ui(R.string.nb_descricao)) },
                    minLines = 2, maxLines = 4, enabled = !saving)
                Row {
                    TextButton(enabled = !saving, onClick = { picker.launch("image/*") }) {
                        Text(if (picked != null) ui(R.string.nb_imagem_escolhida) else ui(R.string.nb_escolher_capa))
                    }
                    if (picked != null || (playlist.cover != null && !removeCover)) {
                        TextButton(enabled = !saving, onClick = { picked = null; removeCover = true }) {
                            Text(ui(R.string.nb_remover_capa))
                        }
                    }
                }
                if (failed) Text(ui(R.string.nb_nao_foi_possivel_ler_a_imagem_escolha_outra_capa))
            }
        },
        confirmButton = {
            TextButton(enabled = !saving && name.isNotBlank(), onClick = {
                saving = true
                failed = false
                val uri = picked
                scope.launch {
                    try {
                        val cover = if (uri != null) withContext(Dispatchers.IO) { PlaylistArtwork.save(context, uri) }
                        else playlist.cover.takeUnless { removeCover }
                        save(name, description, cover)
                        dismiss()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        saving = false
                    }
                }
            }) { Text(if (saving) ui(R.string.nb_salvando) else ui(R.string.nb_salvar)) }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = dismiss) { Text(ui(R.string.nb_cancelar)) } },
    )
}
