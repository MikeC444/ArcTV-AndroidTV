package com.mangotv.app.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.mangotv.app.ui.theme.MangoBackground
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal const val LIGHT_W = 64
internal const val LIGHT_H = 40
private const val PICTURE_W = 32
private const val PICTURE_H = 16

/** How far into the picture a side's light is taken from, and how much of the page's edge it is carried on to. */
private const val REACH = 5
private const val EDGE_SIDE = 7
private const val EDGE_FOOT = 11

/** The share of the whole picture's colour in all of it. */
private const val WHOLE_SHARE = 0.4f

/** The brightest a channel gets: white text on this grey has a contrast of 5 : 1. */
private const val TOP = 111f

/** The brightness (0 to 1) a picture is brought up to, and that of the darkest picture that still gets there. */
private const val LEVEL = 0.58f
private const val DARKEST = 0.15f
private const val RICHNESS = 0.55f

private const val FADE_MS = 1200

/**
 * How the light falls off down the page: [top] of it down to a fifth of the way, [bottom] of it at the foot of the page, and over the last [foot] share of the
 * height it goes out altogether.
 */
data class LightFall(val foot: Float = 0f, val top: Float = 1f, val bottom: Float = 1f) {
    /** The share of the light left at [y], 0 at the top to 1 at the bottom. */
    fun at(y: Float): Float {
        val out = if (foot <= 0f) 1f else ((1f - y) / foot).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
        return out * (top + (bottom - top) * ((y - 0.2f) / 0.8f).coerceIn(0f, 1f))
    }
}
private const val AHEAD_MS = 3000L

/** Red, green and blue of a small picture, 0 to 1, one after another. */
private class Colours(val width: Int, val height: Int) {
    val v = FloatArray(width * height * 3)
    fun at(x: Int, y: Int, c: Int) = v[(y * width + x) * 3 + c]
    fun set(x: Int, y: Int, c: Int, value: Float) { v[(y * width + x) * 3 + c] = value }
}

/** Every spot becomes the mean of those around it, [radius] each way. */
private fun Colours.softened(radius: Int): Colours {
    fun pass(from: Colours, dx: Int, dy: Int): Colours {
        val to = Colours(width, height)
        for (y in 0 until height) for (x in 0 until width) for (c in 0..2) {
            var sum = 0f
            var count = 0
            for (step in -radius..radius) {
                val sx = x + step * dx
                val sy = y + step * dy
                if (sx !in 0 until width || sy !in 0 until height) continue
                sum += from.at(sx, sy, c)
                count++
            }
            to.set(x, y, c, sum / count)
        }
        return to
    }
    return pass(pass(this, 1, 0), 0, 1)
}

/**
 * The light Home's featured card throws on the page around it, made from its picture (the web app's `lib/ambientLight.ts`): each side takes on the colours at
 * that side of the picture, like the lights at the back of a TV, mixed with the colour of the whole, as many pictures are black at the edges. The strength is
 * evened out: a dark picture still gives light, and a white one never so much that white text on it is hard to read.
 *
 * The result is [LIGHT_W] by [LIGHT_H] ARGB pixels without any detail, to be stretched over the page: a Fire TV Stick then only draws one small picture, and
 * nothing is ever blurred while it is on the screen. A poster counts whole; of a landscape picture only the part a card shows does.
 */
fun ambientLight(pixels: IntArray, width: Int, height: Int, fall: LightFall = LightFall(), glow: Color? = null): IntArray {
    // the part of the picture the card shows, brought down to a very small one: every spot is the mean of what it covers
    val shownHeight = if (height > width) height else minOf(height, width * PICTURE_H / PICTURE_W).coerceAtLeast(1)
    val top = (height - shownHeight) / 2
    val small = Colours(PICTURE_W, PICTURE_H)
    for (y in 0 until PICTURE_H) for (x in 0 until PICTURE_W) {
        val x0 = x * width / PICTURE_W
        val x1 = ((x + 1) * width / PICTURE_W).coerceIn(x0 + 1, maxOf(width, x0 + 1))
        val y0 = top + y * shownHeight / PICTURE_H
        val y1 = (top + (y + 1) * shownHeight / PICTURE_H).coerceAtLeast(y0 + 1)
        var r = 0L; var g = 0L; var b = 0L; var n = 0
        for (py in y0 until minOf(y1, height)) for (px in x0 until minOf(x1, width)) {
            val p = pixels[py * width + px]
            r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF; n++
        }
        if (n > 0) { small.set(x, y, 0, r / (255f * n)); small.set(x, y, 1, g / (255f * n)); small.set(x, y, 2, b / (255f * n)) }
    }
    val picture = small.softened(1)
    val whole = FloatArray(3) { c -> var s = 0f; for (y in 0 until PICTURE_H) for (x in 0 until PICTURE_W) s += picture.at(x, y, c); s / (PICTURE_W * PICTURE_H) }

    // the picture, with each of its sides carried on to that edge of the page
    var light = Colours(LIGHT_W, LIGHT_H)
    for (y in 0 until LIGHT_H) for (x in 0 until LIGHT_W) {
        val px = when {
            x < EDGE_SIDE -> (x + 0.5f) * REACH / EDGE_SIDE
            x >= LIGHT_W - EDGE_SIDE -> PICTURE_W - (LIGHT_W - x - 0.5f) * REACH / EDGE_SIDE
            else -> (x + 0.5f) * PICTURE_W / LIGHT_W
        }
        val sideways = x < EDGE_SIDE || x >= LIGHT_W - EDGE_SIDE
        val py = when {
            !sideways && y < EDGE_SIDE -> (y + 0.5f) * REACH / EDGE_SIDE
            !sideways && y >= LIGHT_H - EDGE_FOOT -> PICTURE_H - (LIGHT_H - y - 0.5f) * REACH / EDGE_FOOT
            else -> (y + 0.5f) * PICTURE_H / LIGHT_H
        }
        for (c in 0..2) {
            val own = picture.at(px.toInt().coerceIn(0, PICTURE_W - 1), py.toInt().coerceIn(0, PICTURE_H - 1), c)
            light.set(x, y, c, own * (1f - WHOLE_SHARE) + whole[c] * WHOLE_SHARE)
        }
    }
    repeat(3) { light = light.softened(5) }

    // evened out by how bright the picture is on the whole, then richer colours (multiplied by itself; white and grey stay what they are), then the limit
    val brightness = whole[0] * 0.3f + whole[1] * 0.59f + whole[2] * 0.11f
    val share = (maxOf(brightness, DARKEST) / LEVEL).coerceAtMost(1f)
    val page = intArrayOf((MangoBackground.toArgb() shr 16) and 0xFF, (MangoBackground.toArgb() shr 8) and 0xFF, MangoBackground.toArgb() and 0xFF)
    return IntArray(LIGHT_W * LIGHT_H) { i ->
        val x = i % LIGHT_W
        val y = i / LIGHT_W
        val left = fall.at((y + 0.5f) / (LIGHT_H - 0.5f)) // the rest is the page's own dark
        var argb = 0xFF
        for (c in 0..2) {
            val even = (light.at(x, y, c) / share).coerceAtMost(1f)
            val rich = even * (1f - RICHNESS) + even * even * RICHNESS
            val own = rich * TOP * left + page[c] * (1f - left)
            argb = (argb shl 8) or (if (glow == null) own else own + (glow.of(c) * 255f - own) * GLOW_LEFT * glowAt(x, y)).roundToInt().coerceIn(0, 255)
        }
        argb
    }
}

private fun Color.of(channel: Int) = if (channel == 0) red else if (channel == 1) green else blue

/** How much of a service's own light is left once its page has taken a picture's colours. */
private const val GLOW_LEFT = 0.25f

/** How strong a service's own light is at a spot of its page: around its logo at the top, and at the sides and the foot (the web app's `.svcpage__light`). */
internal fun glowAt(x: Int, y: Int): Float {
    val px = (x + 0.5f) / LIGHT_W
    val py = (y + 0.5f) / LIGHT_H
    fun away(cx: Float, cy: Float, rx: Float, ry: Float) = hypot((px - cx) / rx, (py - cy) / ry)
    val top = away(0.5f, -0.06f, 0.7f, 0.62f).let { if (it < 0.55f) 0.34f - 0.24f * it / 0.55f else 0.1f * (1f - (it - 0.55f) / 0.25f).coerceIn(0f, 1f) }
    var dark = 1f - top
    dark *= 1f - 0.32f * (1f - away(-0.04f, 0.58f, 0.46f, 0.78f)).coerceIn(0f, 1f)
    dark *= 1f - 0.28f * (1f - away(1.04f, 0.52f, 0.46f, 0.78f)).coerceIn(0f, 1f)
    dark *= 1f - 0.24f * (1f - away(0.5f, 1.08f, 0.8f, 0.46f)).coerceIn(0f, 1f)
    return 1f - dark
}

/** A service's page before a picture has lit it: the page's dark in the service's own colour, as small a picture as the other lights. */
internal fun serviceLight(glow: Color): IntArray = IntArray(LIGHT_W * LIGHT_H) { i ->
    lerp(MangoBackground, glow.copy(alpha = 1f), glowAt(i % LIGHT_W, i / LIGHT_W)).toArgb()
}

private fun lightPicture(pixels: IntArray): ImageBitmap = Bitmap.createBitmap(pixels, LIGHT_W, LIGHT_H, Bitmap.Config.ARGB_8888).asImageBitmap()

private val METAHUB_PICTURE = Regex("(/(?:background|poster)/)(?:medium|large)(/)", RegexOption.IGNORE_CASE)
private val TMDB_PICTURE = Regex("(/t/p/)(?:original|w\\d+)(/)", RegexOption.IGNORE_CASE)

/** The smallest copy there is of a picture that is only turned into light, where its address says which sizes there are (the opposite of [sharpBackdrop]). */
fun lightPictureUrl(url: String): String = url.replace(METAHUB_PICTURE, "$1small$2").replace(TMDB_PICTURE, "$1w300$2")

/** Made lights, by picture: about 10 KB each. */
private val lights = LruCache<String, ImageBitmap>(48)

/** The light of the picture at [url], made once, over what is left of a service's [glow]; null when the picture does not load. */
internal suspend fun loadAmbientLight(context: Context, url: String, fall: LightFall, glow: Color? = null): ImageBitmap? {
    val key = "$fall ${glow?.toArgb()} $url"
    lights.get(key)?.let { return it }
    val bitmap = smallPicture(context, lightPictureUrl(url)) ?: (if (lightPictureUrl(url) != url) smallPicture(context, url) else null) ?: return null
    return withContext(Dispatchers.Default) {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        lightPicture(ambientLight(pixels, bitmap.width, bitmap.height, fall, glow))
    }.also { lights.put(key, it) }
}

private suspend fun smallPicture(context: Context, url: String): Bitmap? = try {
    val request = ImageRequest.Builder(context).data(url).size(96, 54).allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED).build()
    ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}

private class Light(val picture: ImageBitmap?, from: Float = 0f) { val shown = Animatable(from) }

/** The light on a page, to be drawn wherever it is needed (see [rememberAmbientLight]). */
class AmbientLight internal constructor(first: ImageBitmap? = null) {
    // those underneath stay until the newest one covers them: taking a half-faded one's ground away would show as a flash
    private val showing = mutableStateListOf<Light>()

    init {
        if (first != null) showing.add(Light(first, 1f)) // there from the start
    }

    internal suspend fun turnTo(picture: ImageBitmap?, millis: Int) {
        if (picture == null && showing.isEmpty()) return
        if (picture != null && showing.lastOrNull()?.picture === picture) return
        val light = Light(picture)
        if (showing.size > 4) showing.removeAt(0)
        showing.add(light)
        light.shown.animateTo(1f, tween(millis, easing = FastOutSlowInEasing))
        while (showing.first() !== light) showing.removeAt(0)
    }

    /** Draws it as large as [whole], from this place's own top left corner. */
    fun DrawScope.draw(whole: Size, alpha: Float = 1f) {
        val size = IntSize(whole.width.roundToInt(), whole.height.roundToInt())
        for (light in showing) {
            if (light.picture == null) drawRect(MangoBackground, size = whole, alpha = light.shown.value * alpha)
            else drawImage(light.picture, dstSize = size, alpha = light.shown.value * alpha, filterQuality = FilterQuality.Low)
        }
    }
}

/**
 * The light of the picture at [url], fading from one title's to the next's in [fadeMillis]. The one of [next], whose turn comes after it, is made ahead. A title
 * whose picture does not load leaves the page its own dark. A service's page has a [glow] of its own: that is its light without a picture.
 */
@Composable
fun rememberAmbientLight(url: String?, next: String?, fall: LightFall, fadeMillis: Int = FADE_MS, glow: Color? = null): AmbientLight {
    val context = LocalContext.current
    val own = remember(glow) { glow?.let { lightPicture(serviceLight(it)) } }
    val light = remember { AmbientLight(own) }
    LaunchedEffect(url, own) { light.turnTo(url?.let { loadAmbientLight(context, it, fall, glow) } ?: own, fadeMillis) }
    LaunchedEffect(next) {
        if (next == null) return@LaunchedEffect
        delay(AHEAD_MS)
        loadAmbientLight(context, next, fall)
    }
    return light
}

/** Home's light: the one of the title on show, filling [modifier]'s place and gone over the last [foot] of its height. */
@Composable
fun AmbientLightLayer(url: String?, next: String?, foot: Float, modifier: Modifier = Modifier) {
    val light = rememberAmbientLight(url, next, remember(foot) { LightFall(foot) })
    Box(modifier.drawBehind { with(light) { draw(size) } })
}
