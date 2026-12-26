package com.mangotv.app.ui.browse

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.Genre
import com.mangotv.app.ui.components.CardActionsMenuOverlay
import com.mangotv.app.ui.components.CardActionsMenuState
import com.mangotv.app.ui.components.Choices
import com.mangotv.app.ui.components.LocalCardActionsMenu
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoTvTheme
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The modern Movies / TV Shows / My List page and a poster's menu, moved around with the keys of a remote (with -PscreenshotOut also saved as pictures; a desktop render, not a TV's). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class WallRemoteTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun asset(id: String, kind: String) = System.getProperty("poster.dir")?.let { "file://$it/$id-$kind" }
    private fun title(id: String, name: String, genre: String, year: Int, minutes: Int? = null, rating: Double = 8.4, seasons: Int = 0) = Content(
        id = id, type = if (minutes == null) ContentType.TV_SHOW else ContentType.MOVIE, title = name, description = "",
        posterUrl = asset(id, "poster"), backdropUrl = asset(id, "background"), logoUrl = asset(id, "logo"), providerId = "addon",
        year = year, runtimeMinutes = minutes, rating = rating, genres = listOf(Genre(genre, genre))
    )

    private val known = listOf(
        title("tt0816692", "Interstellar", "Adventure", 2014, 169, 8.7), title("tt1375666", "Inception", "Action", 2010, 148, 8.8), title("tt0468569", "The Dark Knight", "Action", 2008, 152, 9.1),
        title("tt15239678", "Dune: Part Two", "Action", 2024, 166, 8.5), title("tt1160419", "Dune", "Action", 2021, 155, 8.0), title("tt0114709", "Toy Story", "Animation", 1995, 81, 8.3),
        title("tt0120363", "Toy Story 2", "Animation", 1999, 92, 7.9), title("tt0198781", "Monsters, Inc.", "Animation", 2001, 92, 8.1), title("tt0317219", "Cars", "Animation", 2006, 117, 7.3),
        title("tt0398286", "Tangled", "Animation", 2010, 100, 7.7), title("tt0435761", "Toy Story 3", "Animation", 2010, 103, 8.3), title("tt0903747", "Breaking Bad", "Crime", 2008, rating = 9.5)
    )

    /** 26 titles: four full rows and one of two. */
    private val films = List(26) { i -> known[i % known.size].let { if (i < known.size) it else it.copy(id = "${it.id}-$i", title = "${it.title} ($i)") } }

    private var items by mutableStateOf(films)
    private var genre by mutableIntStateOf(0)
    private var sort by mutableIntStateOf(0)
    private var loading by mutableStateOf(false)
    private var onPage by mutableStateOf(true)
    private var more = 0
    private val opened = mutableListOf<String>()
    private val menu = CardActionsMenuState()
    private val genres = listOf("All genres", "Action", "Adventure", "Animation", "Biography", "Comedy", "Crime", "Documentary", "Drama", "Family", "Fantasy", "History", "Horror", "Mystery", "Romance", "Sci-Fi", "Sport", "Thriller", "War", "Western")
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MangoTvApplication

    private fun show(message: WallMessage? = null) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            if (input.inputMode == InputMode.Keyboard) MangoTvTheme {
                CompositionLocalProvider(LocalCardActionsMenu provides menu) {
                    Box(Modifier.fillMaxSize().background(MangoBackground)) {
                        // as the app's navigation does it: a page that is left keeps only what was saved
                        val pages = rememberSaveableStateHolder()
                        if (onPage) pages.SaveableStateProvider("movies") {
                            WallPage(
                                title = "Movies", items = items, listKey = "$genre|$sort",
                                sort = Choices(CatalogSort.entries.map { it.label }, sort) { sort = it },
                                tabs = Choices(remember { genres }, genre) { genre = it },
                                onNavigate = { opened += it }, loading = loading, message = message, onLoadMore = { more++ }
                            )
                        }
                        val c = app.container
                        CardActionsMenuOverlay(menu, c.myListRepository, c.continueWatchingSyncRepository, c.guestGate, c.feedbackRepository, c.plusRepository, c.pickedStateRepository, onNavigate = { opened += it }, resolvePlayRoute = { "play/${it.id}" })
                    }
                }
            }
        }
        settle()
    }

    private fun settle(millis: Long = 900) {
        rule.runOnUiThread { Snapshot.sendApplyNotifications() } // (with the test's own clock what a press changed is not told by itself)
        rule.mainClock.advanceTimeBy(millis)
        rule.waitForIdle()
    }

    private fun set(change: () -> Unit) {
        rule.runOnUiThread(change)
        settle()
    }

    private fun press(key: Key, times: Int = 1, settle: Long = 900) = repeat(times) {
        rule.onRoot().performKeyInput { pressKey(key) }
        settle(settle)
    }

    private fun hold(key: Key) {
        rule.onRoot().performKeyInput { keyDown(key) }
        settle(700)
        rule.onRoot().performKeyInput { keyUp(key) }
        settle()
    }

    private fun onFocused() = rule.onNode(isFocused())
    private fun focusIsOn(label: String) = rule.onNode(isFocused() and (hasText(label) or hasContentDescription(label) or hasAnyDescendant(hasText(label) or hasContentDescription(label))))
        .assertExists("focus is not on $label but on ${rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.Text) ?: it.config.getOrNull(SemanticsProperties.ContentDescription) }}")
    private fun bounds() = onFocused().getUnclippedBoundsInRoot()
    private fun exists(text: String) = rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun save(name: String) {
        val base = System.getProperty("screenshot.out") ?: return
        val looper = shadowOf(Looper.getMainLooper())
        repeat(12) { Thread.sleep(60); looper.idleFor(Duration.ofMillis(60)); settle(60) }
        settle(2500)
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
    fun `down goes to the genres and the posters, and up climbs back by way of the sort`() {
        show()
        focusIsOn("Movies")
        save("m1-rest")
        press(Key.DirectionDown)
        focusIsOn("All genres")
        save("m2-genres")
        press(Key.DirectionDown)
        focusIsOn("Interstellar")
        press(Key.DirectionRight, 2)
        focusIsOn("The Dark Knight")
        assertTrue(exists("The Dark Knight"))
        assertTrue("genre and year", exists("Action • 2008"))
        assertTrue("length and rating", exists("2h 32m • ⭐ 9.1"))
        val top = bounds()
        save("m3-poster")
        press(Key.DirectionDown)
        focusIsOn("Cars") // the same column
        assertTrue("it rests right under the bar", bounds().top in 60.dp..80.dp)
        save("m4-row-two")
        press(Key.DirectionUp)
        focusIsOn("The Dark Knight")
        assertEquals("the first row is back where it was", top.top.value, bounds().top.value, 1f)
        press(Key.DirectionUp)
        focusIsOn("All genres")
        press(Key.DirectionUp)
        focusIsOn("Featured")
        save("m5-sort")
        press(Key.DirectionUp)
        focusIsOn("Movies")
    }

    @Test
    fun `a poster's name rises from its lower edge when the remote comes to it`() {
        show()
        press(Key.DirectionDown, 2)
        press(Key.DirectionRight, settle = 16)
        val on = ArrayList<Float>()
        repeat(40) {
            settle(16)
            val at = rule.onAllNodes(hasText(" \u2022 ", substring = true) and !hasText("\u2B50", substring = true), useUnmergedTree = true).fetchSemanticsNodes().map { it.positionInRoot }
            on += at.filter { it.x > 200f }.minOfOrNull { it.y } ?: return@repeat
        }
        assertTrue("it moved: $on", on.size > 15 && on.first() - on.last() > 40f)
        assertTrue("and only ever up: $on", on.zipWithNext().all { (before, after) -> after <= before + 0.5f })
    }

    @Test
    fun `left and right stop at the ends, and a short last row is reached from any column`() {
        show()
        press(Key.DirectionDown, 2)
        press(Key.DirectionLeft)
        focusIsOn("Interstellar")
        press(Key.DirectionRight, 5)
        focusIsOn("Toy Story")
        press(Key.DirectionRight)
        focusIsOn("Toy Story")
        press(Key.DirectionDown, 3)
        focusIsOn(films[23].title)
        assertTrue("more are asked for before the end", more > 0)
        press(Key.DirectionDown)
        focusIsOn(films[25].title)
        press(Key.DirectionDown)
        focusIsOn(films[25].title)
        press(Key.DirectionRight)
        focusIsOn(films[25].title)
    }

    @Test
    fun `quick presses never lose the remote`() {
        show()
        press(Key.DirectionDown, 2)
        press(Key.DirectionDown, 3, settle = 60)
        settle()
        focusIsOn(films[18].title)
        press(Key.DirectionUp, 4, settle = 60)
        settle()
        focusIsOn("All genres")
        press(Key.DirectionUp, 2, settle = 60)
        settle()
        focusIsOn("Movies")
        press(Key.DirectionDown, 2, settle = 60)
        settle()
        focusIsOn("Interstellar")
    }

    @Test
    fun `another genre keeps the remote where it is, and starts at the top`() {
        show()
        press(Key.DirectionDown)
        press(Key.DirectionRight, 3)
        focusIsOn("Animation")
        assertEquals("looking changes nothing", 0, genre)
        press(Key.DirectionCenter)
        assertEquals(3, genre)
        rule.onNode(isSelected() and hasAnyDescendant(hasText("Animation")) or (isSelected() and hasText("Animation"))).assertExists()
        set { loading = true }
        focusIsOn("Animation")
        press(Key.DirectionDown) // nothing there yet
        focusIsOn("Animation")
        save("m6-loading")
        set { loading = false; items = films.drop(5) }
        focusIsOn("Animation")
        press(Key.DirectionDown)
        focusIsOn("Toy Story")
        press(Key.DirectionUp)
        focusIsOn("Animation")
        press(Key.DirectionRight, 16)
        focusIsOn("Western")
        assertEquals("the line ends at the page's margin", 960f - 56f, bounds().right.value, 1f)
        press(Key.DirectionRight)
        focusIsOn("Western")
        save("m7-genres-end")
    }

    @Test
    fun `titles that come in before it do not take the remote off its poster`() {
        show()
        press(Key.DirectionDown, 3)
        focusIsOn("Toy Story 2")
        set { items = films.subList(12, 21) + films.take(12) + films.drop(21) }
        settle()
        focusIsOn("Toy Story 2")
        assertTrue("and it is on the screen", bounds().top in 60.dp..80.dp)
        press(Key.DirectionLeft)
        focusIsOn("Toy Story")
    }

    @Test
    fun `back from a title lands on the same poster`() {
        show()
        press(Key.DirectionDown, 4)
        press(Key.DirectionRight)
        val name = films[13].title
        focusIsOn(name)
        val at = bounds()
        press(Key.DirectionCenter)
        assertTrue(opened.single().contains("detail"))
        set { onPage = false }
        set { onPage = true }
        settle()
        focusIsOn(name)
        assertEquals(at.top.value, bounds().top.value, 1f)
    }

    @Test
    fun `an empty page has a button to go on with`() {
        items = emptyList()
        show(WallMessage(Icons.Filled.BookmarkBorder, "Your list is empty", "Add titles from their own page, from Home's featured title or from a poster's menu (hold OK on it).", "Browse Movies", Icons.Filled.Movie) { opened += "movies" })
        press(Key.DirectionDown, 2)
        focusIsOn("Browse Movies")
        save("m8-empty")
        press(Key.DirectionCenter)
        assertEquals(listOf("movies"), opened)
        press(Key.DirectionUp)
        focusIsOn("All genres")
    }

    @Test
    fun `holding OK opens the menu beside the poster, and Back or Menu hands the remote back`() {
        show()
        press(Key.DirectionDown, 2)
        press(Key.DirectionRight)
        val poster = bounds()
        hold(Key.DirectionCenter)
        assertNotNull(menu.target)
        assertTrue("it did not open the title", opened.isEmpty())
        focusIsOn("Play")
        assertTrue("at the poster's right", bounds().left > poster.right)
        assertTrue(exists("Movie  •  2010  •  2h 28m  •  ⭐ 8.8"))
        save("p1-menu")
        press(Key.DirectionUp)
        focusIsOn("Play")
        press(Key.DirectionDown)
        focusIsOn("Add to My List")
        press(Key.DirectionLeft)
        focusIsOn("Add to My List")
        save("p2-menu-row")
        press(Key.Menu)
        assertNull(menu.target)
        settle()
        focusIsOn("Inception")
        // the remote's Menu button opens it as well, at once
        press(Key.DirectionRight, 4)
        press(Key.Menu)
        focusIsOn("Play")
        assertTrue("at the left where there is no room at the right", bounds().right < 800.dp)
        save("p3-menu-left")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        assertNull(menu.target)
        focusIsOn("Toy Story")
    }

    @Test
    fun `a poster that its menu took off the page leaves the remote on the one in its place`() {
        show()
        press(Key.DirectionDown, 2)
        press(Key.DirectionRight)
        press(Key.Menu)
        set { items = films.filter { it.title != "Inception" } }
        focusIsOn("Play")
        press(Key.Menu)
        settle()
        focusIsOn("The Dark Knight")
        press(Key.Menu)
        set { items = emptyList() }
        press(Key.Menu)
        settle()
        focusIsOn("All genres")
    }
}
