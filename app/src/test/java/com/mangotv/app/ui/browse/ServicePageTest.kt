package com.mangotv.app.ui.browse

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
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import coil.Coil
import coil.ImageLoader
import coil.map.Mapper
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.layout.LayoutChoice
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.Genre
import com.mangotv.app.data.model.HomeSection
import com.mangotv.app.data.model.Stream
import com.mangotv.app.data.network.GroupTitleDto
import com.mangotv.app.data.network.GroupTitlesResponse
import com.mangotv.app.data.network.NewEpisodeDto
import com.mangotv.app.data.network.NewEpisodesResponse
import com.mangotv.app.data.provider.CatalogProvider
import com.mangotv.app.data.provider.ProviderRegistry
import com.mangotv.app.data.streaming.ServiceGroupsRepository
import com.mangotv.app.ui.components.CardActionsMenuOverlay
import com.mangotv.app.ui.components.CardActionsMenuState
import com.mangotv.app.ui.components.LocalCardActionsMenu
import com.mangotv.app.ui.theme.MangoTvTheme
import java.io.File
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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

/**
 * A streaming service's page, moved around with the keys of a remote. The titles are made up, or the real ones of a folder given with -PposterDir (then with
 * their pictures, and saved with -PscreenshotOut; a desktop render, not a TV's).
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class ServicePageTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val folder = System.getProperty("poster.dir")?.let(::File)?.takeIf { File(it, "disney-pixar-MOVIE.json").exists() }
    private val json = Json { ignoreUnknownKeys = true }

    private fun title(id: String, name: String, type: ContentType) = Content(id = id, type = type, title = name, description = "", posterUrl = null, backdropUrl = null, providerId = "addon", genres = listOf(Genre("drama", "Drama")))
    private fun real(service: String, kind: String, type: ContentType): List<Content>? = folder?.let { File(it, "$service-wall-$kind.json") }?.takeIf { it.exists() }?.let { file ->
        json.parseToJsonElement(file.readText()).jsonObject["metas"]!!.jsonArray.take(12).map { it as JsonObject }.map { m ->
            val id = m["id"]!!.jsonPrimitive.content
            title(id, m["name"]!!.jsonPrimitive.content, type).copy(posterUrl = m["poster"]?.jsonPrimitive?.content)
        }
    }

    private inner class Addon(val service: String) : CatalogProvider {
        override val id = "addon"
        override val name = "Addon"
        var films = real(service, "movie", ContentType.MOVIE) ?: List(12) { title("m$it", "Film $it", ContentType.MOVIE) }
        var shows = real(service, "series", ContentType.TV_SHOW) ?: List(12) { title("s$it", "Show $it", ContentType.TV_SHOW) }
        var broken = false
        var pages = 0
        override fun getHomeSections() = emptyFlow<List<HomeSection>>()
        override fun streamingServices() = listOf(service)
        override suspend fun getServiceItems(service: String): List<Content> = if (broken) error("down") else interleaveTwo(films, shows)
        override suspend fun getMoreServiceItems(page: Int, service: String): List<Content> {
            pages++
            return if (page > 2) emptyList() else List(6) { title("more$page-$it", "More $page-$it", if (page == 2) ContentType.MOVIE else ContentType.TV_SHOW) }
        }
        override suspend fun getDetails(type: ContentType, id: String): Content? = null
        override suspend fun getStreams(type: ContentType, id: String, season: Int?, episode: Int?): List<Stream> = emptyList()
        override suspend fun getSectionsByType(type: ContentType, genre: String?): List<HomeSection> = emptyList()
        override suspend fun getAvailableGenres(): List<String> = emptyList()
        override suspend fun getGenreSection(genre: String): HomeSection? = null
        override suspend fun search(query: String, onPartial: ((List<Content>) -> Unit)?): List<Content> = emptyList()
        override suspend fun getMoreItemsByType(type: ContentType, page: Int, genre: String?): List<Content> = emptyList()
        override suspend fun getMoreGenreItems(genre: String, page: Int): List<Content> = emptyList()
    }

    private val today = LocalDate.now()
    private fun madeUp(service: String): NewEpisodesResponse {
        val monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val days = if (service == "hulu") List(5) { today.minusDays(it.toLong()) } else List(7) { monday.plusDays(it.toLong()) }.filter { it.dayOfWeek != skipped }
        return NewEpisodesResponse(true, days.flatMapIndexed { d, day ->
            List(if (d == 0) 7 else 2) { NewEpisodeDto("e$d-$it", "Series $d-$it", season = 1, number = it + 1, airs = day.atTime(0, 1).atZone(java.time.ZoneId.systemDefault()).toInstant().toString(), weight = 90 - it) }
        })
    }

    /** A day without anything new that is not today. */
    private val skipped = if (today.dayOfWeek == DayOfWeek.THURSDAY) DayOfWeek.WEDNESDAY else DayOfWeek.THURSDAY

    private var gate: CompletableDeferred<Unit>? = null
    private var groupsDown = false
    private val groupPages = mutableListOf<String>()
    private val groups = ServiceGroupsRepository(
        askEpisodes = { service, _ -> folder?.let { json.decodeFromString(NewEpisodesResponse.serializer(), File(it, "$service-episodes.json").readText()) } ?: madeUp(service) }
    ) { service, group, type, page ->
        gate?.await()
        groupPages += "$group ${type.name} $page"
        if (groupsDown) error("down")
        folder?.let { File(it, "$service-$group-${type.name}.json") }?.takeIf { it.exists() }?.let { json.decodeFromString(GroupTitlesResponse.serializer(), it.readText()).copy(totalPages = 1) }
            ?: GroupTitlesResponse(true, List(10) { GroupTitleDto("$group-${type.name}-$page-$it", type.name, "$group ${type.name.take(1)}$page-$it", 2020, overview = "What it is about.", genres = listOf("Drama"), seasons = 5 + it) }, page, 2)
    }

    private lateinit var addon: Addon
    private lateinit var titles: StreamingViewModel
    private lateinit var page: ServicePageViewModel
    private var onPage by mutableStateOf(true)
    private val opened = mutableListOf<String>()
    private val menu = CardActionsMenuState()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MangoTvApplication
    private val container get() = app.container

    @Before
    fun startWithNothing() {
        // The lists' look ahead weighs the test's clock against the real one, and spins until the first has caught up with the second
        SystemClock.setCurrentTimeMillis(System.nanoTime() / 1_000_000 + 600_000)
        if (folder != null) Coil.setImageLoader(
            ImageLoader.Builder(app).components {
                add(Mapper<String, File> { url, _ -> if (url.startsWith("https://")) File(folder, "img/" + MessageDigest.getInstance("MD5").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }) else null })
            }.build()
        )
        var tries = 0
        while ((container.addonRepository.installedAddons.value.isEmpty() || ProviderRegistry.activeProviders().isEmpty()) && tries++ < 50) Thread.sleep(50)
        Thread.sleep(200)
        ProviderRegistry.replaceAll(emptyList())
    }

    @After
    fun leaveNothing() {
        titles.viewModelScope.cancel()
        page.viewModelScope.cancel()
        container.layoutPreferencesRepository.set(LayoutChoice.MODERN)
        ProviderRegistry.unregister("addon")
        StreamingViewModel.topTenCache.clear()
        Coil.reset()
    }

    private fun show(service: String, name: String, original: Boolean = false, before: () -> Unit = {}) {
        if (original) container.layoutPreferencesRepository.set(LayoutChoice.ORIGINAL)
        addon = Addon(service)
        before()
        ProviderRegistry.register(addon)
        titles = StreamingViewModel(app, SavedStateHandle(mapOf("service" to service)))
        page = ServicePageViewModel(app, SavedStateHandle(mapOf("service" to service)), groups)
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            if (input.inputMode == InputMode.Keyboard) MangoTvTheme {
                CompositionLocalProvider(LocalCardActionsMenu provides menu) {
                    Box(Modifier.fillMaxSize()) {
                        // as the app's navigation does it: a page that is left keeps only what was saved
                        val pages = rememberSaveableStateHolder()
                        if (onPage) pages.SaveableStateProvider("service") {
                            if (original) StreamingScreen({ opened += it }, { "play" }, titles) else ServicePage(name, { opened += it }, { "play/${it.id}" }, titles, page)
                        }
                        val c = container
                        CardActionsMenuOverlay(menu, c.myListRepository, c.continueWatchingSyncRepository, c.guestGate, c.feedbackRepository, c.plusRepository, c.pickedStateRepository, onNavigate = { opened += it }, resolvePlayRoute = { "play/${it.id}" })
                    }
                }
            }
        }
        settle()
        arrive()
    }

    /** What was fetched on another thread reaches the page. */
    private fun arrive() = repeat(4) {
        Thread.sleep(40)
        shadowOf(Looper.getMainLooper()).idle()
        settle(300)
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

    private fun leaveAndReturn() {
        rule.runOnUiThread { onPage = false }
        settle()
        rule.runOnUiThread { onPage = true }
        settle()
        settle()
    }

    private fun on(label: String) = hasText(label) or hasContentDescription(label)
    private fun focusIsOn(label: String) = rule.onNode(isFocused() and (on(label) or hasAnyDescendant(on(label))), useUnmergedTree = true)
        .assertExists("focus is not on $label but on ${rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.Text) ?: it.config.getOrNull(SemanticsProperties.ContentDescription) }}")
    private fun focusedName() = rule.onNode(isFocused()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
    private fun exists(label: String) = rule.onAllNodes(on(label), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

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
        File("${base.removeSuffix(".png")}$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val first get() = addon.films.first().title

    @Test
    fun `Disney - the brands, a chosen one's titles, and back to where the remote was`() {
        show("disney", "Disney+")
        focusIsOn("All")
        save("s-disney")
        assertTrue(exists("Everything on Disney+"))
        press(Key.DirectionRight, 3)
        focusIsOn("Featured") // the choices and the sort are one line
        press(Key.DirectionLeft)
        press(Key.DirectionDown)
        focusIsOn("Disney")
        press(Key.DirectionLeft)
        focusIsOn("Disney")
        press(Key.DirectionRight)
        focusIsOn("Pixar")
        press(Key.DirectionCenter)
        arrive()
        focusIsOn("Pixar")
        assertTrue(exists("Pixar on Disney+"))
        assertFalse(exists(first))
        save("s-disney-pixar")
        press(Key.DirectionDown)
        val film = if (folder == null) "pixar M1-0" else "Toy Story 5"
        if (folder == null) focusIsOn(film)
        save("s-disney-pixar-wall")
        press(Key.DirectionUp)
        focusIsOn("Pixar")
        leaveAndReturn() // as after a title
        focusIsOn("Pixar")
        assertTrue(exists("Pixar on Disney+"))
        press(Key.DirectionCenter)
        arrive()
        assertTrue(exists("Everything on Disney+"))
        press(Key.DirectionDown)
        focusIsOn(first)
        save("s-disney-wall")
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        leaveAndReturn()
        focusIsOn(interleaveTwo(addon.films, addon.shows)[7].title)
        press(Key.DirectionUp, 3)
        focusIsOn("All")
        press(Key.DirectionUp)
        focusIsOn("Home")
        press(Key.DirectionDown)
        focusIsOn("All")
    }

    @Test
    fun `only films - and pages without any are passed over until there is one`() {
        show("disney", "Disney+") { addon.films = emptyList() }
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        arrive()
        assertTrue(exists("Movies on Disney+"))
        assertTrue("$addon", exists("More 2-0")) // the first page more had only series
        assertFalse(exists("More 1-0"))
        press(Key.DirectionDown, 2)
        focusIsOn("More 2-0")
        leaveAndReturn()
        focusIsOn("More 2-0")
        assertTrue(exists("Movies on Disney+"))
    }

    @Test
    fun `HBO Max - see all is above the row, and the row is only for series`() {
        show("max", "HBO Max")
        save("s-max")
        press(Key.DirectionDown)
        val item = if (folder == null) "originals T1-0" else "Game of Thrones"
        focusIsOn(item)
        press(Key.DirectionCenter)
        assertTrue(opened.single().startsWith("detail/addon/TV_SHOW/"))
        press(Key.DirectionRight, 3)
        focusIsOn("DC")
        save("s-max-dc")
        press(Key.DirectionUp)
        focusIsOn("See all")
        press(Key.DirectionCenter)
        arrive()
        focusIsOn("Show everything")
        assertFalse(exists("Everything on HBO Max"))
        press(Key.DirectionDown)
        focusIsOn("DC")
        press(Key.DirectionUp, 2)
        focusIsOn("All")
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        arrive()
        assertFalse(exists("See all"))
        assertFalse(exists("DC"))
    }

    @Test
    fun `a title in the row has the same menu as a poster`() {
        show("max", "HBO Max")
        press(Key.DirectionDown)
        press(Key.Menu)
        save("s-menu")
        focusIsOn("Play")
        rule.runOnUiThread { menu.dismiss() }
        settle()
        focusIsOn(if (folder == null) "originals T1-0" else "Game of Thrones")
    }

    @Test
    fun `Prime - the list shows what the remote is on, and it moves on by itself until it is used`() {
        show("prime", "Prime Video")
        save("s-prime")
        val titles = if (folder == null) List(4) { "originals T1-$it" } else json.decodeFromString(GroupTitlesResponse.serializer(), File(folder, "prime-originals-TV_SHOW.json").readText()).items.take(4).map { it.title }
        fun selected() = titles.indices.single { i -> rule.onAllNodes(hasText(titles[i])).fetchSemanticsNodes().any { it.config.getOrNull(SemanticsProperties.Selected) == true } }
        if (System.getProperty("screenshot.out") == null) {
            assertEquals(0, selected())
            settle(8500)
            assertEquals(1, selected())
        }
        val before = selected()
        press(Key.DirectionDown)
        focusIsOn("Play")
        settle(9000)
        assertEquals("it stays once the remote is there", before, selected())
        save("s-prime-play")
        press(Key.DirectionRight)
        focusIsOn("More info")
        press(Key.DirectionRight)
        focusIsOn(titles[before])
        press(if (before == 3) Key.DirectionUp else Key.DirectionDown)
        val next = if (before == 3) 2 else before + 1
        focusIsOn(titles[next])
        assertEquals(next, selected())
        save("s-prime-list")
        press(Key.DirectionCenter)
        assertTrue(opened.last().startsWith("detail/"))
        leaveAndReturn()
        focusIsOn(titles[next])
        press(Key.DirectionLeft)
        focusIsOn("Play")
        press(Key.DirectionCenter)
        assertTrue(opened.last().startsWith("play/"))
        press(Key.DirectionDown)
        focusIsOn(first)
        press(Key.DirectionUp)
        focusIsOn("Play")
        press(Key.DirectionUp)
        focusIsOn("See all")
    }

    @Test
    fun `Apple - left and right turn the pictures around and around`() {
        show("apple", "Apple TV+")
        val titles = if (folder == null) List(8) { "originals T1-$it" } else json.decodeFromString(GroupTitlesResponse.serializer(), File(folder, "apple-originals-TV_SHOW.json").readText()).items.take(8).map { it.title }
        press(Key.DirectionDown)
        val at = titles.indexOf(focusedName()) // it has gone on by itself since the page came
        assertTrue(focusedName(), at >= 0)
        if (folder != null) return save("s-apple")
        press(Key.DirectionLeft)
        focusIsOn(titles[(at + 7) % 8])
        press(Key.DirectionRight, 2)
        focusIsOn(titles[(at + 1) % 8])
        leaveAndReturn()
        focusIsOn(titles[(at + 1) % 8])
        press(Key.DirectionRight, 8)
        focusIsOn(titles[(at + 1) % 8])
        press(Key.DirectionDown)
        focusIsOn(first)
        save("s-apple-wall")
    }

    @Test
    fun `Apple - down from the pictures the page goes up in one movement, and not back`() {
        show("apple", "Apple TV+")
        press(Key.DirectionDown)
        fun heading() = rule.onAllNodes(hasText("Everything on Apple TV+")).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        val on = ArrayList<Float?>()
        repeat(80) {
            settle(16)
            on += heading()
        }
        focusIsOn(first)
        assertTrue("the heading is always there: $on", on.none { it == null })
        assertTrue("only ever up: $on", on.filterNotNull().zipWithNext().all { (before, after) -> after <= before + 0.5f })
        assertTrue("and not all at once: $on", on.filterNotNull().zipWithNext().all { (before, after) -> before - after < 400f })
    }

    @Test
    fun `up to the first posters the page glides, as between the others`() {
        show("apple", "Apple TV+")
        /** How far down the page a poster or the heading is; null when it is not laid out. */
        fun down(label: String) = rule.onAllNodes(on(label)).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y
        val beside = interleaveTwo(addon.films, addon.shows)[1].title // (the one with the remote changes size)
        fun up(times: Int, between: Long) {
            press(Key.DirectionDown, 1 + times)
            val seen = arrayListOf(down(beside))
            repeat(times) { n ->
                rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
                repeat((if (n == times - 1) 1200 else between).toInt() / 16) {
                    settle(16)
                    seen += down(beside)
                }
            }
            focusIsOn(first)
            // (above that it is wholly out of sight)
            val steps = seen.filterNotNull().filter { it > -300f }.zipWithNext { before, after -> after - before }
            assertTrue("only ever down, $times presses: $seen", steps.all { it >= -1f })
            assertTrue("and never a jump, $times presses: $seen", steps.all { it < 110f })
            val heading = down("Everything on Apple TV+")!!
            assertTrue("the heading is under the top bar: $heading", heading in 130f..160f)
            press(Key.DirectionUp)
        }
        press(Key.DirectionDown)
        up(times = 1, between = 0)
        up(times = 2, between = 1200)
        up(times = 3, between = 130)
    }

    @Test
    fun `Apple - the pictures go on by themselves, and wait longer after a press`() {
        show("apple", "Apple TV+")
        val titles = List(8) { "originals T1-$it" }
        if (folder != null) return
        press(Key.DirectionDown)
        do press(Key.DirectionRight) while (focusedName() != titles[0])
        settle(5000)
        focusIsOn(titles[0])
        settle(3000)
        focusIsOn(titles[1])
        settle(3100)
        focusIsOn(titles[2])
        rule.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        settle(700)
        rule.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        settle()
        assertTrue("its menu is open", menu.target != null)
        settle(9000)
        assertEquals("it waits under its menu", titles[2], menu.target?.title)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        focusIsOn(titles[2])
        settle(3100)
        focusIsOn(titles[3])
        press(Key.DirectionCenter)
        assertTrue(opened.last(), opened.last().startsWith("detail/"))
    }

    @Test
    fun `Crunchyroll - the days, what comes on each, and all of a day's`() {
        show("crunchyroll", "Crunchyroll")
        save("s-crunchyroll")
        assertTrue(exists("Air times from TVmaze"))
        press(Key.DirectionDown)
        focusIsOn("Today")
        if (folder != null) {
            press(Key.DirectionLeft)
            press(Key.DirectionCenter)
            press(Key.DirectionDown)
            save("s-crunchyroll-day")
            return
        }
        assertTrue(exists("Nothing new"))
        press(Key.DirectionLeft, 7)
        focusIsOn(DayOfWeek.MONDAY.getDisplayName(TextStyle.SHORT, Locale.getDefault()).takeIf { today.dayOfWeek != DayOfWeek.MONDAY } ?: "Today")
        press(Key.DirectionDown)
        focusIsOn("Series 0-0")
        press(Key.DirectionRight)
        focusIsOn("Series 1-0")
        press(Key.DirectionUp, 1)
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        assertTrue(exists("Series 0-1"))
        assertFalse(exists("Series 1-0"))
        press(Key.DirectionDown)
        focusIsOn("Series 0-0")
        press(Key.DirectionRight, 6)
        focusIsOn("Series 0-6")
        leaveAndReturn()
        focusIsOn("Series 0-6")
        press(Key.DirectionDown)
        focusIsOn(first)
        press(Key.DirectionUp)
        focusIsOn("Series 0-6")
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        assertTrue(exists("Series 1-0"))
        press(Key.DirectionUp)
        focusIsOn("All")
    }

    @Test
    fun `Hulu - a line that slides`() {
        show("hulu", "Hulu")
        press(Key.DirectionDown)
        save("s-hulu")
        press(Key.DirectionRight, 5)
        if (folder == null) focusIsOn("Series 1-1")
        leaveAndReturn()
        if (folder == null) focusIsOn("Series 1-1")
        press(Key.DirectionDown)
        focusIsOn(first)
    }

    @Test
    fun `Peacock - box sets`() {
        show("peacock", "Peacock")
        press(Key.DirectionDown)
        save("s-peacock")
        press(Key.DirectionRight, 9)
        save("s-peacock-end")
        press(Key.DirectionRight)
        if (folder == null) focusIsOn("comfort T1-9, 14 seasons")
        press(Key.DirectionUp)
        focusIsOn("All")
    }

    @Test
    fun `Paramount's universes`() {
        show("paramount", "Paramount+")
        save("s-paramount")
        press(Key.DirectionDown)
        focusIsOn("Star Trek")
    }

    @Test
    fun `iPlayer's channels`() {
        show("iplayer", "BBC iPlayer")
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        arrive()
        focusIsOn("BBC Two")
        assertTrue(exists("BBC Two on BBC iPlayer"))
        save("s-iplayer")
    }

    @Test
    fun `Shudder's fears`() {
        show("shudder", "Shudder")
        press(Key.DirectionDown)
        focusIsOn("Slashers")
        save("s-shudder")
    }

    @Test
    fun `Netflix opens with its Top 10, whose titles are not in the wall as well`() {
        show("netflix", "Netflix") { StreamingViewModel.topTenCache["netflix:${Locale.getDefault().country.ifEmpty { "US" }}:"] = interleaveTwo(addon.shows, addon.films).drop(6).take(10) }
        val ten = interleaveTwo(addon.shows, addon.films).drop(6).take(10).map { it.title }
        save("s-netflix")
        assertTrue(exists("Top 10 Today"))
        press(Key.DirectionDown)
        focusIsOn(ten[0])
        press(Key.DirectionRight, 9)
        focusIsOn(ten[9])
        press(Key.DirectionRight)
        focusIsOn(ten[9])
        press(Key.DirectionDown)
        focusIsOn(first)
        save("s-netflix-wall")
        press(Key.DirectionUp)
        focusIsOn(ten[9])
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        arrive()
        assertFalse(exists("Top 10 Today"))
        assertTrue(exists("Movies on Netflix"))
        press(Key.DirectionDown)
        focusIsOn(first)
        // the Top 10's films are in the wall now
        assertTrue(exists(addon.films[3].title))
    }

    @Test
    fun `a service without a row of its own, an addon that is down, and Retry`() {
        show("britbox", "BritBox") { addon.broken = true }
        press(Key.DirectionDown)
        focusIsOn("Retry")
        addon.broken = false
        press(Key.DirectionCenter)
        arrive()
        focusIsOn("All")
        press(Key.DirectionDown)
        focusIsOn(first)
        press(Key.DirectionUp)
        focusIsOn("All")
        save("s-britbox")
    }

    @Test
    fun `a row that cannot be had is left out, and a list that cannot says so`() {
        gate = CompletableDeferred()
        show("disney", "Disney+")
        press(Key.DirectionDown)
        focusIsOn(first) // while it is on its way it is passed over
        press(Key.DirectionUp)
        focusIsOn("All")
        groupsDown = true
        rule.runOnUiThread { gate!!.complete(Unit) }
        arrive()
        assertFalse(exists("Explore the brands"))
        press(Key.DirectionDown)
        focusIsOn(first)
    }

    @Test
    fun `a chosen list that cannot be had can be asked for again`() {
        show("prime", "Prime Video")
        press(Key.DirectionDown)
        press(Key.DirectionUp)
        focusIsOn("See all")
        groupsDown = true
        val films = groupPages.count { it.contains("MOVIE") }
        // (its series are kept already, so the list is there without its films)
        press(Key.DirectionCenter)
        arrive()
        assertTrue(groupPages.count { it.contains("MOVIE") } > films)
        assertTrue(exists("Amazon Originals"))
    }

    @Test
    fun `everything in the row is on the screen while the remote is in it`() {
        show("apple", "Apple TV+")
        press(Key.DirectionDown)
        val at = rule.onNode(isFocused()).getUnclippedBoundsInRoot()
        assertTrue("$at", at.top > 72.dp && at.bottom < 520.dp)
    }

    @Test
    fun `the original layout keeps its own page`() {
        show("disney", "Disney+", original = true)
        assertFalse(exists("Explore the brands"))
        assertFalse(exists("Everything on Disney+"))
        assertTrue(exists("Disney+"))
        save("s-original")
    }

    @Test
    fun `the app can make the page's view model by itself`() {
        show("disney", "Disney+")
        // what Android's own factory looks for
        val made = ServicePageViewModel::class.java.getConstructor(android.app.Application::class.java, SavedStateHandle::class.java).newInstance(app, SavedStateHandle(mapOf("service" to "netflix")))
        assertEquals(ServiceRow.None, made.row.value)
        made.viewModelScope.cancel()
    }
}
