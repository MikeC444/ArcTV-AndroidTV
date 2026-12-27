package com.mangotv.app.ui.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.layout.LayoutChoice
import com.mangotv.app.data.layout.LayoutPreferencesRepository
import com.mangotv.app.data.trailer.TrailerPreferences
import com.mangotv.app.ui.theme.MangoTvTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowBuild

/** Settings > Layout with the keys of a remote. With -PscreenshotOut=<file> it is also saved as pictures (a desktop render, not a picture from a TV). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class LayoutSettingsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MangoTvApplication
    private val layout get() = app.container.layoutPreferencesRepository

    @After fun backToModern() = layout.set(LayoutChoice.MODERN)

    private val rows = SettingsCategory.entries.associateWith { FocusRequester() }

    private fun show(category: SettingsCategory) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            if (input.inputMode == InputMode.Keyboard) MangoTvTheme {
                val nav = remember { FocusRequester() }
                val content = remember { FocusRequester() }
                SettingsLayout(
                    selected = category, onSelect = {}, plusActive = true, onNavigate = {},
                    navFocusRequester = nav, paneContentFocusRequester = content, rowFocusRequesterFor = { rows.getValue(it) },
                    pane = { shown, sidebar ->
                        Column(Modifier.fillMaxSize()) {
                            SettingsPaneHeading(shown)
                            if (shown == SettingsCategory.LAYOUT) LayoutSettingsContent(nav, content, sidebar) else HomeRowsSettingsContent(nav, content, sidebar)
                        }
                    }
                )
            }
        }
        rule.waitForIdle()
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun card(name: String) = rule.onNode(isFocused() and (hasText(name) or hasAnyDescendant(hasText(name))))

    private fun save(name: String) {
        val base = System.getProperty("screenshot.out") ?: return
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        File("${base.removeSuffix(".png")}$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `the remote switches the layout, at once and for good`() {
        assertEquals(LayoutChoice.MODERN, layout.choice.value)
        show(SettingsCategory.LAYOUT)
        rule.runOnUiThread { rows.getValue(SettingsCategory.STATS).requestFocus() }
        press(Key.DirectionDown)
        card("Layout").assertExists()
        press(Key.DirectionRight)
        card("Modern").assertIsSelected()
        save("-modern")
        press(Key.DirectionRight)
        card("Original").assertExists()
        assertEquals("only looking changes nothing", LayoutChoice.MODERN, layout.choice.value)
        press(Key.DirectionCenter)
        card("Original").assertIsSelected() // and the remote is still on it
        assertEquals(LayoutChoice.ORIGINAL, layout.choice.value)
        assertEquals("kept on this TV", LayoutChoice.ORIGINAL, LayoutPreferencesRepository(app).choice.value)
        rule.onNodeWithText("Search").assertExists() // the bar at the top is the original one: search is a word again
        save("-original")
        press(Key.DirectionLeft)
        card("Modern").assertExists()
        press(Key.DirectionCenter)
        assertEquals(LayoutChoice.MODERN, layout.choice.value)
        rule.onNodeWithContentDescription("Search").assertExists()
        press(Key.DirectionLeft)
        card("Layout").assertExists()
    }

    @Test
    fun `left and right change how loud trailers are, and it is kept`() {
        val trailers = app.container.trailerPreferencesRepository
        show(SettingsCategory.HOME_ROWS)
        rule.waitUntil(5000) { rule.onAllNodes(hasText("Autoplay trailers")).fetchSemanticsNodes().isNotEmpty() }
        rule.runOnUiThread { rows.getValue(SettingsCategory.HOME_ROWS).requestFocus() }
        press(Key.DirectionRight)
        repeat(12) { if (card("Trailer volume").let { runCatching { it.assertExists() }.isFailure }) press(Key.DirectionDown) }
        card("Trailer volume").assertExists()
        fun turn(key: Key, to: Int) {
            press(key)
            rule.waitUntil(5000) { trailers.preferences.value?.volume == to }
            rule.waitUntil(5000) { rule.onAllNodes(hasText("$to%")).fetchSemanticsNodes().isNotEmpty() }
        }
        turn(Key.DirectionLeft, 90)
        repeat(2) { rule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) } }
        turn(Key.DirectionLeft, 60) // none of the quick presses is lost
        repeat(5) { press(Key.DirectionLeft) }
        turn(Key.DirectionLeft, 10) // silent is what the switch is for
        repeat(4) { press(Key.DirectionRight) }
        turn(Key.DirectionRight, 60)
        save("-volume")
        assertEquals(60, trailers.preferences.value!!.loudness)
        runBlocking { trailers.setSound(false) }
        rule.waitUntil(5000) { trailers.preferences.value?.loudness == 0 }
        assertEquals("the volume is kept for when the sound is back", 60, trailers.preferences.value!!.volume)
        runBlocking { trailers.setSound(true); trailers.changeVolume(100) }
    }

    /** Whether the switch of "Autoplay trailers" is on, by what is drawn: its left end, where a switch that is off has its dark ground. */
    private fun switchIsLight(): Boolean {
        rule.waitForIdle()
        val at = rule.onNodeWithText("Autoplay trailers").fetchSemanticsNode().boundsInRoot
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        return (at.top.toInt()..at.top.toInt() + 60).any { y -> (1640 until 1800).count { x -> Color.luminance(bitmap.getPixel(x, y)) > 0.8f } > 30 }
    }

    @Test
    fun `on Amazon's devices trailers wait to be turned on`() {
        // view models are made for the first app there was, which here is an earlier test's
        ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance").apply { isAccessible = true }.set(null, null)
        ShadowBuild.setManufacturer("Amazon") // (Robolectric puts it back)
        val trailers = app.container.trailerPreferencesRepository
        show(SettingsCategory.HOME_ROWS)
        rule.waitUntil(5000) { rule.onAllNodes(hasText("Some Fire TVs show a grey screen instead")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(false, trailers.preferences.value!!.autoplay)
        assertEquals("off on the screen as well", false, switchIsLight())
        save("-amazon")
        runBlocking { trailers.setAutoplay(true) }
        rule.waitUntil(5000) { trailers.preferences.value?.autoplay == true && switchIsLight() } // whose picture is fine can have them
        runBlocking { trailers.setAutoplay(false) }
        rule.waitUntil(5000) { trailers.preferences.value?.autoplay == false }
        ShadowBuild.setManufacturer("Google")
        assertEquals("elsewhere they are on from the start", true, TrailerPreferences().autoplay)
    }

    @Test
    fun `the trailer switches are only there in the modern layout`() {
        show(SettingsCategory.HOME_ROWS)
        rule.waitUntil(5000) { rule.onAllNodes(hasText("Autoplay trailers")).fetchSemanticsNodes().isNotEmpty() }
        layout.set(LayoutChoice.ORIGINAL)
        rule.waitForIdle()
        rule.onNodeWithText("Autoplay trailers").assertDoesNotExist()
        rule.onNodeWithText("Trailer sound").assertDoesNotExist()
        rule.onNodeWithText("Trailer volume").assertDoesNotExist()
        layout.set(LayoutChoice.MODERN)
        rule.waitForIdle()
        rule.onNodeWithText("Autoplay trailers").assertExists()
    }
}
