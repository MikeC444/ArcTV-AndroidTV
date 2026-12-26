package com.mangotv.app.ui.detail

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.HomeSection
import com.mangotv.app.data.model.Stream
import com.mangotv.app.data.provider.CatalogProvider
import com.mangotv.app.data.provider.ProviderRegistry
import com.mangotv.app.data.trailer.LocalTrailerPlayer
import com.mangotv.app.data.trailer.TrailerBox
import com.mangotv.app.data.trailer.TrailerPlayer
import com.mangotv.app.navigation.MangoRoutes
import com.mangotv.app.ui.home.PanelTrailer
import com.mangotv.app.ui.home.rememberHomeTrailers
import com.mangotv.app.ui.theme.MangoTvTheme
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A film opened the way the app opens it: by navigating to its page, which looks it up at its addon and reads the settings itself. */
@OptIn(ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class DetailTrailerTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val film = Content("film", ContentType.MOVIE, "A Film", "About something.", null, null, year = 1995, providerId = "addon")
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MangoTvApplication
    private lateinit var nav: NavHostController
    private lateinit var shared: TrailerPlayer
    private var poster = false
    private var posterPlays = false

    private inner class Addon : CatalogProvider {
        override val id = "addon"
        override val name = "Addon"
        override fun getHomeSections() = emptyFlow<List<HomeSection>>()
        override suspend fun getDetails(type: ContentType, id: String): Content? = film.copy(id = id, trailerIds = listOf("$id-trailer"))
        override suspend fun getStreams(type: ContentType, id: String, season: Int?, episode: Int?): List<Stream> = emptyList()
        override suspend fun getSectionsByType(type: ContentType, genre: String?): List<HomeSection> = emptyList()
        override suspend fun getAvailableGenres(): List<String> = emptyList()
        override suspend fun getGenreSection(genre: String): HomeSection? = null
        override suspend fun search(query: String, onPartial: ((List<Content>) -> Unit)?): List<Content> = emptyList()
        override suspend fun getMoreItemsByType(type: ContentType, page: Int, genre: String?): List<Content> = emptyList()
        override suspend fun getMoreGenreItems(genre: String, page: Int): List<Content> = emptyList()
    }

    @Before
    fun onlyThisAddon() {
        SystemClock.setCurrentTimeMillis(System.nanoTime() / 1_000_000 + 600_000)
        var tries = 0
        while ((app.container.addonRepository.installedAddons.value.isEmpty() || ProviderRegistry.activeProviders().isEmpty()) && tries++ < 50) Thread.sleep(50)
        Thread.sleep(200)
        ProviderRegistry.replaceAll(emptyList())
        ProviderRegistry.register(Addon())
    }

    @After
    fun leaveNothing() = ProviderRegistry.unregister("addon")

    private fun settle(millis: Long) {
        repeat((millis / 100).toInt()) {
            rule.runOnUiThread { Snapshot.sendApplyNotifications() }
            rule.mainClock.advanceTimeBy(100)
            Thread.sleep(10)
            rule.waitForIdle()
        }
    }

    private fun find(view: View): WebView? = view as? WebView ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }

    private fun open(shared: Boolean) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            CompositionLocalProvider(LocalTrailerPlayer provides if (shared) remember { TrailerPlayer(rule.activity).also { this.shared = it } } else null) { MangoTvTheme {
                nav = rememberNavController()
                val player = LocalTrailerPlayer.current
                if (player != null) AndroidView({ TrailerBox(it).also { box -> player.wings = box } }, Modifier.size(1.dp))
                NavHost(nav, startDestination = "before") {
                    composable("before") {
                        Box { if (poster && player != null) PanelTrailer(film.copy(id = "one"), listOf("one-trailer"), DpSize(400.dp, 225.dp), rememberHomeTrailers { null }, onPlaying = { posterPlays = it }) }
                    }
                    composable(MangoRoutes.DETAIL_PATTERN) { DetailScreen(onNavigate = {}) }
                }
            } }
        }
        settle(500)
    }

    private fun go(to: String?) {
        rule.runOnUiThread { if (to == null) nav.popBackStack() else nav.navigate(MangoRoutes.detail("addon", ContentType.MOVIE, to)) }
        settle(4000)
    }

    private fun player() = find(rule.activity.window.decorView)
    private fun ready(web: WebView?) = rule.runOnUiThread { shadowOf(web).webViewClient.onPageFinished(web, "https://web.arctv.org/tv-trailer") }
    private fun asked(web: WebView?) = shadowOf(web).lastEvaluatedJavascript.orEmpty().replace(Regex("\\(\\d+, "), "(")

    @Test
    fun `a film's page asks for its trailer when the app opens it`() {
        open(shared = false)
        go("one")
        val web = player()
        assertNotNull("the player is on the page", web)
        ready(web)
        assertEquals("arcPlay([\"one-trailer\"], 100, true)", asked(web))
        go(null)
        assertNull("it went with the page", player())
    }

    private fun says(web: WebView?, what: String) {
        val token = Regex("\\((\\d+), ").find(shadowOf(web).lastEvaluatedJavascript)!!.groupValues[1]
        val bridge = shadowOf(web).getJavascriptInterface("ArcTrailer")
        bridge.javaClass.getMethod("post", String::class.java).apply { isAccessible = true }.invoke(bridge, "$token:$what")
        shadowOf(android.os.Looper.getMainLooper()).idle()
        settle(200)
    }

    @Test
    fun `a trailer that plays in a poster on Home goes on in the film's page, which has it at once`() {
        poster = true
        open(shared = true)
        settle(4000)
        val web = player()
        ready(web)
        assertEquals("arcPlay([\"one-trailer\"], 100, false)", asked(web))
        says(web, "playing")
        assertTrue(posterPlays)
        var left = 0
        web!!.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) { left++ }
        })
        rule.runOnUiThread { shared.carry("one"); nav.navigate(MangoRoutes.detail("addon", ContentType.MOVIE, "one")) }
        assertEquals("arcCarry()", asked(web))
        assertFalse("the poster shows its picture again", posterPlays)
        var waited = 0
        while (asked(web) == "arcCarry()" && waited < 3000) { settle(100); waited += 100 }
        assertEquals("arcPlay([\"one-trailer\"], 100, true)", asked(web))
        assertTrue("without the wait of a page that starts its own: $waited", waited < 1100)
        assertSame(web, player())
        assertEquals("a player that leaves the window stops its picture", 0, left)
        assertFalse(shared.carries("one"))
    }

    @Test
    fun `what goes from one box to another fills it, or keeps the size it had, and never leaves the window`() {
        lateinit var small: TrailerBox
        lateinit var large: TrailerBox
        rule.setContent { Box {
            AndroidView({ TrailerBox(it).also { box -> small = box } }, Modifier.size(1.dp))
            AndroidView({ TrailerBox(it).also { box -> large = box } }, Modifier.size(300.dp, 200.dp))
        } }
        rule.waitForIdle()
        val picture = View(rule.activity)
        var left = 0
        rule.runOnUiThread {
            large.take(picture)
            picture.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) { left++ }
            })
        }
        rule.waitForIdle()
        assertEquals(600 to 400, picture.width to picture.height)
        rule.runOnUiThread { small.take(picture, FrameLayout.LayoutParams(picture.width, picture.height)) }
        rule.waitForIdle()
        assertSame(small, picture.parent)
        assertEquals(0, large.childCount)
        assertEquals("the small box only cuts it off", 600 to 400, picture.width to picture.height)
        rule.runOnUiThread { large.take(picture) }
        rule.waitForIdle()
        assertSame(large, picture.parent)
        assertEquals(600 to 400, picture.width to picture.height)
        assertEquals(0, left)
        assertTrue(picture.isAttachedToWindow)
    }

    @Test
    fun `one film opened from another finds the player ready, and so does the way back`() {
        open(shared = true)
        go("one")
        val web = player()
        ready(web)
        go("two")
        assertSame(web, player())
        assertEquals("arcPlay([\"two-trailer\"], 100, true)", asked(web))
        go(null)
        assertSame(web, player())
        assertEquals("arcPlay([\"one-trailer\"], 100, true)", asked(web))
        go(null)
        assertEquals("nothing plays on a page without one", "arcStop()", asked(web))
    }
}
