package com.mangotv.app.debug

import android.view.KeyEvent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [28, 34])
class TrailerTestActivityTest {
    @get:Rule val rule = createAndroidComposeRule<TrailerTestActivity>()

    private fun press(key: Int) {
        rule.runOnUiThread { listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { rule.activity.dispatchKeyEvent(KeyEvent(it, key)) } }
        rule.waitForIdle()
    }

    @Test
    fun `right and left go through every way and around`() {
        for (way in Way.entries) {
            rule.onNodeWithText(way.label).assertExists()
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
        }
        rule.onNodeWithText(Way.AS_IN_THE_APP.label).assertExists()
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        rule.onNodeWithText(Way.YOUTUBE_ALONE.label).assertExists()
    }

    @Test
    fun `the page is changed where a way needs it, and only there`() {
        val page = File("src/main/assets/trailer_player.html").readText()
        val changed = setOf(Way.SEE_THROUGH, Way.OWN_WINDOW, Way.SECOND_VIDEO)
        for (way in Way.entries) if (way in changed) assertNotEquals(way.name, page, testPage(page, way)) else assertEquals(way.name, page, testPage(page, way))
    }
}
