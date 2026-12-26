package com.mangotv.app.ui.browse

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.platform.app.InstrumentationRegistry
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.layout.LayoutChoice
import com.mangotv.app.data.model.HomeSection
import com.mangotv.app.data.model.Stream
import com.mangotv.app.data.provider.CatalogProvider
import com.mangotv.app.data.provider.ProviderRegistry
import com.mangotv.app.ui.mylist.MyListScreen
import com.mangotv.app.ui.mylist.MyListViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.Genre
import com.mangotv.app.ui.theme.MangoTvTheme
import java.io.File
import java.time.Duration
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The pages themselves, on their own view models: Movies, TV Shows and My List in both layouts, with the keys of a remote. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class WallPagesTest {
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

    /** An addon whose titles of a genre come when [gate] opens. */
    private inner class Addon : CatalogProvider {
        override val id = "addon"
        override val name = "Addon"
        var gate: CompletableDeferred<Unit>? = null
        var broken = false
        override fun getHomeSections() = emptyFlow<List<HomeSection>>()
        override suspend fun getDetails(type: ContentType, id: String): Content? = null
        override suspend fun getStreams(type: ContentType, id: String, season: Int?, episode: Int?): List<Stream> = emptyList()
        override suspend fun getSectionsByType(type: ContentType, genre: String?): List<HomeSection> {
            gate?.await()
            if (broken) error("down")
            return listOf(HomeSection("all", "All", known.map { it.copy(type = type) }.filter { genre == null || it.genres.first().name == genre }))
        }
        override suspend fun getAvailableGenres(): List<String> = emptyList()
        override suspend fun getGenreSection(genre: String): HomeSection? = null
        override suspend fun search(query: String, onPartial: ((List<Content>) -> Unit)?): List<Content> = emptyList()
        override suspend fun getMoreItemsByType(type: ContentType, page: Int, genre: String?): List<Content> = emptyList()
        override suspend fun getMoreGenreItems(genre: String, page: Int): List<Content> = emptyList()
    }

    private val addon = Addon()
    private val opened = mutableListOf<String>()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MangoTvApplication
    private val container get() = app.container

    // made here: Android's own factory keeps the first test's application for all of them
    private val movies by lazy { MoviesViewModel(app) }
    private val shows by lazy { TvShowsViewModel(app) }
    private val saved by lazy { MyListViewModel(app) }
    private val list get() = container.myListRepository

    /** The app itself puts its default addon and the saved list in place on its first start, a moment later: after that, only what a test asks for is there. */
    @Before
    fun startWithNothing() {
        list // (read from storage from the moment it is first asked for)
        var tries = 0
        while ((container.addonRepository.installedAddons.value.isEmpty() || ProviderRegistry.activeProviders().isEmpty()) && tries++ < 50) Thread.sleep(50)
        Thread.sleep(200)
        ProviderRegistry.replaceAll(emptyList())
        runBlocking { list.clear() }
    }

    @After
    fun leaveNothing() {
        container.layoutPreferencesRepository.set(LayoutChoice.MODERN)
        ProviderRegistry.unregister("addon")
        runBlocking { list.clear() }
    }

    private fun show(original: Boolean = false, page: @androidx.compose.runtime.Composable () -> Unit) {
        if (original) container.layoutPreferencesRepository.set(LayoutChoice.ORIGINAL)
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            if (input.inputMode == InputMode.Keyboard) MangoTvTheme { page() }
        }
        settle()
        arrive()
    }

    /** What was fetched or saved on another thread reaches the page. */
    private fun arrive() = repeat(4) {
        Thread.sleep(40)
        shadowOf(Looper.getMainLooper()).idle()
        settle()
    }

    private fun settle(millis: Long = 900) {
        rule.runOnUiThread { Snapshot.sendApplyNotifications() } // (with the test's own clock what a press changed is not told by itself)
        rule.mainClock.advanceTimeBy(millis)
        rule.waitForIdle()
    }

    private fun press(key: Key, times: Int = 1, settle: Long = 900) = repeat(times) {
        rule.onRoot().performKeyInput { pressKey(key) }
        settle(settle)
    }

    private fun focusIsOn(label: String) = rule.onNode(isFocused() and (hasText(label) or hasContentDescription(label) or hasAnyDescendant(hasText(label) or hasContentDescription(label))))
        .assertExists("focus is not on $label but on ${rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.Text) ?: it.config.getOrNull(SemanticsProperties.ContentDescription) }}")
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
    fun `TV Shows - a genre is fetched with the page still there, and its titles come in under it`() {
        ProviderRegistry.register(addon)
        show { TvShowsScreen(onNavigate = { opened += it }, viewModel = shows) }
        focusIsOn("TV Shows")
        rule.onNode(hasContentDescription("Cars")).assertExists()
        save("t1-tvshows")
        press(Key.DirectionDown)
        focusIsOn("All genres")
        addon.gate = CompletableDeferred()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertFalse("the last genre's titles are gone at once", rule.onAllNodes(hasContentDescription("Cars")).fetchSemanticsNodes().isNotEmpty())
        rule.runOnUiThread { addon.gate!!.complete(Unit) }
        arrive()
        val chosen = rule.onAllNodes(isFocused()).fetchSemanticsNodes().single()
        assertTrue(chosen.config.getOrNull(SemanticsProperties.Selected) == true)
    }

    @Test
    fun `an addon that is down says so, and Retry brings the titles`() {
        addon.broken = true
        ProviderRegistry.register(addon)
        show { MoviesScreen(onNavigate = { opened += it }, viewModel = movies) }
        press(Key.DirectionDown, 2)
        focusIsOn("Retry")
        save("t2-error")
        addon.broken = false
        press(Key.DirectionCenter)
        arrive()
        rule.onNode(hasContentDescription("Cars")).assertExists()
        focusIsOn("All genres")
    }

    @Test
    fun `without any addon there is a way to the addons`() {
        show { MoviesScreen(onNavigate = { opened += it }, viewModel = movies) }
        press(Key.DirectionDown)
        focusIsOn("Browse Addons")
        press(Key.DirectionUp)
        focusIsOn("Movies")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("settings"), opened)
    }

    @Test
    fun `My List has its two choices and four sorts, and says what to do while it is empty`() {
        runBlocking { known.take(8).forEach { list.toggle(it) } }
        assertEquals(8, list.items.value.size)
        list.markWatched(known[1])
        show { MyListScreen(onNavigate = { opened += it }, viewModel = saved) }
        focusIsOn("My List")
        press(Key.DirectionDown)
        focusIsOn("All")
        save("l1-mylist")
        press(Key.DirectionUp)
        focusIsOn("Recently Added")
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionDown, 2)
        focusIsOn("Dune") // A to Z
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        focusIsOn("Watched")
        press(Key.DirectionDown)
        focusIsOn("Inception")
        save("l2-watched")
        rule.runOnUiThread { list.toggleWatched(known[1]) }
        arrive()
        focusIsOn("Watched")
        rule.onNode(hasText("Nothing watched yet")).assertExists()
        save("l3-nothing-watched")
    }

    @Test
    fun `an empty My List leads to the movies`() {
        show { MyListScreen(onNavigate = { opened += it }, viewModel = saved) }
        rule.onNode(hasText("Newest")).assertDoesNotExist() // nothing to sort
        press(Key.DirectionDown, 2)
        focusIsOn("Browse Movies")
        save("l4-empty")
        press(Key.DirectionCenter)
        assertEquals(listOf("movies"), opened)
    }

    @Test
    fun `the original layout keeps its own pages`() {
        ProviderRegistry.register(addon)
        show(original = true) { MoviesScreen(onNavigate = { opened += it }, viewModel = movies) }
        rule.onNode(hasText("Sort by: Featured", substring = true) or hasText("Featured", substring = true)).assertExists()
        rule.onNode(hasText("Action")).assertDoesNotExist() // the genres are a list that opens, not a line
        rule.onNode(hasText("Cars")).assertExists() // names under the posters
        save("o1-original")
    }
}
