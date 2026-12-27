package com.mangotv.app.data.trailer

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.runtime.staticCompositionLocalOf
import java.io.ByteArrayInputStream
import org.json.JSONArray

/** Where the trailer page pretends to live. It is never fetched: the app answers this address itself with the page in its assets. */
private const val PAGE_URL = "https://web.arctv.org/tv-trailer"
private const val PAGE_ASSET = "trailer_player.html"

/** The player is let go this long after its last trailer: a web view is tens of megabytes, too much to keep on a Fire TV Stick for nothing. */
private const val IDLE_RELEASE_MS = 45_000L

/** A trailer that is carried to another page is stopped when no page has taken it by then. */
private const val CARRY_MS = 12_000L

/**
 * A place for a trailer. The player goes from one to the next without ever leaving the window: a web view that does takes itself for hidden and pauses its video,
 * and YouTube then lays its title and pause icon over it once more.
 */
class TrailerBox(context: Context) : FrameLayout(context) {
    /** Where the trailer goes when it has a window of its own; the box itself then stays empty. */
    internal var spot: TrailerSpot? = null

    init {
        isFocusable = false
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    internal fun take(view: View, size: LayoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) {
        val from = view.parent as? ViewGroup
        if (from === this) return
        if (from is TrailerBox && from.isAttachedToWindow && isAttachedToWindow && from.windowToken === windowToken) {
            from.detachViewFromParent(view)
            from.invalidate()
            attachViewToParent(view, -1, size)
            view.requestLayout()
            invalidate()
        } else {
            from?.removeView(view)
            addView(view, size)
        }
    }
}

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
class TrailerPlayer(private val context: Context, /** Trailers play in a window on top of the page, see [trailersNeedWindow]. */ val inWindow: Boolean = trailersNeedWindow) {

    private val main = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private var pageReady = false
    private var pending: String? = null
    private var token = 0
    private var listener: ((Event) -> Unit)? = null
    private val releaseWhenIdle = Runnable { release() }
    private var playsIn: TrailerBox? = null
    private var pane: TrailerPane? = null
    private var carried: String? = null
    private val dropCarried = Runnable { if (carried != null) quiet() }

    /** Where a trailer waits between two pages: under the pages, always there. Set by the navigation. */
    var wings: TrailerBox? = null

    /** LEFT: it was carried off to another page. */
    enum class Event { PLAYING, ENDED, FAILED, LEFT }

    /** Starts the first of [ids] that plays, in [holder], at [volume] percent or silently at 0. [onEvent] hears about this trailer only, never about an earlier one. With [goOn] one that was stopped goes on from there. False when it can't be tried now. */
    fun play(holder: TrailerBox, ids: List<String>, volume: Int, goOn: Boolean = false, onEvent: (Event) -> Unit): Boolean {
        if (ids.isEmpty()) return false
        if (broken) return false.also { explain("this device can't play them (its web view is missing or keeps stopping)") }
        if (memoryIsLow()) return false.also { explain("this device is short of memory") }
        main.removeCallbacks(releaseWhenIdle)
        main.removeCallbacks(dropCarried)
        carried = null
        val view = webView ?: create() ?: return false
        if (inWindow) pane?.show(false) else holder.take(view)
        view.onResume()
        playsIn = holder
        if (inWindow) holder.spot?.let { place(holder, it) }
        token++
        listener = onEvent
        run("arcPlay($token, ${JSONArray(ids.take(MAX_TRIES))}, $volume, $goOn)")
        return true
    }

    /**
     * The poster of [title] whose trailer plays, or is still starting, was pressed: its page is about to open. The trailer goes back to its start and waits, silent and
     * out of sight, for that page to play it ([carries]). The page then shows it from the start and sooner, as nothing has to be loaded again.
     */
    fun carry(title: String) {
        val view = webView ?: return
        if (!pageReady || playsIn == null) return
        val tell = listener
        if (inWindow) {
            (pane ?: return).show(false)
        } else {
            val spot = wings?.takeIf { it.isAttachedToWindow } ?: return
            if (view.parent !== playsIn) return
            // as large as it was: YouTube would turn the picture's quality down for a small one
            spot.take(view, FrameLayout.LayoutParams(view.width, view.height))
        }
        playsIn = null
        listener = null
        token++
        carried = title
        run("arcCarry()")
        main.removeCallbacks(dropCarried)
        main.postDelayed(dropCarried, CARRY_MS)
        tell?.invoke(Event.LEFT)
    }

    /** Whether the trailer of [title] is waiting for its page. */
    fun carries(title: String): Boolean = carried == title

    private fun isIn(holder: ViewGroup) = if (inWindow) playsIn === holder else webView?.parent === holder

    /** In a window: [holder]'s place on the screen is [spot] (now). The trailer's window is made when it is first known, and moves along. */
    fun place(holder: TrailerBox, spot: TrailerSpot) {
        holder.spot = spot
        val view = webView ?: return
        if (!inWindow || playsIn !== holder) return
        pane?.let { return it.move(spot) }
        if (!holder.isAttachedToWindow || spot.frame.isEmpty) return
        runCatching { TrailerPane(holder, view, spot) }.onSuccess { pane = it }.onFailure {
            explain("no window for it: ${it.message}")
            (view.parent as? ViewGroup)?.removeView(view)
            // (not from in here: the page is being laid out)
            val tell = listener
            main.post { if (tell === listener) tell?.invoke(Event.FAILED) }
        }
    }

    /** In a window: whether the trailer in [holder] can be seen. */
    fun show(holder: TrailerBox, on: Boolean) {
        if (inWindow && playsIn === holder) pane?.show(on)
    }

    /** What plays in [holder] went out of sight for a while: it is silent and hardly works until [back], which then shows it at once. */
    fun away(holder: TrailerBox) {
        if (!isIn(holder)) return
        show(holder, false)
        run("arcAway()", after = true)
    }

    fun back(holder: TrailerBox) {
        if (isIn(holder)) run("arcBack()", after = true)
    }

    /** Stops and silences what plays in [holder], and nothing when another place has the player by now. The player itself is kept for the next poster for a while. */
    fun stop(holder: TrailerBox) {
        if (if (inWindow) carried != null || (playsIn != null && playsIn !== holder) else webView?.parent.let { it != null && it !== holder }) return
        quiet()
    }

    private fun quiet() {
        listener = null
        playsIn = null
        carried = null
        token++
        pane?.show(false)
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
        main.removeCallbacks(dropCarried)
        listener = null
        playsIn = null
        carried = null
        token++
        pending = null
        pageReady = false
        pane?.remove()
        pane = null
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
            setBackgroundColor(if (inWindow) Color.TRANSPARENT else Color.BLACK)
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
            var page = context.assets.open(PAGE_ASSET).use { it.readBytes() }
            // (as it was where its picture was seen on a real Firestick)
            if (inWindow) page = page.decodeToString().replace("background: #000;", "background: transparent;").toByteArray()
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
