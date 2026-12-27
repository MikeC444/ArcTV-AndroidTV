package com.mangotv.app.debug

import android.view.KeyEvent
import android.view.WindowManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowWindowManagerImpl

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [28, 34])
class TrailerTestActivityTest {
    @get:Rule val rule = createAndroidComposeRule<TrailerTestActivity>()

    private fun press(key: Int) {
        rule.runOnUiThread { listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { rule.activity.dispatchKeyEvent(KeyEvent(it, key)) } }
        rule.waitForIdle()
    }

    private fun windows() = (Shadow.extract<Any>(rule.activity.windowManager) as ShadowWindowManagerImpl).views.filter { it !== rule.activity.window.decorView }.map { it.layoutParams as WindowManager.LayoutParams }

    @Test
    fun `right and left go through every way and around, and each window is where it should be`() {
        val screen = rule.activity.window.decorView
        for (way in Way.entries) {
            rule.onNodeWithText(way.label).assertExists()
            val shown = windows()
            assertEquals(way.name, when (way) { Way.IN_THE_PAGE, Way.IN_THE_PAGE_FULL -> 0; Way.UNDER_A_PICTURE, Way.WRITING_ON_TOP -> 2; else -> 1 }, shown.size)
            for (it in shown) if (way == Way.FULL_WINDOW) assertEquals(listOf(screen.width, screen.height), listOf(it.width, it.height)) else {
                assertEquals("${way.name} is as large as the frame", listOf(1120, 630), listOf(it.width, it.height))
                assertTrue("${way.name} is under the writing, not over it", it.y > 180)
            }
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
        }
        rule.onNodeWithText(Way.entries.first().label).assertExists()
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        rule.onNodeWithText(Way.entries.last().label).assertExists()
    }

    @Test
    fun `the page is see-through in a window, and the app's own in the page`() {
        val page = File("src/main/assets/trailer_player.html").readText()
        assertNotEquals(page, testPage(page, Way.WINDOW))
        assertEquals(page, testPage(page, Way.IN_THE_PAGE))
    }
}
