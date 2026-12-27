package com.mangotv.app.debug

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Outline
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import kotlinx.coroutines.delay

private const val PAGE = "https://web.arctv.org/tv-trailer"
private const val VIDEO = "aqz-KE-bpKQ" // Big Buck Bunny: colourful from the start, and its makers let every site play it
private val WIDTH = 560.dp
private val HEIGHT = 315.dp
private const val ZOOM = 1.34f

/** The ways of showing the same trailer. On the owner's Firestick one inside the page has sound and no picture, and one in a window of its own has both. */
internal enum class Way(val label: String) {
    FULL_WINDOW("a window as large as the screen"),
    WINDOW("a window as large as the frame"),
    CROPPED("a window, the trailer larger than it"),
    UNSEEN_FIRST("a window, see-through until it plays"),
    UNDER_A_PICTURE("a window, under an orange one until it plays"),
    WRITING_ON_TOP("a window, with writing on top"),
    MOVING("a window that moves"),
    ROUND("a window with round corners"),
    IN_THE_PAGE("no window, as large as the frame"),
    IN_THE_PAGE_FULL("no window, as large as the screen")
}

/**
 * Test versions only (this folder is in no release): the same trailer shown in several ways, to find out on a real Fire TV which of them have a picture. Amazon's
 * web view plays the sound of our trailers and leaves their picture grey, and that can be seen nowhere but on the device.
 */
class TrailerTestActivity : ComponentActivity() {
    internal var at by mutableIntStateOf(0)
    internal var said by mutableStateOf("starting")
    private var state by mutableStateOf("")

    /** Called once when the trailer of the way on the screen is to be seen. */
    private var onPlays: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val way = Way.entries[at]
            Box(Modifier.fillMaxSize().background(Color(0xFF14305A))) {
                if (way == Way.IN_THE_PAGE_FULL) key(way) { InPage(way) }
                Column(Modifier.align(Alignment.TopCenter).padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${way.ordinal + 1} of ${Way.entries.size}", color = Color.White, fontSize = 34.sp)
                    Text(way.label, color = Color.White, fontSize = 18.sp)
                }
                Box(Modifier.align(Alignment.Center).padding(top = 36.dp).size(WIDTH, HEIGHT)) {
                    key(way) { if (way == Way.IN_THE_PAGE) InPage(way) else if (way != Way.IN_THE_PAGE_FULL) InWindow(way) }
                }
                Text("$said, $state      Left / Right: another way      ${device()}", color = Color.White, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp))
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
            state = ""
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
    private fun InPage(way: Way) {
        var view by remember { mutableStateOf<WebView?>(null) }
        AndroidView(factory = { web(it, way).also { made -> view = made } }, onRelease = { it.destroy() }, modifier = Modifier.fillMaxSize())
        Watch(view)
    }

    /** What YouTube's player itself says, once a second. */
    @Composable
    private fun Watch(view: WebView?) {
        LaunchedEffect(view) {
            while (view != null) {
                delay(1000)
                view.evaluateJavascript("(function(){try{return ({'-1':'not started',0:'over',1:'playing',2:'paused',3:'loading',5:'ready'})[player.getPlayerState()]+' at '+Math.round(player.getCurrentTime())+' s'}catch(e){return 'no player yet'}})()") {
                    if (it != null) state = it.trim('"')
                }
            }
        }
    }

    /** Windows that lie on top of the page's, where this box is: nothing of the page is around, behind or on them. */
    @Composable
    private fun InWindow(way: Way) {
        val density = LocalDensity.current
        var view by remember { mutableStateOf<WebView?>(null) }
        var place by remember { mutableStateOf<IntRect?>(null) }
        Box(Modifier.fillMaxSize().onGloballyPositioned { place = it.boundsInWindow().roundToIntRect() })
        Watch(view)
        val frame = place ?: return
        DisposableEffect(frame) {
            val web = web(this@TrailerTestActivity, way)
            val holder = FrameLayout(this@TrailerTestActivity)
            val zoom = if (way == Way.CROPPED) ZOOM else 1f
            holder.addView(web, if (way == Way.CROPPED) FrameLayout.LayoutParams((frame.width * zoom).toInt(), (frame.height * zoom).toInt(), Gravity.CENTER).apply {
                // (centred, a child larger than its parent hangs over evenly on every side)
                gravity = Gravity.TOP or Gravity.START
                leftMargin = (frame.width * (1 - zoom) / 2).toInt()
                topMargin = (frame.height * (1 - zoom) / 2).toInt()
            } else FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            if (way == Way.ROUND) {
                val corner = with(density) { 16.dp.toPx() }
                holder.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, corner)
                }
                holder.clipToOutline = true
            }
            val where = params(if (way == Way.FULL_WINDOW) IntRect(0, 0, window.decorView.width, window.decorView.height) else frame)
            if (way == Way.UNSEEN_FIRST) where.alpha = 0f
            val windows = mutableListOf<View>()
            fun put(what: View, at: WindowManager.LayoutParams) = runCatching { windowManager.addView(what, at) }.onSuccess { windows += what }.onFailure { tell(way, "no window: ${it.message}") }
            fun take(what: View) = runCatching { windowManager.removeViewImmediate(what) }.also { windows -= what }
            put(holder, where)
            val writing = TextView(this@TrailerTestActivity).apply {
                text = if (way == Way.UNDER_A_PICTURE) "The trailer is under this" else "WRITING"
                textSize = 28f
                setTextColor(AndroidColor.WHITE)
                gravity = if (way == Way.UNDER_A_PICTURE) Gravity.CENTER else Gravity.BOTTOM or Gravity.START
                if (way == Way.UNDER_A_PICTURE) setBackgroundColor(AndroidColor.rgb(200, 90, 0))
            }
            if (way == Way.UNDER_A_PICTURE || way == Way.WRITING_ON_TOP) put(writing, params(frame))
            onPlays = {
                if (way == Way.UNSEEN_FIRST && holder in windows) windowManager.updateViewLayout(holder, where.apply { alpha = 1f })
                if (way == Way.UNDER_A_PICTURE) take(writing)
            }
            val slide = if (way == Way.MOVING) ValueAnimator.ofInt(0, with(density) { 120.dp.roundToPx() }).apply {
                duration = 2500
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener { if (holder in windows) windowManager.updateViewLayout(holder, where.apply { x = frame.left + it.animatedValue as Int }) }
                start()
            } else null
            view = web
            onDispose {
                slide?.cancel()
                onPlays = null
                windows.toList().forEach { take(it) }
                view = null
                web.destroy()
            }
        }
    }

    private fun params(at: IntRect) = WindowManager.LayoutParams(
        at.width, at.height, WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = at.left
        y = at.top
        token = window.decorView.windowToken
    }

    private fun tell(way: Way, what: String) {
        Log.i("TrailerTest", "${way.ordinal + 1} ${way.name}: $what")
        if (Way.entries[at] != way) return
        said = what
        if (what == "playing") onPlays?.invoke()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun web(context: Context, way: Way): WebView = WebView(context).apply {
        setBackgroundColor(if (seeThrough(way)) AndroidColor.TRANSPARENT else AndroidColor.BLACK)
        isFocusable = false
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        val main = Handler(Looper.getMainLooper())
        addJavascriptInterface(object {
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
                else -> null
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = request.isForMainFrame

            override fun onPageFinished(view: WebView, url: String?) {
                view.evaluateJavascript("arcPlay(1, ['$VIDEO'], 60, false)", null)
            }
        }
        loadUrl(PAGE)
    }

    private fun device(): String {
        val web = if (Build.VERSION.SDK_INT >= 26) runCatching { WebView.getCurrentWebViewPackage() }.getOrNull()?.let { "${it.packageName} ${it.versionName}" } else null
        return "${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${web ?: "web view unknown"}"
    }
}

/** As it was in the window that had a picture; the ones in the page are as they are in the app. */
private fun seeThrough(way: Way) = way != Way.IN_THE_PAGE && way != Way.IN_THE_PAGE_FULL

/** The app's own trailer page, changed where a way needs it. */
internal fun testPage(page: String, way: Way): String = if (seeThrough(way)) page.replace("background: #000;", "background: transparent;") else page
