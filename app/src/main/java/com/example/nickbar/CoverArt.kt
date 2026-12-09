package com.example.nickbar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Collections

/**
 * Procura a capa de uma música nesta ordem:
 *  1. imagem embutida nas tags do arquivo (FLAC, MP3, M4A...);
 *  2. imagem solta na pasta da música (cover.jpg, folder.png, front.jpg...);
 *  3. miniatura que o próprio Android guardou.
 */
object CoverLoader {
    // cache pequeno (8 MB) por causa da pouca RAM do aparelho
    private val cache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val missing: MutableSet<String> = Collections.synchronizedSet(HashSet())

    // decodifica uma capa por vez, pra não estourar a memória com várias imagens grandes
    private val decodeLock = Any()

    private val preferredNames = listOf("cover", "folder", "front", "albumart", "album", "art", "artwork", "capa")
    private val imageExt = setOf("jpg", "jpeg", "png", "webp")

    private val revisions = mutableStateMapOf<Uri, Int>()
    fun revision(uri: Uri?): Int = if (uri == null) 0 else revisions[uri] ?: 0

    fun invalidate(uri: Uri) {
        val prefix = "$uri:"
        cache.snapshot().keys.filter { it.startsWith(prefix) }.forEach { cache.remove(it) }
        synchronized(missing) { missing.removeAll { it.startsWith(prefix) } }
        revisions[uri] = revision(uri) + 1
    }

    fun clearMissing() = missing.clear()

    fun load(context: Context, track: Track, px: Int, revision: Int): Bitmap? {
        val key = "${track.uri}:$px:$revision"
        cache.get(key)?.let { return it }
        if (key in missing) return null

        val bmp = loadUri(context, track.uri, px)
        if (bmp != null) cache.put(key, bmp) else missing.add(key)
        return bmp
    }

    /** Capa direto pela URI do arquivo de áudio. */
    fun loadUri(context: Context, uri: Uri, px: Int): Bitmap? = synchronized(decodeLock) {
        embedded(context, uri, px)
            ?: folderArt(context, uri, px)
            ?: try {
                context.contentResolver.loadThumbnail(uri, Size(px, px), null)
            } catch (e: Exception) {
                null
            }
    }

    private fun embedded(context: Context, uri: Uri, px: Int): Bitmap? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            val data = r.embeddedPicture ?: return null
            decodeBytes(data, px)
        } catch (e: Exception) {
            null
        } finally {
            r.release()
        }
    }

    private fun folderArt(context: Context, uri: Uri, px: Int): Bitmap? {
        val path = pathOf(context, uri) ?: return null
        val dir = File(path).parentFile ?: return null
        val key = "dir:${dir.path}:$px"
        cache.get(key)?.let { return it }

        val all = dir.listFiles() ?: return null   // null = sem permissão de imagens
        val images = all.filter { it.isFile && it.extension.lowercase() in imageExt }
        val pick = preferredNames.firstNotNullOfOrNull { name ->
            images.firstOrNull { it.nameWithoutExtension.lowercase().startsWith(name) }
        } ?: return null

        val bmp = decodeFile(pick.path, px) ?: return null
        cache.put(key, bmp)
        return bmp
    }

    private fun pathOf(context: Context, uri: Uri): String? = try {
        context.contentResolver
            .query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (e: Exception) {
        null
    }

    private fun sampleFor(width: Int, px: Int): Int {
        var s = 1
        while (width > 0 && width / (s * 2) >= px) s *= 2
        return s
    }

    private fun decodeBytes(data: ByteArray, px: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleFor(bounds.outWidth, px) }
        return BitmapFactory.decodeByteArray(data, 0, data.size, opts)
    }

    private fun decodeFile(path: String, px: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleFor(bounds.outWidth, px) }
        return BitmapFactory.decodeFile(path, opts)
    }
}

/** Capa do álbum; usa o ícone do NickBar como reserva. */
@Composable
fun Cover(
    track: Track?,
    sizeDp: Dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
) {
    val ctx = LocalContext.current
    val px = with(LocalDensity.current) { sizeDp.roundToPx() }.coerceIn(64, 720)
    val revision = CoverLoader.revision(track?.uri)
    val bmp by produceState<ImageBitmap?>(null, track?.uri, px, revision) {
        value = null
        if (track != null) {
            value = withContext(Dispatchers.IO) { CoverLoader.load(ctx, track, px, revision) }?.asImageBitmap()
        }
    }
    Box(
        modifier
            .size(sizeDp)
            .clip(RoundedCornerShape(cornerRadius))
            .background(PanelHi),
        contentAlignment = Alignment.Center,
    ) {
        val b = bmp
        if (b != null) {
            Image(
                bitmap = b,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(sizeDp * 0.62f),
            )
        }
    }
}
