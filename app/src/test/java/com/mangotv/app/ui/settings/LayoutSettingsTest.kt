package com.mangotv.app.ui.settings

import android.graphics.Bitmap
import android.graphics.Canvas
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
import androidx.test.platform.app.InstrumentationRegistry
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.layout.LayoutChoice
import com.mangotv.app.data.layout.LayoutPreferencesRepository
import com.mangotv.app.ui.theme.MangoTvTheme
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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
    fun `the trailer switches are only there in the modern layout`() {
        show(SettingsCategory.HOME_ROWS)
        rule.waitUntil(5000) { rule.onAllNodes(hasText("Autoplay trailers")).fetchSemanticsNodes().isNotEmpty() }
        layout.set(LayoutChoice.ORIGINAL)
        rule.waitForIdle()
        rule.onNodeWithText("Autoplay trailers").assertDoesNotExist()
        rule.onNodeWithText("Trailer sound").assertDoesNotExist()
        layout.set(LayoutChoice.MODERN)
        rule.waitForIdle()
        rule.onNodeWithText("Autoplay trailers").assertExists()
    }
}
