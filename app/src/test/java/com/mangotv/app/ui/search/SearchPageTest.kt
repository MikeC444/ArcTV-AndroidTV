package com.mangotv.app.ui.search

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.test.platform.app.InstrumentationRegistry
import coil.Coil
import coil.ImageLoader
import coil.map.Mapper
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.addon.StremioCatalogResponse
import com.mangotv.app.data.addon.toContent
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.provider.STREAMING_SERVICES
import com.mangotv.app.data.search.SearchSection
import com.mangotv.app.ui.components.CardActionsMenuOverlay
import com.mangotv.app.ui.components.CardActionsMenuState
import com.mangotv.app.ui.components.LocalCardActionsMenu
import com.mangotv.app.ui.theme.MangoTvTheme
import java.io.File
import java.security.MessageDigest
import java.time.Duration
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Search in the modern layout, moved around with the keys of a remote. Made-up titles, or real ones of a folder given with -PposterDir (then saved with -PscreenshotOut; a desktop render, not a TV's). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class SearchPageTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val folder = System.getProperty("poster.dir")?.let(::File)?.takeIf { File(it, "dune-movie.json").exists() }
    private val json = Json { ignoreUnknownKeys = true }
    private fun real(name: String): List<Content>? = folder?.let { json.decodeFromString(StremioCatalogResponse.serializer(), File(it, "$name.json").readText()).metas.map { m -> m.toContent("addon") } }
    private fun made(name: String, count: Int, type: ContentType = ContentType.MOVIE) = List(count) { Content("$name$it", type, "$name $it", "", null, null, year = 2000 + it, providerId = "addon") }

    private val movies = real("dune-movie") ?: (made("Dune", 14) + Content("again", ContentType.MOVIE, "Dune 3", "", null, null, year = 1984, providerId = "addon"))
    private val shows = real("dune-series") ?: made("Dunes", 3, ContentType.TV_SHOW)
    private val popular = SearchIdeas("Popular right now", (real("popular-movie")?.zip(real("popular-series")!!)?.flatMap { (a, b) -> listOf(b, a) } ?: made("Popular", 24)).take(24))

    private var state by mutableStateOf<SearchUiState>(SearchUiState.Idle)
    private var recents by mutableStateOf(listOf("the bear", "dune", "slow horses"))
    private var ideas by mutableStateOf<SearchIdeas?>(popular)
    private var services = STREAMING_SERVICES.take(10)
    private var onPage by mutableStateOf(true)
    private val opened = ArrayList<String>()
    private val typed = ArrayList<String>()
    private val submitted = ArrayList<String>()
    private val remembered = ArrayList<String>()
    private val menu = CardActionsMenuState()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MangoTvApplication
    private fun found(loading: Boolean = false) = SearchUiState.Results(movies, shows, loading, query = "dune")
    /** The results as the page puts them. */
    private val wall get() = com.mangotv.app.data.search.inOneList("dune", listOf(emptyList(), movies, shows))

    @Before
    fun clockAndPictures() {
        // The lists' look ahead weighs the test's clock against the real one, and spins until the first has caught up with the second
        SystemClock.setCurrentTimeMillis(System.nanoTime() / 1_000_000 + 600_000)
        if (folder != null) Coil.setImageLoader(
            ImageLoader.Builder(app).components {
                add(Mapper<String, File> { url, _ -> if (url.startsWith("https://")) File(folder, "img/" + MessageDigest.getInstance("MD5").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }) else null })
            }.build()
        )
    }

    @After
    fun leaveNothing() = Coil.reset()

    private fun open() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            if (input.inputMode == InputMode.Keyboard) MangoTvTheme {
                CompositionLocalProvider(LocalCardActionsMenu provides menu) {
                    Box(Modifier.fillMaxSize()) {
                        val pages = rememberSaveableStateHolder()
                        if (onPage) pages.SaveableStateProvider("search") {
                            SearchPageContent(
                                state, recents, services, ideas, onNavigate = { opened += it },
                                onType = { typed += it; if (it.isEmpty()) state = SearchUiState.Idle }, onSubmit = { submitted += it }, onRemember = { remembered += it },
                                onRemoveRecent = { recents = recents - it }, onClearRecents = { recents = emptyList() }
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
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(millis)
        rule.waitForIdle()
    }
    private fun press(key: Key, times: Int = 1) = repeat(times) {
        rule.onRoot().performKeyInput { pressKey(key) }
        settle()
        settle(300)
    }
    private fun change(what: () -> Unit) {
        rule.runOnUiThread { what() }
        settle()
        settle()
    }
    private fun leaveAndReturn() {
        change { onPage = false }
        change { onPage = true }
    }
    private fun type(what: String) {
        press(Key.DirectionCenter)
        rule.onNode(isFocused()).performTextInput(what)
        settle()
    }

    private fun on(label: String) = hasText(label) or hasContentDescription(label)
    private fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.Text) ?: it.config.getOrNull(SemanticsProperties.ContentDescription) }.toString()
    private fun focusIsOn(label: String) {
        rule.onNode(isFocused() and (on(label) or hasAnyDescendant(on(label))), useUnmergedTree = true).assertExists("focus is not on $label but on ${focused()}")
    }
    private fun exists(label: String) = rule.onAllNodes(on(label), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun x() = rule.onNode(isFocused()).getUnclippedBoundsInRoot().left.value
    private fun atField() = focusIsOn("Search movies and TV shows")

    /** The remote is on this title's name at the left, or its picture at the right. */
    private fun isOnName(title: Content) { focusIsOn(if (names().count { it.title.equals(title.title, true) } > 1 && title.year != null) "${title.title}, ${title.year}" else title.title); assertTrue("at the left", x() < 290f) }
    private fun isOnPicture(title: Content) { focusIsOn(title.title); assertTrue("at the right", x() > 290f); inSight() }
    private fun names() = wall.take(10)

    private fun inSight() {
        val at = rule.onNode(isFocused()).getUnclippedBoundsInRoot()
        assertTrue("${focused()} $at", at.top.value >= 60f && at.bottom.value <= 532f && at.left.value >= 48f && at.right.value <= 912f)
    }

    private fun save(name: String) {
        val base = System.getProperty("screenshot.out") ?: return
        val looper = shadowOf(Looper.getMainLooper())
        repeat(14) { Thread.sleep(60); looper.idleFor(Duration.ofMillis(60)); settle(60) }
        settle(2500)
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        repeat(3) {
            rule.runOnUiThread { view.invalidate(); view.draw(Canvas(bitmap)) }
            looper.idleFor(Duration.ofMillis(400)); settle(100)
        }
        bitmap.eraseColor(0)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        File("${base.removeSuffix(".png")}-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `before a search - the last ones, the services and what is popular`() {
        open()
        atField()
        save("start")
        press(Key.DirectionDown)
        focusIsOn("the bear")
        assertTrue(exists("Hold OK to remove one"))
        press(Key.DirectionDown, 3)
        focusIsOn("Clear recent searches")
        press(Key.DirectionDown)
        focusIsOn("Netflix")
        press(Key.DirectionCenter)
        assertEquals(listOf("streaming/netflix"), opened)
        leaveAndReturn()
        focusIsOn("Netflix")
        press(Key.DirectionDown, 12)
        focusIsOn(services.last().name)
        inSight()
        save("start-services")
        press(Key.DirectionRight)
        isOnPicture(popular.items[0])
        press(Key.DirectionLeft)
        focusIsOn(services.last().name)
        press(Key.DirectionUp, 14)
        atField()
        press(Key.DirectionUp)
        focusIsOn("Search")
        press(Key.DirectionDown)
        atField()
        press(Key.DirectionLeft)
        atField()
        press(Key.DirectionRight)
        isOnPicture(popular.items[0])
        press(Key.DirectionCenter)
        assertTrue(popular.items[0].id in opened.last())
        assertTrue("a title from Popular is no search", remembered.isEmpty())
        press(Key.DirectionUp)
        focusIsOn("Search")
    }

    @Test
    fun `a recent search - again, and one or all of them removed`() {
        open()
        press(Key.DirectionDown, 2)
        press(Key.Menu)
        assertEquals(listOf("the bear", "slow horses"), recents)
        focusIsOn("slow horses") // what is in its place
        press(Key.DirectionCenter)
        assertEquals(listOf("slow horses"), submitted)
        atField()
        change { state = SearchUiState.Searching }
        save("searching")
        atField()
        change { state = SearchUiState.Idle }
        press(Key.DirectionDown, 3)
        focusIsOn("Clear recent searches")
        press(Key.DirectionCenter)
        assertTrue(recents.isEmpty())
        assertFalse(exists("Recent"))
    }

    @Test
    fun `typing - the keyboard only on OK, and the field can be cleared`() {
        open()
        press(Key.DirectionRight)
        press(Key.DirectionLeft)
        assertTrue(typed.isEmpty())
        type("dune")
        assertEquals("dune", typed.last())
        change { state = found(loading = true) }
        atField()
        assertTrue(exists("Still checking other addons\u2026"))
        change { state = found() }
        assertFalse(exists("Still checking other addons\u2026"))
        save("typed")
        press(Key.DirectionRight)
        focusIsOn("Clear search")
        press(Key.DirectionRight)
        isOnPicture(wall[0])
        press(Key.DirectionLeft)
        isOnName(wall[0])
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals("", typed.last())
        atField()
        assertTrue(exists("Recent"))
    }

    @Test
    fun `results - names and pictures go together, and Back finds the same one`() {
        open()
        type("dune")
        change { state = found() }
        press(Key.DirectionDown)
        isOnName(wall[0])
        press(Key.DirectionDown, 4)
        isOnName(wall[4])
        save("name")
        press(Key.DirectionRight)
        isOnPicture(wall[4])
        press(Key.DirectionLeft)
        focusIsOn(wall[3].title) // the picture before it
        press(Key.DirectionLeft)
        isOnName(wall[3])
        press(Key.DirectionRight)
        press(Key.DirectionDown, 1)
        isOnPicture(wall[6])
        save("picture")
        press(Key.DirectionCenter)
        assertTrue(wall[6].id in opened.last())
        assertEquals(1, remembered.size)
        leaveAndReturn()
        isOnPicture(wall[6])
        press(Key.DirectionDown, 20)
        inSight()
        press(Key.DirectionRight, 3)
        isOnPicture(wall.last())
        press(Key.DirectionUp, 20)
        focusIsOn("Search")
        press(Key.DirectionDown, 14)
        isOnName(wall[9])
        inSight()
        press(Key.DirectionCenter)
        assertTrue(wall[9].id in opened.last())
        leaveAndReturn()
        isOnName(wall[9])
        // another search starts at its best match, though the picture the remote was on is in it too
        press(Key.DirectionUp, 10)
        change { state = found().copy(query = "dune 2") }
        press(Key.DirectionRight, 2)
        isOnPicture(com.mangotv.app.data.search.inOneList("dune 2", listOf(emptyList(), movies, shows))[0])
    }

    @Test
    fun `a slower addon puts a title elsewhere - the remote stays on it`() {
        val late = Content("late", ContentType.TV_SHOW, "Dune", "", null, null, year = 2030, providerId = "addon")
        state = found()
        open()
        val at = wall[2]
        press(Key.DirectionRight, 3)
        isOnPicture(at)
        change { state = found().copy(tvShows = listOf(late) + shows) }
        isOnPicture(at)
        change { state = found().copy(movies = movies - at, tvShows = shows - at) }
        assertTrue(focused(), x() > 290f)
        change { state = SearchUiState.Error("Couldn't reach your installed addons.") }
        atField()
    }

    @Test
    fun `a search that names a service has its own headings`() {
        val things = real("things-series")?.take(2) ?: made("Things", 2, ContentType.TV_SHOW)
        val others = (real("things-movie") ?: made("Other", 5)).take(5)
        open()
        type("stranger things netflix")
        val answer = SearchUiState.Results(others, things, query = "stranger things netflix", service = ServiceAnswer("netflix", "Netflix", listOf(SearchSection("On Netflix", things), SearchSection("Other matches", others)), credit = "Where to watch: JustWatch, through TMDB."))
        change { state = answer }
        assertTrue(exists("On Netflix") && exists("Other matches"))
        press(Key.DirectionRight, 3) // past the button that clears the field
        isOnPicture(things[1])
        press(Key.DirectionDown)
        isOnPicture(others[1])
        press(Key.DirectionDown)
        isOnPicture(others[4])
        press(Key.DirectionUp, 2)
        isOnPicture(things[1])
        press(Key.DirectionUp)
        focusIsOn("Search")
        // for the picture: divided as the server really answered
        val where = folder?.let { json.decodeFromString<Map<String, String>>(File(it, "things-where.json").readText()) } ?: return
        val (here, rest) = com.mangotv.app.data.search.inOneList("stranger things", listOf(emptyList(), real("things-movie")!!, real("things-series")!!)).partition { where[it.id] == "here" }
        change { state = answer.copy(service = ServiceAnswer("netflix", "Netflix", listOf(SearchSection("On Netflix", here), SearchSection("Other matches", rest)), credit = answer.service!!.credit)) }
        press(Key.DirectionDown)
        press(Key.DirectionRight, 2)
        isOnPicture(things[1]) // where it was last
        save("service")
    }

    @Test
    fun `everything on a service, with the way to its page after it`() {
        val on = popular.items.take(7)
        state = SearchUiState.Results(emptyList(), emptyList(), query = "netflix", service = ServiceAnswer("netflix", "Netflix", listOf(SearchSection("Netflix movies & TV shows", on)), hasPage = true))
        open()
        press(Key.DirectionRight)
        press(Key.DirectionDown, 3)
        focusIsOn("See everything on Netflix")
        inSight()
        press(Key.DirectionLeft)
        press(Key.DirectionRight)
        press(Key.DirectionDown, 3)
        press(Key.DirectionCenter)
        assertEquals("streaming/netflix", opened.last())
        leaveAndReturn()
        focusIsOn("See everything on Netflix")
        press(Key.DirectionUp)
        isOnPicture(on[6])
    }

    @Test
    fun `nothing found, nothing popular, and still looking`() {
        state = SearchUiState.NoResults("qwerty")
        ideas = null
        open()
        assertTrue(exists("No results") && exists("Popular right now"))
        press(Key.DirectionRight)
        atField()
        change { ideas = popular }
        save("nothing")
        press(Key.DirectionRight)
        isOnPicture(popular.items[0])
        change { ideas = SearchIdeas("", emptyList()) }
        atField()
        assertFalse(exists("Popular right now"))
        press(Key.DirectionDown)
        focusIsOn("the bear")
    }

    @Test
    fun `an anime addon that found nothing says so, and the menu of a picture`() {
        state = found().copy(animeAsked = 1, animeDone = true, movies = movies.take(2), tvShows = emptyList())
        open()
        assertTrue(exists("No anime matched \"dune\" in your anime addons."))
        press(Key.DirectionRight)
        press(Key.Menu)
        assertTrue(exists("View details"))
        press(Key.Menu)
        assertFalse(exists("View details"))
        assertTrue(x() > 290f)
    }
}
