package com.mangotv.app.data.trailer

import android.graphics.Outline
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.ui.unit.IntRect

/**
 * Amazon's web view plays the sound of a video that is inside the app's page and never draws its picture; in a window of its own it has both. Tried on a real
 * Firestick in December 2026 (see TrailerTestActivity in the test versions): bare, cropped, rounded, see-through, as large as the screen, none had a picture in the
 * page, and all of them had in a window. Other devices keep the trailer in the page.
 */
val trailersNeedWindow: Boolean get() = Build.MANUFACTURER.equals("Amazon", ignoreCase = true)

/** Where a trailer goes on the screen: [frame] is what can be seen of its place, [trailer] the whole of it, which is larger and hangs over. */
data class TrailerSpot(val frame: IntRect, val trailer: IntRect, val corner: Float)

/**
 * The window a trailer plays in where [trailersNeedWindow]. It lies on top of the page, so whatever belongs on the trailer has to be in a window as well, and it is
 * see-through until [show] says otherwise. It never takes the remote's focus.
 */
internal class TrailerPane(anchor: View, private val web: WebView, spot: TrailerSpot) {
    private val windows = anchor.context.getSystemService(WindowManager::class.java)
    private var spot = spot
    private var seen = false

    private val holder = FrameLayout(anchor.context).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, this@TrailerPane.spot.corner)
        }
    }

    private val params = WindowManager.LayoutParams(
        spot.frame.width, spot.frame.height, WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = spot.frame.left
        y = spot.frame.top
        alpha = 0f
        token = anchor.windowToken
        if (Build.VERSION.SDK_INT >= 31) setCanPlayMoveAnimation(false) // it goes with the page
    }

    init {
        holder.addView(web, inside(spot))
        windows.addView(holder, params)
    }

    private fun inside(spot: TrailerSpot) = FrameLayout.LayoutParams(spot.trailer.width, spot.trailer.height).apply {
        gravity = Gravity.TOP or Gravity.START
        leftMargin = spot.trailer.left - spot.frame.left
        topMargin = spot.trailer.top - spot.frame.top
    }

    fun show(on: Boolean) {
        if (seen == on) return
        seen = on
        update()
    }

    fun move(to: TrailerSpot) {
        if (to == spot) return
        spot = to
        // scrolled away: it stays where it was, unseen
        if (to.frame.isEmpty) return update()
        web.layoutParams = inside(to)
        params.x = to.frame.left
        params.y = to.frame.top
        params.width = to.frame.width
        params.height = to.frame.height
        holder.invalidateOutline()
        update()
    }

    private fun update() {
        params.alpha = if (seen && !spot.frame.isEmpty) 1f else 0f
        runCatching { windows.updateViewLayout(holder, params) } // (the page's window may be gone already)
    }

    fun remove() {
        runCatching { windows.removeViewImmediate(holder) }
        holder.removeView(web)
    }
}
