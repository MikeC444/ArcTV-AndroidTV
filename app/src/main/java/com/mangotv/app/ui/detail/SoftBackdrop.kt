package com.mangotv.app.ui.detail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.mangotv.app.ui.home.lightPictureUrl
import com.mangotv.app.ui.theme.MangoBackground
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SOFT_W = 240
private const val SOFT_H = 135
private const val RADIUS = 2

/** What is left of the picture under the page's dark. */
private const val LEFT = 0.17f

/**
 * [pixels] (ARGB) softened: each is the average of those around it, twice over, along the rows and then down the columns. The web app blurs its picture while it is
 * shown; here a small copy is softened once and then only stretched, which costs a Fire TV nothing.
 */
internal fun softened(pixels: IntArray, width: Int, height: Int, radius: Int = RADIUS): IntArray {
    fun pass(from: IntArray, count: Int, step: Int, lines: Int, lineStep: Int): IntArray {
        val out = IntArray(from.size)
        for (line in 0 until lines) for (i in 0 until count) {
            var r = 0
            var g = 0
            var b = 0
            for (d in -radius..radius) {
                val p = from[line * lineStep + (i + d).coerceIn(0, count - 1) * step]
                r += (p shr 16) and 0xFF
                g += (p shr 8) and 0xFF
                b += p and 0xFF
            }
            val n = 2 * radius + 1
            out[line * lineStep + i * step] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
        }
        return out
    }
    var now = pixels
    repeat(2) { now = pass(pass(now, width, 1, height, width), height, width, width, 1) }
    return now
}

/** Made ones, by picture: about 130 KB each. */
private val made = LruCache<String, ImageBitmap>(8)

private suspend fun small(context: Context, url: String): Bitmap? = try {
    val request = ImageRequest.Builder(context).data(url).size(SOFT_W, SOFT_H).allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED).build()
    ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}

private suspend fun load(context: Context, urls: List<String>): ImageBitmap? {
    for (url in urls) {
        val bitmap = small(context, lightPictureUrl(url)) ?: (if (lightPictureUrl(url) != url) small(context, url) else null) ?: continue
        return withContext(Dispatchers.Default) {
            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            Bitmap.createBitmap(softened(pixels, w, h), w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }
    return null
}

/** A title's picture, soft and dark, behind all of its page. */
internal class SoftBackdrop(first: ImageBitmap?) {
    private var picture by mutableStateOf(first)
    private val shown = Animatable(if (first != null) 1f else 0f)

    suspend fun show(new: ImageBitmap?) {
        if (new == null || new === picture) return
        shown.snapTo(0f)
        picture = new
        shown.animateTo(1f, tween(700))
    }

    /** Draws it (and the page's own dark under it) as large as [whole], from this place's own top left corner. */
    fun DrawScope.draw(whole: Size, alpha: Float = 1f) {
        drawRect(MangoBackground, size = whole, alpha = alpha)
        val image = picture ?: return
        // as "crop" would place it: filling all of it, from the middle
        val scale = maxOf(whole.width / image.width, whole.height / image.height)
        val w = whole.width / scale
        val h = whole.height / scale
        drawImage(
            image,
            srcOffset = IntOffset(((image.width - w) / 2).roundToInt(), ((image.height - h) / 2).roundToInt()),
            srcSize = IntSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1)),
            dstSize = IntSize(whole.width.roundToInt(), whole.height.roundToInt()),
            alpha = LEFT * shown.value * alpha,
            filterQuality = FilterQuality.Low
        )
    }
}

/** The first of [sources] that loads. */
@Composable
internal fun rememberSoftBackdrop(sources: List<String?>): SoftBackdrop {
    val context = LocalContext.current
    val urls = remember(sources) { sources.filterNotNull().filter { it.isNotBlank() }.distinct() }
    val key = urls.firstOrNull().orEmpty()
    val backdrop = remember { SoftBackdrop(made.get(key)) }
    LaunchedEffect(key) {
        val picture = made.get(key) ?: load(context, urls)?.also { made.put(key, it) }
        backdrop.show(picture)
    }
    return backdrop
}
