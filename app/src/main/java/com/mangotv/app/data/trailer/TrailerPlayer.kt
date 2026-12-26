package com.mangotv.app.data.trailer

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.staticCompositionLocalOf
import java.io.ByteArrayInputStream
import org.json.JSONArray

/** Where the trailer page pretends to live. It is never fetched: the app answers this address itself with the page in its assets. */
private const val PAGE_URL = "https://web.arctv.org/tv-trailer"
private const val PAGE_ASSET = "trailer_player.html"

/** The player is let go this long after its last trailer: a web view is tens of megabytes, too much to keep on a Fire TV Stick for nothing. */
private const val IDLE_RELEASE_MS = 45_000L

/** The app's one [TrailerPlayer], made and let go by the navigation. Null outside the app (tests, previews): a page then makes its own. */
val LocalTrailerPlayer = staticCompositionLocalOf<TrailerPlayer?> { null }

/**
 * Plays a title's trailer inside the focused poster on Home or in the picture on a film's page, in YouTube's own embedded player (assets/trailer_player.html). It is only a picture with sound:
 * nothing in it can take the remote's focus. One player serves the whole app ([LocalTrailerPlayer]), so there is never more than one trailer. It is made the first
 * time one is wanted, which takes a slow device many seconds; a page opened from another that had it finds it ready.
 *
 * An earlier attempt at this never got past YouTube's "video player configuration error" (error 152/153). That error means that the page the player is in does not
 * say which site it is, which a page loaded from a string or a file does not. This one is loaded from a normal https address (which the app itself answers, see
 * shouldInterceptRequest), so the player gets a referrer and an origin like on any web site. A trailer may start with sound by itself because the app, unlike a
 * web browser, may switch that rule off (mediaPlaybackRequiresUserGesture).
 *
 * Main thread only.
 */
class TrailerPlayer(private val context: Context) {

    private val main = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private var pageReady = false
    private var pending: String? = null
    private var token = 0
    private var listener: ((Event) -> Unit)? = null
    private val releaseWhenIdle = Runnable { release() }

    enum class Event { PLAYING, ENDED, FAILED }

    /** Starts the first of [ids] that plays, in [holder], at [volume] percent or silently at 0. [onEvent] hears about this trailer only, never about an earlier one. With [goOn] one that was stopped goes on from there. False when it can't be tried now. */
    fun play(holder: ViewGroup, ids: List<String>, volume: Int, goOn: Boolean = false, onEvent: (Event) -> Unit): Boolean {
        if (ids.isEmpty()) return false
        if (broken) return false.also { explain("this device can't play them (its web view is missing or keeps stopping)") }
        if (memoryIsLow()) return false.also { explain("this device is short of memory") }
        main.removeCallbacks(releaseWhenIdle)
        val view = webView ?: create() ?: return false
        (view.parent as? ViewGroup)?.takeIf { it !== holder }?.removeView(view)
        if (view.parent == null) holder.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        view.onResume()
        token++
        listener = onEvent
        run("arcPlay($token, ${JSONArray(ids.take(MAX_TRIES))}, $volume, $goOn)")
        return true
    }

    /** What plays in [holder] went out of sight for a while: it is silent and hardly works until [back], which then shows it at once. */
    fun away(holder: ViewGroup) {
        if (webView?.parent === holder) run("arcAway()", after = true)
    }

    fun back(holder: ViewGroup) {
        if (webView?.parent === holder) run("arcBack()", after = true)
    }

    /** Stops and silences what plays in [holder], and nothing when another place has the player by now. The player itself is kept for the next poster for a while. */
    fun stop(holder: ViewGroup) {
        if (webView?.parent.let { it != null && it !== holder }) return
        listener = null
        token++
        val view = webView ?: return
        run("arcStop()")
        main.removeCallbacks(releaseWhenIdle)
        main.postDelayed(releaseWhenIdle, IDLE_RELEASE_MS)
        if (!pageReady) pending = null
        view.clearFocus()
    }

    /** Lets the player and its memory go (nothing with trailers is in front any more, or the app went to the background). */
    fun release() {
        main.removeCallbacks(releaseWhenIdle)
        listener = null
        token++
        pending = null
        pageReady = false
        webView?.let { view ->
            webView = null
            (view.parent as? ViewGroup)?.removeView(view)
            runCatching { view.destroy() }
        }
    }

    /** Until the page is there only the last thing asked of it is kept, and what came [after] it. */
    private fun run(script: String, after: Boolean = false) {
        if (pageReady) webView?.evaluateJavascript(script, null) else pending = if (after) "${pending.orEmpty()};$script" else script
    }

    /** Why there is no trailer, for the log: on the screen one that does not play is just a picture that stays. */
    fun explain(reason: String) {
        Log.i(TAG, "No trailer: $reason")
    }

    private fun memoryIsLow(): Boolean {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        return ActivityManager.MemoryInfo().also(manager::getMemoryInfo).lowMemory
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create(): WebView? = try {
        WebView(context).apply {
            setBackgroundColor(Color.BLACK)
            isFocusable = false
            isFocusableInTouchMode = false
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            addJavascriptInterface(Bridge(), "ArcTrailer")
            webViewClient = PageClient()
            webChromeClient = object : WebChromeClient() {
                // Without this a web view draws a big grey play sign wherever a video has not started yet
                override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565)
            }
            loadUrl(PAGE_URL)
        }.also { webView = it }
    } catch (e: Throwable) {
        // No web view on this device, or it is being updated right now: Home simply keeps its pictures.
        Log.w(TAG, "No web view for trailers", e)
        broken = true
        null
    }

    private inner class Bridge {
        // Called by the page on a thread of the web view's own. Its words are only compared with the known ones, or written to the log.
        @JavascriptInterface
        fun post(message: String) {
            main.post {
                val (from, what) = message.split(":", limit = 2).takeIf { it.size == 2 } ?: return@post
                if (from != token.toString()) return@post
                if (what.startsWith("why ")) return@post explain(what.removePrefix("why ").take(120))
                when (what) {
                    "playing" -> listener?.invoke(Event.PLAYING)
                    "ended" -> listener?.invoke(Event.ENDED)
                    "failed" -> listener?.invoke(Event.FAILED)
                }
            }
        }
    }

    private inner class PageClient : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            if (request.url.toString() != PAGE_URL) return null
            val page = context.assets.open(PAGE_ASSET).use { it.readBytes() }
            return WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(page))
        }

        // Nothing in the player may open another page in it
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = request.isForMainFrame

        override fun onPageFinished(view: WebView, url: String?) {
            if (view !== webView || pageReady) return
            pageReady = true
            pending?.let { view.evaluateJavascript(it, null) }
            pending = null
        }

        // The web view's own process died (it is the first to go when a Fire TV runs out of memory). Without this answer Android would close the app with it.
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (view === webView) {
                val tell = listener
                release()
                deaths++
                explain("the web view stopped")
                if (deaths >= MAX_DEATHS) broken = true
                tell?.invoke(Event.FAILED)
            }
            return true
        }
    }

    private companion object {
        const val TAG = "TrailerPlayer"
        const val MAX_TRIES = 3
        const val MAX_DEATHS = 2

        // For the rest of this run of the app: it can't be done here, so it is not tried over and over
        var broken = false
        var deaths = 0
    }
}
