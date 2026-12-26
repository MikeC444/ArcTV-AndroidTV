package com.mangotv.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.platform.app.InstrumentationRegistry
import coil.Coil
import coil.ImageLoader
import coil.map.Mapper
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.ui.theme.MangoTvTheme
import java.io.File
import java.security.MessageDigest
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog

/**
 * A page on a 960 by 540 dp screen, used with the keys of a remote. With -PscreenshotOut it is saved as a picture too (a desktop render, not a TV's), with the
 * artwork of a folder given with -PposterDir.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
abstract class RemotePage {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    protected val folder = System.getProperty("poster.dir")?.let(::File)?.takeIf { File(it, "img").isDirectory }
    protected val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MangoTvApplication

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

    protected fun show(page: @Composable () -> Unit) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            if (input.inputMode == InputMode.Keyboard) MangoTvTheme { Box(Modifier.fillMaxSize()) { page() } }
        }
        settle()
        settle()
    }

    protected fun settle(millis: Long = 900) {
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(millis)
        rule.waitForIdle()
    }

    protected fun press(key: Key, times: Int = 1) = repeat(times) {
        rule.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }
        settle()
        settle(300)
    }

    protected fun change(what: () -> Unit) {
        rule.runOnUiThread { what() }
        settle()
        settle()
    }

    protected fun back() = change { (ShadowDialog.getLatestDialog()?.takeIf { it.isShowing })?.onBackPressed() ?: rule.activity.onBackPressedDispatcher.onBackPressed() }

    private fun on(label: String) = hasText(label, substring = true) or hasContentDescription(label)
    protected fun exists(label: String) = rule.onAllNodes(on(label), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    protected fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.Text) ?: it.config.getOrNull(SemanticsProperties.ContentDescription) }.toString()

    /** The remote is on it, and all of it is on the screen. */
    protected fun focusIsOn(label: String) {
        val matcher = isFocused() and (on(label) or hasAnyDescendant(on(label)))
        rule.onNode(matcher, useUnmergedTree = true).assertExists("focus is not on $label but on ${focused()}")
        val at = rule.onNode(matcher, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$label $at", at.top.value >= 12f && at.bottom.value <= 528f && at.left.value >= 40f && at.right.value <= 920f)
    }

    /** The page as it is at this moment, also in the middle of a movement. Two pixels to a dp. */
    protected fun picture(): Bitmap {
        val page = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { page.invalidate(); page.draw(Canvas(bitmap)) }
        return bitmap
    }

    protected fun save(name: String) {
        val base = System.getProperty("screenshot.out") ?: return
        val looper = shadowOf(Looper.getMainLooper())
        repeat(14) { Thread.sleep(60); looper.idleFor(Duration.ofMillis(60)); settle(60) }
        settle(2500)
        val windows = listOfNotNull(rule.activity.window.decorView, ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView)
        val page = windows.first()
        val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
        fun draw(view: View) = rule.runOnUiThread { view.invalidate(); view.draw(Canvas(bitmap)) }
        repeat(3) {
            windows.forEach(::draw)
            looper.idleFor(Duration.ofMillis(400)); settle(100)
        }
        bitmap.eraseColor(0)
        windows.forEach { view -> rule.runOnUiThread { view.draw(Canvas(bitmap)) } }
        File("${base.removeSuffix(".png")}-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
