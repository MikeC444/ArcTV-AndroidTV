package com.mangotv.app.ui.detail

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.platform.app.InstrumentationRegistry
import com.mangotv.app.data.model.CastMember
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.Genre
import com.mangotv.app.ui.theme.MangoBackground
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
 * "You May Also Like" on a movie's own page, moved around with the keys of a remote: while it is looked up, when it has come, and when there is
 * nothing. With -PscreenshotOut=<file> and -PposterDir=<folder> each is also saved as a picture (a desktop render, not a picture from a TV).
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class SimilarOnDetailTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun asset(id: String, kind: String) = System.getProperty("poster.dir")?.let { "file://$it/$id-$kind" }

    private val toyStory = Content(
        id = "tt0114709", type = ContentType.MOVIE, title = "Toy Story",
        description = "A cowboy doll is profoundly threatened and jealous when a new spaceman action figure supplants him as top toy in a boy's bedroom.",
        posterUrl = asset("tt0114709", "poster"), backdropUrl = asset("tt0114709", "background"), logoUrl = asset("tt0114709", "logo"),
        year = 1995, runtimeMinutes = 81, rating = 8.3, genres = listOf(Genre("animation", "Animation"), Genre("adventure", "Adventure")),
        cast = listOf("Tom Hanks", "Tim Allen", "Don Rickles", "Jim Varney").map { CastMember(it) }, providerId = "addon"
    )
    private val similar = listOf(
        Triple("tt1979376", "Toy Story 4", 2019), Triple("tt29355505", "Toy Story 5", 2026), Triple("tt0120363", "Toy Story 2", 1999),
        Triple("tt0435761", "Toy Story 3", 2010), Triple("tt5113040", "The Secret Life of Pets 2", 2019), Triple("tt0198781", "Monsters, Inc.", 2001),
        Triple("tt2245084", "Big Hero 6", 2014), Triple("tt0317219", "Cars", 2006)
    ).map { (id, name, year) -> Content(id, ContentType.MOVIE, name, "", null, asset(id, "similar"), year = year, providerId = "addon") }

    private var row by mutableStateOf<List<Content>?>(null)
    private val opened = ArrayList<String>()

    private fun show(content: Content = toyStory) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            if (input.inputMode == InputMode.Keyboard) MangoTvTheme {
                Box(Modifier.fillMaxSize().background(MangoBackground)) {
                    DetailContent(
                        content = content, similar = row, onNavigate = { opened += it }, isInMyList = false, onToggleMyList = {}, onToggleWatched = {},
                        feedback = null, hasPlus = true, plusAskEligible = false, onFeedback = {}, resumeEntry = null, episodeStatuses = emptyMap(),
                        onSetEpisodeWatched = { _, _ -> }, onSetSeasonWatched = { _, _ -> }, lastStreamIdFor = { _, _ -> null },
                        onTrailer = {}, trailerReady = true, releaseDateState = ReleaseDateState.NotFound
                    )
                }
            }
        }
        settle()
    }

    private fun settle(millis: Long = 1000) {
        rule.mainClock.advanceTimeBy(millis)
        rule.waitForIdle()
    }

    private fun comes(items: List<Content>) {
        rule.runOnUiThread { row = items; Snapshot.sendApplyNotifications() }
        settle()
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        rule.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun focusIsOn(label: String) = rule.onNode(isFocused() and (hasText(label) or hasContentDescription(label) or hasAnyDescendant(hasText(label) or hasContentDescription(label))))
        .assertExists("focus is not on $label but on ${rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.Text) ?: it.config.getOrNull(SemanticsProperties.ContentDescription) }}")

    /** The name is under the circle that takes the focus, not in it. */
    private fun focusIsOnCast(name: String) {
        val circle = rule.onNode(isFocused()).getUnclippedBoundsInRoot()
        val label = rule.onNodeWithText(name).getUnclippedBoundsInRoot()
        assertEquals(name, (label.left + label.right).value / 2, (circle.left + circle.right).value / 2, 5f)
        assertTrue(name, circle.bottom <= label.top)
    }

    private fun save(name: String) {
        val base = System.getProperty("screenshot.out") ?: return
        val looper = shadowOf(Looper.getMainLooper())
        repeat(12) { Thread.sleep(40); looper.idleFor(Duration.ofMillis(60)); settle(60) }
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        repeat(3) {
            rule.runOnUiThread { view.invalidate(); view.draw(Canvas(bitmap)) }
            looper.idleFor(Duration.ofMillis(400)); settle(100)
        }
        bitmap.eraseColor(0)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        File("${base.removeSuffix(".png")}-title-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `the remote passes the grey boxes by, and the row takes their place without moving anything`() {
        show()
        focusIsOn("Play")
        val heading = rule.onNodeWithText("You May Also Like").getUnclippedBoundsInRoot()
        save("1-loading")
        press(Key.DirectionDown)
        focusIsOnCast("Tom Hanks")
        press(Key.DirectionRight, 5)
        focusIsOnCast("Jim Varney") // the last of the cast: the boxes cannot be reached
        comes(similar)
        focusIsOnCast("Jim Varney") // what the remote is on stays that
        assertEquals(heading, rule.onNodeWithText("You May Also Like").getUnclippedBoundsInRoot())
        press(Key.DirectionRight)
        focusIsOn("Toy Story 4")
        press(Key.DirectionRight, 2)
        focusIsOn("Toy Story 2")
        save("2-row")
        press(Key.DirectionRight, 9)
        focusIsOn("Cars") // and no further, up into the bar
        press(Key.DirectionLeft, 5)
        focusIsOn("Toy Story 2")
        press(Key.DirectionCenter)
        assertTrue(opened.single(), "tt0120363" in opened.single())
        press(Key.DirectionUp)
        focusIsOn("Play")
    }

    @Test
    fun `the section goes away when there is nothing like it`() {
        show()
        comes(emptyList())
        rule.onNodeWithText("You May Also Like").assertDoesNotExist()
        press(Key.DirectionDown)
        focusIsOnCast("Tom Hanks")
        save("3-nothing")
    }

    @Test
    fun `without a cast nothing below can be reached while it loads, and the remote is not lost`() {
        show(toyStory.copy(cast = emptyList()))
        press(Key.DirectionDown)
        focusIsOn("Play")
        comes(similar)
        press(Key.DirectionDown)
        focusIsOn("Toy Story 4")
        press(Key.DirectionUp)
        focusIsOn("Play")
    }

    @Test
    fun `small cards ask for small pictures`() {
        assertEquals("https://image.tmdb.org/t/p/w500/a.jpg", smallBackdrop("https://image.tmdb.org/t/p/w1280/a.jpg"))
        assertEquals("https://images.metahub.space/background/medium/tt1/img", smallBackdrop("https://images.metahub.space/background/medium/tt1/img"))
        assertEquals(null, smallBackdrop(null))
    }
}
