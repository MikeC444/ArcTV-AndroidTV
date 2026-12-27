package com.mangotv.app.debug

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream

private const val PAGE = "https://web.arctv.org/tv-trailer"
private const val FIRST_VIDEO = "https://web.arctv.org/first-video.mp4"
private const val VIDEO = "aqz-KE-bpKQ" // Big Buck Bunny: colourful from the start, and its makers let every site play it
private val WIDTH = 560.dp
private val HEIGHT = 315.dp
private const val ZOOM = 1.34f

/** The ways of showing the same trailer. Only one thing differs from [BARE] in each of those after it. */
internal enum class Way(val label: String) {
    AS_IN_THE_APP("as in the app now"),
    BARE("bare: square, nothing behind or around it"),
    CROPPED("bare, but larger than its frame"),
    ROUNDED("bare, but with round corners"),
    SEE_THROUGH("bare, on a see-through page"),
    OWN_WINDOW("in a window of its own"),
    SECOND_VIDEO("bare, after another small video"),
    HARDWARE_LAYER("bare, kept as a picture by the graphics chip"),
    YOUTUBE_ALONE("YouTube's page by itself, not inside ours")
}

/**
 * Test versions only (this folder is in no release): the same trailer shown in several ways, to find out on a real Fire TV which of them have a picture. Amazon's
 * web view plays the sound of our trailers and leaves their picture grey, and that can be seen nowhere but on the device.
 */
class TrailerTestActivity : ComponentActivity() {
    internal var at by mutableIntStateOf(0)
    internal var said by mutableStateOf("starting")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val way = Way.entries[at]
            Box(Modifier.fillMaxSize().background(Color(0xFF14305A))) {
                Column(Modifier.align(Alignment.TopCenter).padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${way.ordinal + 1} of ${Way.entries.size}", color = Color.White, fontSize = 34.sp)
                    Text(way.label, color = Color.White, fontSize = 18.sp)
                }
                Box(Modifier.align(Alignment.Center).padding(top = 36.dp).size(WIDTH, HEIGHT)) { key(way) { Shown(way) } }
                Text("YouTube says: $said      Left / Right: another way      ${device()}", color = Color.White, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp))
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val step = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1
            KeyEvent.KEYCODE_DPAD_LEFT -> -1
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            said = "starting"
            at = (at + step).mod(Way.entries.size)
        }
        return true
    }

    /** Leaving stops the sound as well. */
    override fun onStop() {
        super.onStop()
        finish()
    }

    @Composable
    private fun Shown(way: Way) = when (way) {
        // the same layers as an open poster on Home
        Way.AS_IN_THE_APP -> Box(Modifier.fillMaxSize().graphicsLayer { shape = RoundedCornerShape(10.dp); clip = true }.clip(RoundedCornerShape(10.dp)).background(Color(0xFF1C1C20))) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f }.background(Color(0xFF1C1C20))) {
                Trailer(way, Modifier.align(Alignment.Center).requiredSize(WIDTH * ZOOM, HEIGHT * ZOOM))
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0f }.background(Color.Black))
            }
        }
        Way.CROPPED -> Box(Modifier.fillMaxSize().clipToBounds()) { Trailer(way, Modifier.align(Alignment.Center).requiredSize(WIDTH * ZOOM, HEIGHT * ZOOM)) }
        Way.ROUNDED -> Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp))) { Trailer(way, Modifier.fillMaxSize()) }
        Way.OWN_WINDOW -> InWindow(way)
        else -> Trailer(way, Modifier.fillMaxSize())
    }

    @Composable
    private fun Trailer(way: Way, modifier: Modifier) {
        AndroidView(factory = { web(it, way) }, onRelease = { it.destroy() }, modifier = modifier)
    }

    /** A window that lies on top of the page's: nothing of the page is around, behind or on it. */
    @Composable
    private fun InWindow(way: Way) {
        val density = LocalDensity.current
        DisposableEffect(Unit) {
            val view = web(this@TrailerTestActivity, way)
            val size = with(density) { WindowManager.LayoutParams(WIDTH.roundToPx(), HEIGHT.roundToPx()) }.apply {
                type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                format = PixelFormat.TRANSLUCENT
                gravity = Gravity.CENTER
                y = with(density) { 18.dp.roundToPx() }
                token = window.decorView.windowToken
            }
            var added = false
            // (a way that is the first one is there before the page's own window has its token)
            window.decorView.post { if (!isFinishing) runCatching { windowManager.addView(view, size.apply { token = window.decorView.windowToken }) }.onSuccess { added = true }.onFailure { tell(way, "no window: ${it.message}") } }
            onDispose {
                if (added) runCatching { windowManager.removeViewImmediate(view) }
                view.destroy()
            }
        }
    }

    private fun tell(way: Way, what: String) {
        Log.i("TrailerTest", "${way.ordinal + 1} ${way.name}: $what")
        if (Way.entries[at] == way) said = what
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun web(context: Context, way: Way): WebView = WebView(context).apply {
        setBackgroundColor(if (way == Way.SEE_THROUGH || way == Way.OWN_WINDOW) AndroidColor.TRANSPARENT else AndroidColor.BLACK)
        isFocusable = false
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        if (way == Way.HARDWARE_LAYER) setLayerType(View.LAYER_TYPE_HARDWARE, null)
        val main = Handler(Looper.getMainLooper())
        if (way != Way.YOUTUBE_ALONE) addJavascriptInterface(object {
            @JavascriptInterface
            fun post(message: String) {
                main.post { tell(way, message.substringAfter(':').take(80)) }
            }
        }, "ArcTrailer")
        webChromeClient = object : WebChromeClient() {
            override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565)
        }
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? = when (request.url.toString()) {
                PAGE -> WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(testPage(context.assets.open("trailer_player.html").use { it.readBytes() }.decodeToString(), way).toByteArray()))
                FIRST_VIDEO -> WebResourceResponse("video/mp4", null, context.assets.open("first_video.mp4"))
                else -> null
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = request.isForMainFrame

            override fun onPageFinished(view: WebView, url: String?) {
                if (way == Way.YOUTUBE_ALONE) tell(way, "its page is there") else view.evaluateJavascript("arcPlay(1, ['$VIDEO'], 60, false)", null)
            }
        }
        // YouTube only plays for a page that says which site it is
        if (way == Way.YOUTUBE_ALONE) loadUrl("https://www.youtube.com/embed/$VIDEO?autoplay=1&controls=0&playsinline=1&rel=0", mapOf("Referer" to "https://web.arctv.org/")) else loadUrl(PAGE)
    }

    private fun device(): String {
        val web = if (Build.VERSION.SDK_INT >= 26) runCatching { WebView.getCurrentWebViewPackage() }.getOrNull()?.let { "${it.packageName} ${it.versionName}" } else null
        return "${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${web ?: "web view unknown"}"
    }
}

/** The app's own trailer page, changed where a way needs it. */
internal fun testPage(page: String, way: Way): String = when (way) {
    Way.SEE_THROUGH, Way.OWN_WINDOW -> page.replace("background: #000;", "background: transparent;")
    // Fire TVs were seen to give the first video of a page another layer than those after it
    Way.SECOND_VIDEO -> page.replace("<div id=\"player\"></div>", "<video src=\"$FIRST_VIDEO\" autoplay muted loop playsinline style=\"position:absolute;left:0;top:0;width:32px;height:18px\"></video>\n<div id=\"player\"></div>")
    else -> page
}
