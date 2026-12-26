package com.mangotv.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class MenuPositionTest {
    private val screen = Size(960f, 540f)
    private val menu = Size(270f, 400f)
    private fun at(poster: Rect?) = menuPosition(poster, menu, screen, gap = 14f, edge = 14f)

    @Test fun `at the poster's right, halfway its height`() = assertEquals(Offset(214f, 70f), at(Rect(70f, 170f, 200f, 370f)))
    @Test fun `at its left where there is no room at the right`() = assertEquals(Offset(486f, 70f), at(Rect(770f, 170f, 900f, 370f)))
    @Test fun `all of it stays on the screen`() {
        assertEquals(14f, at(Rect(70f, 0f, 200f, 100f)).y)
        assertEquals(126f, at(Rect(70f, 440f, 200f, 640f)).y)
        assertEquals(676f, at(Rect(150f, 100f, 800f, 300f)).x)
    }
    @Test fun `in the middle when there is no poster`() = assertEquals(Offset(345f, 70f), at(null))
}
