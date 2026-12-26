package com.mangotv.app.ui.detail

import org.junit.Assert.assertNull
import com.mangotv.app.ui.home.HomeTrailers
import com.mangotv.app.data.trailer.TrailerPlayer
import android.webkit.WebView
import android.view.ViewGroup
import android.view.View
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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.platform.app.InstrumentationRegistry
import coil.Coil
import coil.ImageLoader
import coil.map.Mapper
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.addon.StremioMetaResponse
import com.mangotv.app.data.addon.toContent
import com.mangotv.app.data.history.ContinueWatchingEntry
import com.mangotv.app.data.history.EpisodeStatus
import com.mangotv.app.data.history.episodeKey
import com.mangotv.app.data.model.CastMember
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.Episode
import com.mangotv.app.data.model.Genre
import com.mangotv.app.data.model.Season
import com.mangotv.app.data.network.CastResponse
import com.mangotv.app.data.network.SimilarTitlesResponse
import com.mangotv.app.data.recommend.Feedback
import com.mangotv.app.data.similar.toContent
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
import org.junit.Assert.assertSame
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
 * A title's page in the modern layout, moved around with the keys of a remote. The titles are made up, or the real ones of a folder given with -PposterDir (then
 * with their pictures, and saved with -PscreenshotOut; a desktop render, not a TV's).
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class TitlePageTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val folder = System.getProperty("poster.dir")?.let(::File)?.takeIf { File(it, "tt0903747-cast.json").exists() }
    private val json = Json { ignoreUnknownKeys = true }

    private fun real(id: String): Content? = folder?.let { dir ->
        val cast = json.decodeFromString(CastResponse.serializer(), File(dir, "$id-cast.json").readText()).cast.map { CastMember(it.name, it.character, it.photo) }
        json.decodeFromString(StremioMetaResponse.serializer(), File(dir, "$id.json").readText()).meta!!.toContent("addon").copy(cast = cast)
    }
    private fun realSimilar(id: String): List<Content>? = folder?.let { json.decodeFromString(SimilarTitlesResponse.serializer(), File(it, "$id-similar.json").readText()).items.mapNotNull { t -> t.toContent("addon") } }

    private fun people(count: Int) = List(count) { CastMember("Person $it", "Part $it", null) }
    private fun madeSeason(number: Int, count: Int) = Season(number, if (number == 0) "Specials" else "Season $number", List(count) { Episode("s$number-e${it + 1}", number, it + 1, "Name $number-${it + 1}", "What happens in it.", null, 45) })
    private val film = real("tt0114709") ?: Content("film", ContentType.MOVIE, "A Film", "A film about something.", null, null, year = 1995, runtimeMinutes = 81, rating = 8.3, ageRating = "PG", genres = listOf(Genre("a", "Animation")), cast = people(6), providerId = "addon")
    private val show = real("tt0903747") ?: Content("show", ContentType.TV_SHOW, "A Show", "A show about something.", null, null, year = 2008, rating = 9.5, genres = listOf(Genre("d", "Drama")), cast = people(6), seasons = listOf(madeSeason(1, 7), madeSeason(2, 13), madeSeason(3, 4)), providerId = "addon")
    private val alike = List(8) { Content("like$it", ContentType.MOVIE, "Alike $it", "", null, null, year = 2000 + it, providerId = "addon") }

    private var content by mutableStateOf(film)
    private var similar by mutableStateOf<List<Content>?>(alike)
    private var statuses by mutableStateOf<Map<String, EpisodeStatus>>(emptyMap())
    private var resume by mutableStateOf<ContinueWatchingEntry?>(null)
    private var inList by mutableStateOf(false)
    private var said by mutableStateOf<Feedback?>(null)
    private var plus = true
    private var onPage by mutableStateOf(true)
    private var trailers by mutableStateOf<HomeTrailers?>(null)
    private val opened = ArrayList<String>()
    private val done = ArrayList<String>()
    private val streams = HashMap<String, String>()
    private val menu = CardActionsMenuState()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MangoTvApplication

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

    private fun open(title: Content, like: List<Content>? = null, wait: Boolean = false) {
        content = title
        similar = if (wait) null else like ?: realSimilar(title.id) ?: alike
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
                        if (onPage) pages.SaveableStateProvider("title") {
                            TitlePage(
                                content = content, similar = similar, onNavigate = { opened += it }, isInMyList = inList, onToggleMyList = { inList = !inList },
                                onToggleWatched = { content = content.copy(watched = !content.watched) }, feedback = said, hasPlus = plus, plusAskEligible = !plus,
                                onFeedback = { said = if (said == it) null else it }, resumeEntry = resume, episodeStatuses = statuses,
                                onSetEpisodeWatched = { e, watched -> mark(listOf(e), watched) }, onSetSeasonWatched = { s, watched -> mark(s.episodes, watched) },
                                lastStreamIdFor = { s, e -> streams["$s:$e"] }, onTrailer = { done += "trailer" }, trailerReady = true,
                                releaseDateState = if (content.type == ContentType.MOVIE) ReleaseDateState.Found("1995-11-22") else ReleaseDateState.NotFound,
                                trailers = trailers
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

    private fun mark(episodes: List<Episode>, watched: Boolean) {
        val keys = episodes.map { episodeKey(it.seasonNumber, it.episodeNumber) }
        statuses = if (watched) statuses + keys.associateWith { EpisodeStatus(true, 1f) } else statuses - keys.toSet()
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

    private fun on(label: String) = hasText(label) or hasContentDescription(label)
    private fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.Text) ?: it.config.getOrNull(SemanticsProperties.ContentDescription) }.toString()
    private fun focusIsOn(label: String) {
        rule.onNode(isFocused() and (on(label) or hasAnyDescendant(on(label))), useUnmergedTree = true).assertExists("focus is not on $label but on ${focused()}")
    }
    private fun focusIsOnEpisode(episode: Episode, more: String = "") = focusIsOn("Play episode ${episode.episodeNumber}: ${episode.title}$more")
    private fun exists(label: String) = rule.onAllNodes(on(label), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** All of what the remote is on can be seen: under the top bar, and above the foot of the screen. */
    private fun inSight() {
        val at = rule.onNode(isFocused()).getUnclippedBoundsInRoot()
        assertTrue("${focused()} $at", at.top.value >= 60f && at.bottom.value <= 532f && at.left.value >= 28f && at.right.value <= 912f)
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

    private val regular get() = show.seasons.filter { it.seasonNumber > 0 }

    @Test
    fun `a film - the menu, its cast, and what is like it`() {
        open(film)
        focusIsOn("Play")
        assertTrue(exists("Movie  •  1h 21m  •  Nov 22, 1995"))
        save("film")
        press(Key.DirectionLeft)
        focusIsOn("Play")
        press(Key.DirectionDown)
        focusIsOn("Trailer")
        press(Key.DirectionCenter)
        assertEquals(listOf("trailer"), done)
        press(Key.DirectionDown)
        focusIsOn("Add to My List")
        press(Key.DirectionCenter)
        focusIsOn("Remove from My List")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        focusIsOn("Remove from Watched")
        assertEquals("only the heading: a film's are one step to the right", 1, rule.onAllNodesWithText("More like this").fetchSemanticsNodes().size)
        press(Key.DirectionDown)
        focusIsOn("Like")
        press(Key.DirectionRight)
        focusIsOn("Not for me")
        press(Key.DirectionCenter)
        assertEquals(Feedback.DISLIKE, said)
        press(Key.DirectionDown)
        focusIsOn("${film.cast[0].name}, ${film.cast[0].role}")
        inSight()
        save("film-cast")
        press(Key.DirectionRight, 2)
        focusIsOn("${film.cast[2].name}, ${film.cast[2].role}")
        press(Key.DirectionDown)
        focusIsOn("${film.cast[2].name}, ${film.cast[2].role}")
        press(Key.DirectionUp)
        focusIsOn("Like")
        press(Key.DirectionDown)
        focusIsOn("${film.cast[2].name}, ${film.cast[2].role}") // where it was
        press(Key.DirectionRight, film.cast.size - 3)
        focusIsOn("${film.cast.last().name}, ${film.cast.last().role}")
        inSight()
        press(Key.DirectionRight)
        focusIsOn(similar!![0].title) // on from the last of the cast
        press(Key.DirectionLeft)
        focusIsOn("${film.cast.last().name}, ${film.cast.last().role}")
        press(Key.DirectionUp, 6)
        focusIsOn("Home")
        press(Key.DirectionDown)
        focusIsOn("Play")
    }

    @Test
    fun `more like it - along, down, a title and back, and its menu`() {
        open(film)
        val titles = similar!!
        press(Key.DirectionDown, 2)
        press(Key.DirectionRight)
        focusIsOn(titles[0].title)
        inSight()
        save("film-like")
        press(Key.DirectionRight, 4)
        focusIsOn(titles[2].title) // no further
        press(Key.DirectionDown)
        focusIsOn(titles[5].title)
        inSight()
        save("film-like-2")
        press(Key.DirectionCenter)
        assertTrue(opened.single(), titles[5].id in opened.single())
        leaveAndReturn()
        focusIsOn(titles[5].title)
        inSight()
        press(Key.DirectionDown, 6)
        focusIsOn(titles.last().title)
        press(Key.DirectionLeft, 2)
        press(Key.DirectionLeft)
        focusIsOn("Add to My List") // where the menu was left
        press(Key.DirectionRight)
        press(Key.DirectionUp, titles.size / 3 + 2)
        focusIsOn("Home")
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.Menu)
        assertTrue(exists("View details"))
        press(Key.Menu)
        assertFalse(exists("View details"))
        inSight()
    }

    @Test
    fun `a show - its episodes, ticks and seasons`() {
        open(show)
        val s1 = regular[0].episodes
        focusIsOn("Play S1E1")
        save("show")
        press(Key.DirectionRight)
        focusIsOnEpisode(s1[0])
        press(Key.DirectionDown)
        focusIsOnEpisode(s1[1])
        inSight()
        press(Key.DirectionRight)
        focusIsOn("Mark episode 2 as watched")
        press(Key.DirectionCenter)
        focusIsOn("Mark episode 2 as not watched")
        assertTrue("Play goes on after it", exists("Play S1E3"))
        press(Key.DirectionRight)
        focusIsOn("Mark episode 2 as not watched")
        press(Key.DirectionDown)
        focusIsOn("Mark episode 3 as watched")
        press(Key.DirectionLeft)
        focusIsOnEpisode(s1[2])
        inSight()
        save("show-episode")
        press(Key.DirectionCenter)
        assertTrue(opened.single(), "sources" in opened.single())
        leaveAndReturn()
        focusIsOnEpisode(s1[2])
        inSight()
        press(Key.DirectionUp, 2)
        focusIsOnEpisode(s1[0])
        press(Key.DirectionUp)
        focusIsOn("Mark season watched")
        press(Key.DirectionCenter)
        focusIsOn("Season watched")
        assertTrue(s1.all { statuses[episodeKey(1, it.episodeNumber)]?.watched == true })
        press(Key.DirectionUp)
        focusIsOn("Season 1")
        press(Key.DirectionRight)
        focusIsOn("Season 2")
        press(Key.DirectionCenter)
        focusIsOn("Season 2")
        assertTrue(exists("${regular[1].episodes.size} Episodes"))
        save("show-season")
        press(Key.DirectionDown)
        focusIsOnEpisode(regular[1].episodes[0])
        press(Key.DirectionLeft)
        focusIsOn("Play S2E1")
        press(Key.DirectionRight)
        focusIsOnEpisode(regular[1].episodes[0])
        press(Key.DirectionUp, 3)
        focusIsOn("Home")
    }

    @Test
    fun `the season stays chosen, and Back finds the episode in it again`() {
        open(show)
        press(Key.DirectionRight)
        press(Key.DirectionUp, 2)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionDown, 7)
        val seventh = regular[1].episodes[6]
        focusIsOnEpisode(seventh)
        inSight()
        leaveAndReturn()
        focusIsOnEpisode(seventh)
        inSight()
        assertTrue(exists("Play S1E1"))
    }

    @Test
    fun `where it was left - Resume, the episode's season is open, right goes to it`() {
        val season = regular[1]
        val at = season.episodes[8]
        val before = season.episodes.take(8).map { episodeKey(2, it.episodeNumber) } + regular[0].episodes.map { episodeKey(1, it.episodeNumber) }
        statuses = before.associateWith { EpisodeStatus(true, 1f) } + (episodeKey(2, 9) to EpisodeStatus(false, 0.4f))
        resume = ContinueWatchingEntry("addon", show.id, ContentType.TV_SHOW, 2, 9, at.title, show.title, null, null, 1_000_000, 2_700_000, "2026-12-26T00:00:00Z")
        streams["2:9"] = "stream-1"
        open(show)
        focusIsOn("Resume S2E9")
        press(Key.DirectionRight)
        focusIsOnEpisode(at, ", 40% watched")
        inSight()
        save("show-resume")
        press(Key.DirectionLeft)
        focusIsOn("Resume S2E9")
        press(Key.DirectionCenter)
        assertTrue("the remembered source is played at once: ${opened.single()}", "player" in opened.single() && "stream-1" in opened.single())
    }

    @Test
    fun `a show has more like it too, one press away in the menu`() {
        open(show)
        press(Key.DirectionDown, 4)
        focusIsOn("More like this")
        press(Key.DirectionCenter)
        focusIsOn(similar!![0].title)
        inSight()
        save("show-like")
        press(Key.DirectionUp)
        focusIsOnEpisode(regular[0].episodes.last())
        inSight()
        press(Key.DirectionDown)
        focusIsOn(similar!![0].title)
        leaveAndReturn()
        focusIsOn(similar!![0].title)
        press(Key.DirectionLeft)
        focusIsOn("More like this")
    }

    @Test
    fun `while it is looked up nothing can be reached there, and with nothing like it the section goes`() {
        open(film, wait = true)
        save("film-waiting")
        press(Key.DirectionRight)
        focusIsOn("Play")
        assertTrue(exists("More like this"))
        change { similar = emptyList() }
        focusIsOn("Play")
        assertFalse(exists("More like this"))
        press(Key.DirectionRight)
        focusIsOn("Play")
    }

    @Test
    fun `a show whose list is not there yet keeps the remote on its episodes`() {
        open(show, wait = true)
        press(Key.DirectionDown, 4)
        focusIsOn("More like this")
        press(Key.DirectionCenter)
        focusIsOn("More like this") // it says that it is looking
        press(Key.DirectionRight)
        press(Key.DirectionDown, regular[0].episodes.size + 3)
        focusIsOnEpisode(regular[0].episodes.last())
        inSight()
        change { similar = emptyList() }
        press(Key.DirectionDown)
        focusIsOnEpisode(regular[0].episodes.last())
        press(Key.DirectionLeft)
        focusIsOn("Play S1E1") // the entry the menu was left on is gone
    }

    @Test
    fun `holding OK on an episode opens its menu`() {
        open(show)
        press(Key.DirectionRight)
        press(Key.Menu)
        settle(1500)
        assertTrue(exists("Mark season as watched"))
        save("show-menu")
    }

    @Test
    fun `without Plus the two buttons say so, and names alone are a line of text`() {
        plus = false
        open(film.copy(cast = film.cast.map { CastMember(it.name) }), like = emptyList())
        save("film-names")
        press(Key.DirectionDown, 9)
        focusIsOn("Like")
        assertTrue(exists("PLUS"))
        press(Key.DirectionCenter)
        assertEquals(null, said)
    }

    @Test
    fun `one season, no name for it to choose from, and no pictures at all`() {
        open(show.copy(seasons = listOf(regular[2].copy(episodes = regular[2].episodes.take(2))), cast = emptyList(), logoUrl = null), like = alike.take(2))
        press(Key.DirectionRight)
        press(Key.DirectionUp)
        focusIsOn("Mark season watched")
        press(Key.DirectionUp)
        focusIsOn("Home")
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionDown, 5)
        focusIsOn("Alike 0")
        press(Key.DirectionRight, 3)
        focusIsOn("Alike 1")
    }

    @Test
    fun `a show without a list of episodes has its picture, like a film`() {
        open(show.copy(seasons = emptyList()))
        focusIsOn("Play")
        press(Key.DirectionRight)
        focusIsOn(similar!![0].title)
        press(Key.DirectionUp)
        focusIsOn("Home")
    }

    @Test
    fun `very many seasons - the line slides along with the remote`() {
        val many = List(31) { madeSeason(it + 1, 3) }
        statuses = many.take(24).flatMap { it.episodes }.associate { episodeKey(it.seasonNumber, it.episodeNumber) to EpisodeStatus(true, 1f) }
        open(show.copy(seasons = many))
        focusIsOn("Play S25E1")
        press(Key.DirectionRight)
        focusIsOnEpisode(many[24].episodes[0])
        press(Key.DirectionUp, 2)
        focusIsOn("Season 25")
        inSight()
        save("show-many")
        press(Key.DirectionRight, 6)
        focusIsOn("Season 31")
        inSight()
        press(Key.DirectionRight)
        focusIsOn("Season 31")
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        focusIsOnEpisode(many[30].episodes[0])
    }

    /** The web view the trailer plays in, once there is one. */
    private fun player(): WebView? {
        fun find(view: View): WebView? = view as? WebView ?: (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { find(group.getChildAt(it)) } }
        return find(rule.activity.window.decorView)
    }
    private var web: WebView? = null // (it leaves the screen with the picture)
    private fun lastAsked() = shadowOf(web!!).lastEvaluatedJavascript
    private fun player(says: String, of: String = lastAsked()) {
        val bridge = shadowOf(web!!).getJavascriptInterface("ArcTrailer")
        val token = Regex("arcPlay\\((\\d+)").find(of)!!.groupValues[1]
        bridge.javaClass.getMethod("post", String::class.java).apply { isAccessible = true }.invoke(bridge, "$token:$says")
        shadowOf(Looper.getMainLooper()).idle()
        settle()
    }

    @Test
    fun `a film's trailer plays in its picture, is put aside when that is out of sight, and is back at once`() {
        trailers = HomeTrailers(TrailerPlayer(app), autoplay = true, sound = true) { "aaaaaaaaaaa" }
        open(film.copy(trailerIds = listOf("bbbbbbbbbbb")), like = alike)
        assertNull("the page itself comes first", player())
        settle(1500)
        val web = player()!!.also { web = it }
        rule.runOnUiThread { shadowOf(web).webViewClient.onPageFinished(web, "https://web.arctv.org/tv-trailer") }
        assertEquals("arcPlay(1, [\"bbbbbbbbbbb\"], true, true)", lastAsked())
        focusIsOn("Play") // the player takes nothing of the remote
        fun logo() = rule.onAllNodes(hasText(film.title), useUnmergedTree = true).fetchSemanticsNodes().size
        val before = logo()
        player(says = "playing")
        assertEquals("the page is as it was around it", before, logo())
        focusIsOn("Play")

        press(Key.DirectionRight)
        settle(1500)
        assertTrue("the first line under the picture leaves it in sight", lastAsked().startsWith("arcPlay"))
        val played = lastAsked()
        press(Key.DirectionDown, 2)
        assertEquals("arcAway()", lastAsked())
        settle(1500)
        assertSame("it is still there, wholly out of sight", web, player())
        press(Key.DirectionUp)
        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        settle(400)
        assertEquals("before the page has even come to rest", "arcBack()", lastAsked())
        press(Key.DirectionDown, 2)
        press(Key.DirectionUp, 2)
        assertEquals("arcBack()", lastAsked())

        // one that is over starts again
        player(says = "ended", of = played)
        assertEquals("arcStop()", lastAsked())
        press(Key.DirectionDown, 2)
        press(Key.DirectionUp, 2)
        assertTrue(lastAsked(), lastAsked().startsWith("arcPlay") && lastAsked().endsWith("true, true)"))

        // none of the addon's plays: the account's own is tried, and with none at all the picture simply stays
        player(says = "failed")
        assertTrue(lastAsked(), "aaaaaaaaaaa" in lastAsked())
        player(says = "failed")
        assertEquals("arcStop()", lastAsked())
        change { onPage = false }
    }

    @Test
    fun `no trailer by itself when that is turned off, and none for a show with episodes`() {
        trailers = HomeTrailers(TrailerPlayer(app), autoplay = false, sound = true) { "aaaaaaaaaaa" }
        open(film.copy(trailerIds = listOf("bbbbbbbbbbb")), like = alike)
        settle(3000)
        assertNull(player())
        change { trailers = HomeTrailers(TrailerPlayer(app), autoplay = true, sound = true) { "aaaaaaaaaaa" }; content = show }
        settle(3000)
        assertNull(player())
    }

    @Test
    fun `other titles`() {
        if (folder == null) return
        open(real("tt4574334")!!)
        save("show-2")
    }

    @Test
    fun `other films`() {
        if (folder == null) return
        open(real("tt1160419")!!)
        save("film-2")
    }

    @Test
    fun `the outline while a title is looked up`() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.mainClock.autoAdvance = false
        rule.setContent { MangoTvTheme { TitlePageSkeleton(show.copy(seasons = emptyList()), {}) } }
        settle()
        save("loading")
        assertFalse(exists("Play"))
    }

    @Test
    fun `which episode Play starts`() {
        val made = Content("x", ContentType.TV_SHOW, "X", "", null, null, seasons = listOf(madeSeason(0, 2), madeSeason(1, 2), madeSeason(2, 2)))
        fun next(resume: ContinueWatchingEntry? = null, vararg watched: String) = startingEpisode(made, resume, watched.associateWith { EpisodeStatus(true, 1f) })?.id
        assertEquals("not a special", "s1-e1", next())
        assertEquals("s2-e1", next(null, "1:1", "1:2"))
        val entry = ContinueWatchingEntry("p", "x", ContentType.TV_SHOW, 1, 2, null, "X", null, null, 1, 2, "")
        assertEquals("s1-e2", next(entry, "2:1"))
        assertEquals("one that is not there any more", "s2-e2", next(entry.copy(seasonNumber = 9), "2:1"))
        assertEquals(null, startingEpisode(film, null, emptyMap()))
    }

    @Test
    fun `the soft picture - a sharp edge becomes a slope, and an even picture stays what it is`() {
        val w = 20
        val h = 12
        val edge = softened(IntArray(w * h) { if (it % w < 10) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }, w, h)
        fun red(x: Int) = (edge[5 * w + x] shr 16) and 0xFF
        assertEquals(0, red(2))
        assertEquals(255, red(17))
        assertTrue((6..13).all { red(it) <= red(it + 1) } && red(9) in 80..127 && red(10) in 128..180)
        assertTrue(softened(IntArray(w * h) { 0xFF336699.toInt() }, w, h).all { it == 0xFF336699.toInt() })
    }
}
