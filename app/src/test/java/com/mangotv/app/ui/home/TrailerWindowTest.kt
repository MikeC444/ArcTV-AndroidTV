package com.mangotv.app.ui.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.HomeSection
import com.mangotv.app.data.model.RowStyle
import com.mangotv.app.data.model.WatchProgress
import com.mangotv.app.data.trailer.TrailerPlayer
import com.mangotv.app.ui.RemotePage
import com.mangotv.app.ui.components.CardActionsMenuState
import com.mangotv.app.ui.components.CardPlace
import com.mangotv.app.ui.components.LocalCardActionsMenu
import com.mangotv.app.ui.detail.ReleaseDateState
import com.mangotv.app.ui.detail.TitlePage
import com.mangotv.app.ui.theme.MangoBackground
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.ShadowWindowManagerImpl

/** Trailers on Amazon's devices, which play in a window on top of the page. What is asked of the player is the same as in the page, and tested there. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class TrailerWindowTest : RemotePage() {
    private val player by lazy { TrailerPlayer(rule.activity, inWindow = true) }
    private val trailers by lazy { HomeTrailers(player, autoplay = true, volume = 60) { null } }
    private val menu = CardActionsMenuState()
    private fun film(id: String, name: String) = Content(id, ContentType.MOVIE, name, "About $name.", null, null, year = 2014, providerId = "addon", trailerIds = listOf("trailer-$id"))
    private val films = List(8) { film("tt$it", "Film $it") }
    private var onPage by mutableStateOf(true)

    private fun find(view: View): WebView? = view as? WebView ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }

    /** What is on top of the page, the lowest first. */
    private fun windows() = (Shadow.extract<Any>(rule.activity.windowManager) as ShadowWindowManagerImpl).views.filter { it !== rule.activity.window.decorView }
    private fun View.at() = layoutParams as WindowManager.LayoutParams
    private fun pane() = windows().firstOrNull { find(it) != null }
    private fun onTop() = windows().filter { find(it) == null }
    private fun seen() = pane()?.at()?.alpha == 1f

    private lateinit var web: WebView
    private fun asked() = shadowOf(web).lastEvaluatedJavascript.orEmpty()
    private fun ready() {
        web = find(pane()!!)!!
        rule.runOnUiThread { shadowOf(web).webViewClient.onPageFinished(web, "https://web.arctv.org/tv-trailer") }
    }
    private fun says(what: String, settle: Long = 900) {
        val token = Regex("\\((\\d+)").find(asked())!!.groupValues[1]
        val bridge = shadowOf(web).getJavascriptInterface("ArcTrailer")
        bridge.javaClass.getMethod("post", String::class.java).apply { isAccessible = true }.invoke(bridge, "$token:$what")
        shadowOf(Looper.getMainLooper()).idle()
        settle(settle)
    }
    private fun remote(key: Key, times: Int = 1) = repeat(times) {
        rule.onAllNodes(isRoot()).onFirst().performKeyInput { pressKey(key) }
        settle()
        settle(300)
    }
    /** Where it is on the screen, two pixels to a dp. */
    private fun rect(it: WindowManager.LayoutParams) = listOf(it.x, it.y, it.x + it.width, it.y + it.height)

    /** All windows as the screen would show them, with blue and orange for the trailer. */
    private fun picture(name: String) {
        val base = System.getProperty("screenshot.out") ?: return
        val all = super.picture()
        val canvas = Canvas(all)
        for (view in windows()) {
            val at = view.at()
            if (at.alpha == 0f) continue
            canvas.save()
            canvas.translate(at.x.toFloat(), at.y.toFloat())
            if (find(view) != null) canvas.drawRoundRect(0f, 0f, at.width.toFloat(), at.height.toFloat(), 14f, 14f, Paint().apply { shader = LinearGradient(0f, 0f, at.width.toFloat(), at.height.toFloat(), 0xFF2F80ED.toInt(), 0xFFF2994A.toInt(), Shader.TileMode.CLAMP) })
            else rule.runOnUiThread { view.draw(canvas) }
            canvas.restore()
        }
        File("${base.removeSuffix(".png")}-$name.png").outputStream().use { all.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun row(watching: Boolean = false) = show {
        CompositionLocalProvider(LocalCardActionsMenu provides menu) {
            Box(Modifier.fillMaxSize().background(MangoBackground).padding(top = 90.dp)) {
                if (onPage) HomePanelRow(
                    HomeSection("row", "Popular", if (watching) films.map { it.copy(watchProgress = WatchProgress(40, 100), watched = true) } else films, if (watching) RowStyle.CONTINUE_WATCHING else RowStyle.STANDARD),
                    HomeSizes(960.dp, 540.dp), trailers, onItemClick = {}
                )
            }
        }
    }.also {
        remote(Key.DirectionDown)
        settle(4000)
        settle(1500)
    }

    @Test
    fun `an open poster's trailer is exactly inside its white line, under its writing, and seen only while it plays`() {
        row(watching = true)
        assertNotNull(pane())
        assertTrue("nothing of it before it plays", !seen() && onTop().isEmpty())
        ready()
        assertTrue(asked(), asked().startsWith("arcPlay") && "trailer-tt0" in asked())
        says("playing", settle = 60)
        assertEquals("first its picture comes on top", 1, onTop().size)
        assertTrue("and then it, under that", !seen())
        settle(200)
        assertTrue(seen())
        picture("home-fading")
        settle(1500)
        assertEquals("what is written on it stays on top", 1, onTop().size)
        assertTrue("the one with the writing is the upper one", windows().indexOf(onTop().single()) > windows().indexOf(pane()))
        val sizes = HomeSizes(960.dp, 540.dp)
        val poster = onTop().single().at()
        val at = pane()!!.at()
        assertEquals("3 dp in on every side", listOf(poster.x + 6, poster.y + 6), listOf(at.x, at.y))
        assertEquals((sizes.openWidth.value * 2 - 12).toDouble(), at.width.toDouble(), 2.0)
        assertEquals((sizes.panelHeight.value * 2 - 12).toDouble(), at.height.toDouble(), 2.0)
        val inside = web.layoutParams as ViewGroup.MarginLayoutParams
        assertEquals("the bars of a wide film hang over as much above as below", (at.height - inside.height) / 2.0, inside.topMargin.toDouble(), 2.0)
        assertEquals((at.width - inside.width) / 2.0, inside.leftMargin.toDouble(), 2.0)
        assertTrue(at.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0 && poster.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        picture("home")

        // the page draws the menu of a poster: nothing may lie on it
        change { menu.open(films[0], CardPlace(10.dp, 100.dp)) }
        assertTrue(!seen() && onTop().isEmpty())
        change { menu.dismiss() }
        settle(1500)
        assertTrue(seen() && onTop().size == 1)

        remote(Key.DirectionRight)
        assertTrue("the next poster: it is gone at once", !seen() && onTop().isEmpty())
        settle(4000)
        settle(1500)
        assertSame("the same player", web, find(pane()!!))
        assertTrue(asked(), "trailer-tt1" in asked())
        says("playing")
        settle(1500)
        assertTrue(seen())
        says("ended")
        assertTrue("the poster has its picture again", !seen() && onTop().isEmpty())
        change { onPage = false }
        change { player.release() }
        assertNull("no window is left behind", pane())
        assertTrue(windows().isEmpty())
    }

    @Test
    fun `a trailer that comes along to a film's page is unseen on the way`() {
        row()
        ready()
        says("playing")
        settle(1000)
        assertTrue(seen())
        change { player.carry("tt0") }
        assertEquals("arcCarry()", asked())
        assertTrue(!seen() && onTop().isEmpty() && player.carries("tt0"))
        change { onPage = false }
        assertTrue("the poster that goes does not stop it", asked() == "arcCarry()" && player.carries("tt0"))
        assertSame(web, find(pane()!!))
        change { player.release() }
    }

    @Test
    fun `on a film's page it is where the picture is, never on the bar, and gone when the page scrolls on`() {
        show {
            CompositionLocalProvider(LocalCardActionsMenu provides menu) {
                if (onPage) TitlePage(
                    content = film("tt0", "A Film"), similar = films.drop(1), onNavigate = {}, isInMyList = false, onToggleMyList = {}, onToggleWatched = {}, feedback = null, hasPlus = true, plusAskEligible = false,
                    onFeedback = {}, resumeEntry = null, episodeStatuses = emptyMap(), onSetEpisodeWatched = { _, _ -> }, onSetSeasonWatched = { _, _ -> }, lastStreamIdFor = { _, _ -> null }, onTrailer = {}, trailerReady = true,
                    releaseDateState = ReleaseDateState.Loading, trailers = trailers
                )
            }
        }
        settle(1500)
        ready()
        assertTrue(asked(), asked().startsWith("arcPlay"))
        says("playing")
        picture("film-fading")
        settle(1500)
        assertTrue(seen())
        assertTrue("nothing is written on it here", onTop().isEmpty())
        focusIsOnPlay()
        val rest = pane()!!.at().let(::rect)
        assertTrue("under the bar: $rest", rest[1] >= 134 && rest[0] > 600 && rest[2] <= 1920)
        picture("film")
        remote(Key.DirectionRight)
        assertTrue("the first line under it leaves it where it is", seen() && pane()!!.at().let(::rect) == rest)
        // the first line is at rest: the next one moves the page, and a window that is moved with it would make that stutter
        var changes = 0
        var before = seen() to pane()!!.at().let(::rect)
        fun watch(frames: Int) = repeat(frames) {
            settle(16)
            val now = seen() to pane()!!.at().let(::rect)
            if (now != before) changes++
            before = now
        }
        rule.onAllNodes(isRoot()).onFirst().performKeyInput { pressKey(Key.DirectionDown) }
        watch(60)
        assertTrue("the page's own picture goes along", !seen() && onTop().isEmpty())
        assertTrue("nothing but gone, and later put at the new place: $changes", changes <= 2)
        remote(Key.DirectionDown)
        assertTrue("out of sight", !seen() && onTop().isEmpty())
        assertEquals("arcAway()", asked())
        remote(Key.DirectionUp, 2)
        assertEquals("arcBack()", asked())
        settle(1500)
        assertEquals("it is put back where it was", rest, pane()!!.at().let(::rect))
        change { onPage = false }
        assertTrue(!seen())
        change { player.release() }
        assertTrue(windows().isEmpty())
    }

    private fun focusIsOnPlay() = assertTrue("the windows take nothing of the remote: ${focused()}", "Play" in focused() || rule.onAllNodes(hasText("Play")).fetchSemanticsNodes().isNotEmpty())

    @Test
    fun `only Amazon's devices have it`() {
        ShadowBuild.setManufacturer("Amazon")
        assertTrue(TrailerPlayer(app).inWindow)
        ShadowBuild.setManufacturer("Google")
        assertTrue(!TrailerPlayer(app).inWindow)
    }
}
