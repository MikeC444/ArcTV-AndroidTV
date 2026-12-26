package com.mangotv.app.ui.search

import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.test.platform.app.InstrumentationRegistry
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.layout.LayoutChoice
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.HomeSection
import com.mangotv.app.data.model.Stream
import com.mangotv.app.data.provider.CatalogProvider
import com.mangotv.app.data.provider.ProviderRegistry
import com.mangotv.app.ui.theme.MangoTvTheme
import java.time.Duration
import kotlinx.coroutines.flow.flowOf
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

/** The whole way in both layouts: what is typed, an addon's answer, and what shows. Only searches for a service that the addon itself lists, so nothing leaves the test. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class SearchScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MangoTvApplication
    private val opened = ArrayList<String>()

    private fun title(id: String, name: String, type: ContentType = ContentType.MOVIE) = Content(id, type, name, "", null, null, year = 2001, providerId = "fake")

    private val addon = object : CatalogProvider {
        override val id = "fake"
        override val name = "Fake"
        override fun getHomeSections() = flowOf(listOf(HomeSection("p", "Popular", listOf(title("p1", "A Popular Film")))))
        override suspend fun getDetails(type: ContentType, id: String): Content? = null
        override suspend fun getStreams(type: ContentType, id: String, season: Int?, episode: Int?) = emptyList<Stream>()
        override suspend fun getSectionsByType(type: ContentType, genre: String?) = emptyList<HomeSection>()
        override suspend fun getAvailableGenres() = emptyList<String>()
        override suspend fun getGenreSection(genre: String): HomeSection? = null
        override suspend fun getMoreItemsByType(type: ContentType, page: Int, genre: String?) = emptyList<Content>()
        override suspend fun getMoreGenreItems(genre: String, page: Int) = emptyList<Content>()
        override fun streamingServices() = listOf("netflix")
        override suspend fun getServiceItems(service: String) = listOf(title("n1", "First On It"), title("n2", "Second On It", ContentType.TV_SHOW))
        override suspend fun search(query: String, onPartial: ((List<Content>) -> Unit)?) = listOf(title("v", "The Netflix Effect"), title("d", "Dune")).filter { it.title.contains(query, ignoreCase = true) }
    }

    @Before
    fun ready() {
        SystemClock.setCurrentTimeMillis(System.nanoTime() / 1_000_000 + 600_000)
        ProviderRegistry.replaceAll(listOf(addon))
    }

    @After
    fun back() {
        ProviderRegistry.replaceAll(emptyList())
        app.container.layoutPreferencesRepository.set(LayoutChoice.MODERN)
    }

    private fun open(layout: LayoutChoice) {
        app.container.layoutPreferencesRepository.set(layout)
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            if (input.inputMode == InputMode.Keyboard) MangoTvTheme { SearchScreen(onNavigate = { opened += it }) }
        }
        settle()
    }

    private fun settle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60))
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
    }
    private fun press(key: Key, times: Int = 1) = repeat(times) {
        rule.onRoot().performKeyInput { pressKey(key) }
        repeat(2) { settle() }
    }
    private fun exists(label: String) = rule.onAllNodes(hasText(label) or hasContentDescription(label), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(label: String) {
        repeat(60) {
            if (exists(label)) return
            Thread.sleep(25)
            settle()
        }
        assertTrue("$label does not come", exists(label))
    }
    private fun type(what: String) {
        press(Key.DirectionCenter)
        rule.onNode(isFocused()).performTextInput(what)
        settle()
    }

    @Test
    fun `the modern page - popular first, then what is on the service, and its page`() {
        open(LayoutChoice.MODERN)
        waitFor("Popular right now")
        waitFor("Netflix")
        type("netflix")
        waitFor("Netflix movies & TV shows")
        waitFor("Titles with that name")
        assertTrue(exists("First On It") && exists("Second On It") && exists("The Netflix Effect") && !exists("Dune"))
        press(Key.DirectionRight, 2)
        press(Key.DirectionDown, 2)
        press(Key.DirectionCenter)
        assertEquals(listOf("streaming/netflix"), opened)
    }

    @Test
    fun `the original page has the service's headings too, and is otherwise as it was`() {
        open(LayoutChoice.ORIGINAL)
        assertTrue(exists("Search for movies and TV shows across your installed addons."))
        assertFalse(exists("Popular right now"))
        press(Key.DirectionDown)
        type("dune")
        waitFor("Dune")
        assertTrue(exists("Movies") && exists("1 result"))
        rule.onNode(isFocused() and SemanticsMatcher.keyIsDefined(SemanticsActions.SetText)).performSemanticsAction(SemanticsActions.SetText) { it(androidx.compose.ui.text.AnnotatedString("netflix movies")) }
        settle()
        waitFor("Netflix movies")
        waitFor("See everything on Netflix")
        assertTrue(exists("First On It") && !exists("Second On It") && !exists("Dune"))
        press(Key.DirectionDown, 2)
        press(Key.DirectionCenter)
        assertEquals(listOf("streaming/netflix"), opened)
    }
}
