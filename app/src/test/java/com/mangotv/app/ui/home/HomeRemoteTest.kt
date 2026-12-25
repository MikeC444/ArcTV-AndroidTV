package com.mangotv.app.ui.home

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
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.Genre
import com.mangotv.app.data.model.HomeSection
import com.mangotv.app.data.model.RowStyle
import com.mangotv.app.data.model.WatchProgress
import com.mangotv.app.data.provider.HomeRowPreferences
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.MangoTvTheme
import java.io.File
import java.time.Duration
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

    private fun showHome() {
        // a TV has no touch screen: without this nothing takes the remote's focus
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        // the featured card changes title for ever: the clock only moves when it is told to
        rule.mainClock.autoAdvance = false
        val tiles = streamingTilesSection(listOf("netflix", "disney", "prime", "max", "apple", "paramount", "hulu", "peacock"), HomeRowPreferences())!!
        rule.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            if (input.inputMode == InputMode.Keyboard) MangoTvTheme {
                Box(Modifier.fillMaxSize().background(MangoBackground)) {
                    HomeContent(
                        state = HomeUiState.Success(catalogue, listOf(tiles, watching, row("popular", "Popular Movies", 0), row("top", "Top Rated", 4), row("new", "New This Month", 2))),
                        onNavigate = {}, onResume = {}, savedIds = emptySet(), onToggleMyList = {},
                        trailers = HomeTrailers(null, autoplay = true, sound = true, find = { null })
                    )
                }
            }
        }
        settle()
    }

    private fun settle(millis: Long = 1500) {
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
    fun `the streaming tiles show at the bottom of the screen under the card`() {
        val sizes = HomeSizes(960.dp, 540.dp)
        val tilesTop = MangoDimens.NavBarHeight + sizes.cardHeight + HomeSizes.CardGap
        assertTrue("the logo in the middle of a tile is in view", tilesTop + sizes.tileHeight * 0.8f < 540.dp)
        assertTrue("a short row never has to move", sizes.fits(3))
        assertTrue("a long one does", !sizes.fits(6))
        showHome()
        assertTrue(shown(hasContentDescription("Netflix")))
        assertTrue(rule.onAllNodesWithText("Streaming services").fetchSemanticsNodes().isEmpty())
    }
}
