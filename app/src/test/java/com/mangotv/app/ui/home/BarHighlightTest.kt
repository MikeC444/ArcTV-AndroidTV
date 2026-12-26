package com.mangotv.app.ui.home

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.mangotv.app.ui.RemotePage
import com.mangotv.app.ui.components.Choices
import com.mangotv.app.ui.components.SlideTabs
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The white pill of the top bar and of a bar of choices, looked at while it moves. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BarHighlightTest : RemotePage() {
    private fun where(label: String): Rect = rule.onAllNodesWithText(label, useUnmergedTree = true).onFirst().fetchSemanticsNode().boundsInRoot

    /** How far the lightest and the darkest spot in the name's place are apart: a name on something of its own colour cannot be read. */
    private fun contrast(picture: Bitmap, at: Rect): Int {
        val light = (at.left.toInt() until at.right.toInt()).flatMap { x -> (at.top.toInt() until at.bottom.toInt()).map { y -> picture.getPixel(x, y).let { (it shr 8) and 0xFF } } }
        return light.max() - light.min()
    }

    private fun keep(picture: Bitmap, name: String) {
        val base = System.getProperty("screenshot.out") ?: return
        File("${base.removeSuffix(".png")}$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `every name in the top bar can be read while another page opens`() {
        show {
            var page by remember { mutableStateOf("Home") }
            Crossfade(page, animationSpec = tween(700), label = "pages") { shown ->
                val nav = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { nav.requestFocus() } }
                TopNavBar(transparentBackground = true, selectedLabel = shown, selectedItemFocusRequester = nav, onItemClick = { page = it })
            }
        }
        press(Key.DirectionRight, 3)
        focusIsOn("My List")
        rule.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(Key.DirectionCenter) }
        repeat(16) { step ->
            rule.mainClock.advanceTimeBy(64)
            val picture = picture()
            keep(picture, "bar-%02d".format(step))
            for (label in listOf("Home", "Movies", "TV Shows", "My List")) contrast(picture, where(label)).let { assertTrue("$label after ${step * 64} ms: $it", it > 110) }
        }
        settle()
        focusIsOn("My List")
        keep(picture(), "bar-end")
    }

    @Test
    fun `the ring in a bar of choices does not touch the white pill beside it`() {
        val first = FocusRequester()
        show {
            var chosen by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) { first.requestFocus() }
            Box(Modifier.fillMaxSize().padding(60.dp), contentAlignment = Alignment.TopStart) { SlideTabs(Choices(listOf("All", "Movies", "TV Shows"), chosen) { chosen = it }, first) }
        }
        focusIsOn("All")
        keep(picture(), "tabs-all")
        press(Key.DirectionRight)
        focusIsOn("Movies")
        val picture = picture()
        keep(picture, "tabs-movies")
        val all = where("All")
        val movies = where("Movies")
        // from the one name to the other along the middle: white pill, a dark gap, the ring
        val y = all.center.y.toInt()
        val line = (all.right.toInt()..movies.left.toInt()).map { picture.getPixel(it, y) and 0xFF }
        val end = line.indexOfFirst { it < 128 }
        val ring = line.drop(end).indexOfFirst { it > 200 }
        assertTrue("gap of $ring in $line", end > 0 && ring >= 5)
        press(Key.DirectionCenter)
        keep(picture(), "tabs-chosen")
    }
}
