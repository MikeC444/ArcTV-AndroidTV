package com.mangotv.app.ui.home

import kotlinx.coroutines.flow.MutableStateFlow
import com.mangotv.app.data.profile.ProfilesState
import com.mangotv.app.data.profile.Profile
import com.mangotv.app.data.profile.AVATARS
import androidx.compose.ui.test.onFirst
import com.mangotv.app.data.trailer.TrailerPlayer
import com.mangotv.app.data.trailer.TrailerBox
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.size
import android.webkit.WebView
import android.view.ViewGroup
import android.view.View
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.layout.LayoutChoice
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.Genre
import com.mangotv.app.data.model.HomeSection
import com.mangotv.app.data.model.RowStyle
import com.mangotv.app.data.model.WatchProgress
import com.mangotv.app.data.provider.HomeRowPreferences
import com.mangotv.app.ui.home.original.originalOrder
import com.mangotv.app.ui.components.CardActionsMenuOverlay
import com.mangotv.app.ui.components.CardActionsMenuState
import com.mangotv.app.ui.components.LocalCardActionsMenu
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.MangoTvTheme
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The real Home screen, moved around with the keys of a remote. With -PscreenshotOut=<file> and -PposterDir=<folder> each stop is also saved as a picture
 * (a desktop render of the app's own composables, not a picture from a TV).
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class HomeRemoteTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun asset(id: String, kind: String) = System.getProperty("poster.dir")?.let { "file://$it/$id-$kind" }

    private fun title(id: String, name: String, genre: String, year: Int, minutes: Int? = null, rating: Double = 8.4, progress: WatchProgress? = null) = Content(
        id = id, type = if (minutes == null) ContentType.TV_SHOW else ContentType.MOVIE, title = name,
        description = "$name follows people who find themselves far from home, with little time left, and a choice to make that will change everything they thought they knew about each other and about the world they left behind them.",
        posterUrl = asset(id, "poster"), backdropUrl = asset(id, "background"), logoUrl = asset(id, "logo"),
        year = year, runtimeMinutes = minutes, rating = rating, genres = listOf(Genre(genre, genre)), watchProgress = progress
    )

    private val catalogue = listOf(
        title("tt0816692", "Interstellar", "Adventure", 2014, 169, 8.7),
        title("tt1375666", "Inception", "Action", 2010, 148, 8.8),
        title("tt0468569", "The Dark Knight", "Action", 2008, 152, 9.1),
        title("tt15239678", "Dune: Part Two", "Action", 2024, 166, 8.5),
        title("tt1160419", "Dune", "Action", 2021, 155, 8.0),
        title("tt0903747", "Breaking Bad", "Crime", 2008, rating = 9.5),
        title("tt4574334", "Stranger Things", "Drama", 2016, rating = 8.6),
        title("tt11280740", "Severance", "Drama", 2022, rating = 8.7),
        title("tt2861424", "Rick and Morty", "Animation", 2013, rating = 9.0),
        title("tt5834204", "The Handmaid's Tale", "Drama", 2017)
    )

    private val watching = HomeSection(
        "continue_watching", "Continue Watching",
        listOf(
            catalogue[7].copy(watchProgress = WatchProgress(31 * 60_000L, 54 * 60_000L, 2, 4)),
            catalogue[1].copy(watchProgress = WatchProgress(50 * 60_000L, 148 * 60_000L)),
            catalogue[8].copy(watchProgress = WatchProgress(3 * 60_000L, 22 * 60_000L, 5, 1), watched = true)
        ),
        RowStyle.CONTINUE_WATCHING
    )

    private fun row(id: String, name: String, shift: Int) = HomeSection(id, name, (catalogue.drop(shift) + catalogue.take(shift)))

    private var posters: (Content) -> Content = { it }
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MangoTvApplication
    private val layout get() = app.container.layoutPreferencesRepository
    private val menu = CardActionsMenuState()

    @After fun backToModern() = layout.set(LayoutChoice.MODERN)

    private fun showHome(original: Boolean = false, hero: List<Content> = catalogue, heroPending: Boolean = false, services: Int = 8, player: TrailerPlayer? = null, onNavigate: (String) -> Unit = {}) {
        if (original) layout.set(LayoutChoice.ORIGINAL)
        // a TV has no touch screen: without this nothing takes the remote's focus
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        // the featured card changes title for ever: the clock only moves when it is told to
        rule.mainClock.autoAdvance = false
        val tiles = streamingTilesSection(listOf("netflix", "disney", "prime", "max", "apple", "paramount", "hulu", "peacock").take(services), HomeRowPreferences())
        rule.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            if (input.inputMode == InputMode.Keyboard) MangoTvTheme { CompositionLocalProvider(LocalCardActionsMenu provides menu) {
                Box(Modifier.fillMaxSize().background(MangoBackground)) {
                    if (player != null) AndroidView({ TrailerBox(it).also { box -> player.wings = box } }, Modifier.size(1.dp))
                    HomeContent(
                        state = HomeUiState.Success(hero, listOfNotNull(tiles, watching, row("popular", "Popular Movies", 0), row("top", "Top Rated", 4), row("new", "New This Month", 2)).map { s -> if (s === tiles) s else s.copy(items = s.items.map(posters)) }.let { if (original) originalOrder(it) else it }, heroPending),
                        onNavigate = onNavigate, onResume = {}, savedIds = emptySet(), onToggleMyList = {},
                        trailers = HomeTrailers(player, autoplay = true, volume = 100, find = { if (it.id == "tt0816692") "zSWdZVtXT7E" else null }),
                        original = original
                    )
                    val c = app.container
                    CardActionsMenuOverlay(menu, c.myListRepository, c.continueWatchingSyncRepository, c.guestGate, c.feedbackRepository, c.plusRepository, c.pickedStateRepository, onNavigate = {}, resolvePlayRoute = { "" })
                }
            } }
        }
        settle()
    }

    private fun settle(millis: Long = 3400) { // (a poster waits, and longer for a picture that does not come, and then opens)
        rule.mainClock.advanceTimeBy(millis)
        rule.waitForIdle()
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        rule.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun onFocused() = rule.onNode(isFocused())
    private fun focusIsOn(label: String) = rule.onNode(isFocused() and (hasText(label) or hasContentDescription(label) or hasAnyDescendant(hasText(label) or hasContentDescription(label))))
        .assertExists("focus is not on $label but on ${rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.Text) ?: it.config.getOrNull(SemanticsProperties.ContentDescription) }}")
    private fun shown(matcher: SemanticsMatcher) = rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    private fun save(name: String) {
        val base = System.getProperty("screenshot.out") ?: return
        val looper = shadowOf(Looper.getMainLooper())
        repeat(12) { Thread.sleep(60); looper.idleFor(Duration.ofMillis(60)); settle(60) }
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        repeat(3) {
            rule.runOnUiThread { view.invalidate(); view.draw(Canvas(bitmap)) }
            looper.idleFor(Duration.ofMillis(400)); settle(100)
        }
        bitmap.eraseColor(0)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        File("${base.removeSuffix(".png")}$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `down goes from the bar to the card, the tiles and the rows, and up comes back the same way`() {
        showHome()
        focusIsOn("Home")
        save("1-rest")
        press(Key.DirectionDown)
        focusIsOn("Play")
        save("2-card-open")
        press(Key.DirectionDown)
        focusIsOn("Netflix")
        save("3-tiles")
        press(Key.DirectionDown)
        focusIsOn("Severance")
        rule.onNodeWithText("▶  S2 E4 · 23m left").assertExists()
        save("4-continue")
        press(Key.DirectionDown)
        focusIsOn("Interstellar")
        save("5-row")
        press(Key.DirectionRight, 2)
        focusIsOn("The Dark Knight")
        rule.onNodeWithText("Movie  •  Action  •  2008  •  2h 32m").assertExists()
        save("6-row-third")
        press(Key.DirectionDown)
        focusIsOn("Dune")
        press(Key.DirectionUp)
        focusIsOn("The Dark Knight")
        press(Key.DirectionUp)
        focusIsOn("Severance")
        press(Key.DirectionUp)
        focusIsOn("Netflix")
        press(Key.DirectionUp)
        focusIsOn("Play")
        press(Key.DirectionUp)
        focusIsOn("Home")
    }

    @Test
    fun `the poster with the remote opens at the left under the bar, and the last one does too`() {
        showHome()
        press(Key.DirectionDown, 4)
        press(Key.DirectionRight, 9)
        focusIsOn("The Handmaid's Tale")
        val sizes = HomeSizes(960.dp, 540.dp)
        val open = onFocused().getUnclippedBoundsInRoot()
        assertEquals(MangoDimens.ScreenPaddingHorizontal.value, open.left.value, 2f)
        assertEquals(sizes.openWidth.value, (open.right - open.left).value, 2f)
        val heading = rule.onNodeWithText("Popular Movies").getUnclippedBoundsInRoot()
        assertEquals(MangoDimens.NavBarHeight.value, heading.top.value, 2f)
        save("7-last")
        press(Key.DirectionLeft)
        focusIsOn("Rick and Morty")
        assertEquals(MangoDimens.ScreenPaddingHorizontal.value, onFocused().getUnclippedBoundsInRoot().left.value, 2f)
    }

    @Test
    fun `a poster waits before it opens, and the tall picture is never seen in the wide frame`() {
        // a red tall picture and a blue wide one
        fun file(name: String, colour: Int, wide: Int, high: Int) = File.createTempFile(name, ".png").also { f ->
            f.outputStream().use { Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888).apply { eraseColor(colour) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.toURI().toString()
        val tall = file("tall", android.graphics.Color.RED, 200, 300)
        val broad = file("wide", android.graphics.Color.BLUE, 480, 270)
        posters = { it.copy(id = "x${it.id}", posterUrl = tall, backdropUrl = broad) }
        showHome()
        press(Key.DirectionDown, 3)
        val looper = shadowOf(Looper.getMainLooper())
        fun load() = repeat(10) { Thread.sleep(30); looper.idle(); settle(16) }
        load()
        settle()
        val sizes = HomeSizes(960.dp, 540.dp)
        fun frame() = onFocused().getUnclippedBoundsInRoot()
        fun step(millis: Long) { settle(millis); looper.idle() }
        val view = rule.activity.window.decorView
        val page = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        fun red(): Boolean { // anywhere across the middle of the poster
            rule.runOnUiThread { view.draw(Canvas(page)) }
            val at = frame()
            val y = (at.top.value + at.bottom.value).toInt()
            return ((at.left.value * 2).toInt() + 10 until (at.right.value * 2).toInt() - 10 step 4).any { x -> page.getPixel(x.coerceIn(0, page.width - 1), y).let { android.graphics.Color.red(it) > 12 && android.graphics.Color.blue(it) < 250 } }
        }
        fun width() = (frame().right - frame().left).value
        for (key in listOf(Key.DirectionRight, Key.DirectionRight, Key.DirectionLeft)) {
            rule.onRoot().performKeyInput { pressKey(key) }
            step(1700)
            assertEquals("1.7 seconds later it is still a poster", sizes.panelWidth.value, width(), 1f)
            repeat(20) { Thread.sleep(8); looper.idle() }
            val seen = ArrayList<Pair<Int, Boolean>>()
            repeat(75) { step(16); seen += width().toInt() to red() }
            assertTrue("the tall one is there while it is narrow: $seen", seen.first().second)
            assertTrue("never in a wider frame: $seen", seen.none { (width, red) -> red && width > sizes.panelWidth.value + 1 })
            assertEquals("open: $seen", sizes.openWidth.value, width(), 2f)
            assertTrue("and not at once: $seen", seen.count { it.first > sizes.panelWidth.value + 1 && it.first < sizes.openWidth.value - 2 } in 12..35)
        }
    }

    @Test
    fun `pressing an open poster takes its trailer along to the film's page`() {
        val player = TrailerPlayer(app)
        val opened = mutableListOf<String>()
        posters = { it.copy(providerId = "addon", trailerIds = listOf("trailer-of-${it.id}")) }
        showHome(player = player, onNavigate = { opened += it })
        press(Key.DirectionDown, 4)
        focusIsOn("Interstellar")
        repeat(10) { settle(300); Thread.sleep(10) }
        fun find(view: View): WebView? = view as? WebView ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val web = find(rule.activity.window.decorView)!!
        rule.runOnUiThread { shadowOf(web).webViewClient.onPageFinished(web, "https://web.arctv.org/tv-trailer") }
        fun asked() = shadowOf(web).lastEvaluatedJavascript.orEmpty()
        assertTrue(asked(), asked().startsWith("arcPlay") && "trailer-of-tt0816692" in asked())
        press(Key.DirectionCenter)
        assertEquals(1, opened.size)
        assertEquals("it is neither stopped nor started again", "arcCarry()", asked())
        assertTrue("it waits under the pages", web.parent === player.wings && web.isAttachedToWindow)
        assertTrue(player.carries("tt0816692"))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(13))
        assertEquals("no page wanted it", "arcStop()", asked())
        rule.runOnUiThread { player.release() }
    }

    @Test
    fun `moving along a row the ones below it stay where they are`() {
        showHome()
        press(Key.DirectionDown, 3)
        settle()
        fun below() = rule.onNodeWithText("Popular Movies").getUnclippedBoundsInRoot().top.value
        val before = below()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        repeat(100) {
            settle(16)
            assertEquals(before, below(), 1f)
        }
    }

    @Test
    fun `the logo is at the left of the bar and who is watching at the right, where the remote gets to it`() {
        // someone who is signed in, without an account to sign in to
        val c = app.container
        val guest = c.guestGate.javaClass.getDeclaredField("isGuest").apply { isAccessible = true }
        val real = guest.get(c.guestGate)
        @Suppress("UNCHECKED_CAST")
        val profiles = c.profileRepository.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(c.profileRepository) as MutableStateFlow<ProfilesState>
        guest.set(c.guestGate, MutableStateFlow(false))
        profiles.value = ProfilesState(ready = true, supported = true, profiles = listOf(Profile("default", "Sam", AVATARS.first().id, isDefault = true)))
        try {
            showHome()
            focusIsOn("Home")
            press(Key.DirectionRight, 6)
            focusIsOn("Sam, switch profile")
            save("bar-profile")
            fun box(matcher: SemanticsMatcher) = rule.onAllNodes(matcher, useUnmergedTree = true).onFirst().fetchSemanticsNode().boundsInRoot
            val logo = box(hasContentDescription("Arc TV"))
            val sam = box(hasContentDescription("Sam, switch profile"))
            val links = listOf("Home", "Settings").map { box(hasText(it)) }
            assertTrue("$logo", logo.right < links.first().left && logo.left < 130f)
            assertTrue("$sam", sam.left > links.last().right && sam.right > 1700f)
            press(Key.DirectionLeft)
            focusIsOn("Settings")
        } finally {
            guest.set(c.guestGate, real)
            profiles.value = ProfilesState()
        }
    }

    @Test
    fun `along the bar the pill follows the remote`() {
        showHome()
        press(Key.DirectionRight, 2)
        focusIsOn("TV Shows")
        save("8-bar")
        press(Key.DirectionLeft, 3)
        focusIsOn("Search")
        onFocused().assertIsFocused()
    }

    @Test
    fun `the top of the next row shows at the bottom of the screen under the card`() {
        val sizes = HomeSizes(960.dp, 540.dp)
        val tilesTop = MangoDimens.NavBarHeight + sizes.cardHeight + HomeSizes.CardGap
        assertTrue("there is more below, and it can be seen", tilesTop <= 520.dp)
        assertTrue("the card is wider than the rows, and clear of the edges of the screen", sizes.cardWidth > sizes.inner && sizes.cardWidth <= 960.dp - 48.dp)
        assertTrue("a short row never has to move", sizes.fits(3))
        assertTrue("a long one does", !sizes.fits(6))
        showHome()
        assertTrue(shown(hasContentDescription("Netflix")))
        assertTrue(rule.onAllNodesWithText("Streaming services").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `the ring around Play is whole while the card is still opening`() {
        showHome()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        var seen = 0
        for (step in 1..14) {
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(32)
            if (!shown(isFocused() and (hasText("Play") or hasContentDescription("Play") or hasAnyDescendant(hasText("Play"))))) continue
            val page = rule.activity.window.decorView
            val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
            rule.runOnUiThread { page.invalidate(); page.draw(Canvas(bitmap)) }
            val play = onFocused().getUnclippedBoundsInRoot()
            fun light(x: Float, y: Float) = android.graphics.Color.luminance(bitmap.getPixel((x * 2).toInt(), (y * 2).toInt()))
            val button = light((play.left.value + play.right.value) / 2, play.bottom.value - 6f)
            // As bright as the button itself (it all fades in together): it was cut off here until the card was open
            val under = (3..14).maxOf { light((play.left.value + play.right.value) / 2, play.bottom.value + it * 0.5f) }
            val beside = (3..14).maxOf { light(play.left.value - it * 0.5f, (play.top.value + play.bottom.value) / 2) }
            if (button < 0.75f) continue // the ring itself is still coming
            seen++
            assertTrue("step $step: the button $button, the ring under it $under and beside it $beside", under > button - 0.2f && beside > button - 0.2f)
        }
        assertTrue("looked at while it opened: $seen", seen >= 5)
    }

    @Test
    fun `without streaming tiles the first row is right under the card`() {
        showHome(services = 0)
        press(Key.DirectionDown)
        save("1b-no-tiles")
        focusIsOn("Play")
        press(Key.DirectionDown)
        settle()
        assertTrue(shown(isFocused()))
        press(Key.DirectionUp)
        settle()
        focusIsOn("Play")
    }

    @Test
    fun `a round button opens to its name while the remote is on it`() {
        showHome()
        press(Key.DirectionDown)
        val play = onFocused().getUnclippedBoundsInRoot()
        press(Key.DirectionRight)
        focusIsOn("More Info")
        val open = onFocused().getUnclippedBoundsInRoot()
        assertEquals(40f, (open.bottom - open.top).value, 1f)
        assertTrue("open", (open.right - open.left) > 100.dp)
        save("2b-info")
        press(Key.DirectionRight)
        focusIsOn("Trailer")
        assertEquals("they all open to the same width", (open.right - open.left).value, onFocused().getUnclippedBoundsInRoot().let { (it.right - it.left).value }, 1f)
        press(Key.DirectionRight)
        focusIsOn("Add to My List")
        save("2c-list")
        press(Key.DirectionRight)
        focusIsOn("Add to My List")
        press(Key.DirectionLeft, 3)
        focusIsOn("Play")
        assertEquals("Play never moves", play.left.value, onFocused().getUnclippedBoundsInRoot().left.value, 0.5f)
    }

    @Test
    fun `six tiles fit exactly, and the row stops on whole tiles`() {
        showHome()
        press(Key.DirectionDown, 2)
        // the one with the remote on it is drawn 5% larger, half of that to the left
        val sizes = HomeSizes(960.dp, 540.dp)
        val step = sizes.tileWidth.value + 14f
        fun left(name: String) = rule.onNode(hasContentDescription(name)).getUnclippedBoundsInRoot().left.value
        fun focused() = onFocused().getUnclippedBoundsInRoot().left.value + sizes.tileWidth.value * 0.025f
        val first = MangoDimens.ScreenPaddingHorizontal.value
        val sixth = 960f - first - sizes.tileWidth.value
        assertEquals(first, focused(), 1f)
        press(Key.DirectionRight, 5)
        focusIsOn("Paramount+")
        assertEquals("the sixth ends at the page's margin", sixth, focused(), 1f)
        val before = left("Disney+")
        press(Key.DirectionRight)
        focusIsOn("Hulu")
        assertEquals("the seventh takes the sixth's place", sixth, focused(), 1f)
        assertEquals(before - step, left("Disney+"), 1f)
        save("3b-tiles-moved")
    }

    @Test
    fun `while the featured title is still to come its place is kept, and the remote goes to the rows`() {
        showHome(hero = emptyList(), heroPending = true)
        focusIsOn("Home")
        save("9-pending")
        press(Key.DirectionDown)
        focusIsOn("Netflix")
        press(Key.DirectionUp)
        focusIsOn("Home")
    }

    @Test
    fun `without anything to feature the rows start under the bar`() {
        showHome(hero = emptyList())
        press(Key.DirectionDown)
        settle() // (nothing else moves on this page, so the test's clock has to be told to go on once more)
        focusIsOn("Netflix")
        assertTrue(onFocused().getUnclippedBoundsInRoot().top < 100.dp)
    }

    @Test
    fun `the original layout has its own picture, order and names, and the remote goes through it the same way`() {
        showHome(original = true)
        focusIsOn("Home")
        save("o1-rest")
        press(Key.DirectionDown)
        focusIsOn("Play")
        press(Key.DirectionRight)
        focusIsOn("Trailer")
        save("o2-buttons")
        press(Key.DirectionLeft)
        press(Key.DirectionDown)
        focusIsOn("Severance") // Continue Watching first
        save("o3-continue")
        press(Key.DirectionDown)
        focusIsOn("Netflix")
        rule.onNodeWithText("Netflix").assertExists() // with its name under it
        save("o4-tiles")
        press(Key.DirectionDown)
        focusIsOn("Interstellar")
        press(Key.DirectionRight, 2)
        focusIsOn("The Dark Knight")
        save("o5-row")
        press(Key.DirectionUp, 3)
        focusIsOn("Play")
        press(Key.DirectionUp)
        focusIsOn("Home")
        press(Key.DirectionRight, 3)
        focusIsOn("Search") // after TV Shows, as a word
        rule.onNodeWithText("Search").assertExists()
    }

    @Test
    fun `the Menu button opens the menu beside an open poster, which closes, and Back opens it again`() {
        showHome()
        press(Key.DirectionDown, 3)
        press(Key.DirectionRight)
        press(Key.Menu)
        settle()
        focusIsOn("Resume from 50m")
        val sizes = HomeSizes(960.dp, 540.dp)
        val poster = menu.place!!.bounds()!!
        with(rule.density) {
            assertEquals("the poster is closed", sizes.panelWidth.value, poster.width.toDp().value, 1f)
            assertEquals("and the menu next to it", (poster.right.toDp() + 14.dp + 12.dp).value, onFocused().getUnclippedBoundsInRoot().left.value, 1f)
        }
        save("9-menu")
        press(Key.Menu)
        settle()
        assertEquals(null, menu.target)
        assertEquals(sizes.openWidth.value, onFocused().getUnclippedBoundsInRoot().let { it.right - it.left }.value, 2f)
    }

    @Test
    fun `in the original layout the menu is the one in the middle, and the Menu button closes it as well`() {
        showHome(original = true)
        press(Key.DirectionDown, 2)
        press(Key.Menu)
        settle()
        assertTrue(menu.target != null)
        save("10-original-menu")
        press(Key.Menu)
        settle()
        assertEquals(null, menu.target)
    }
}
