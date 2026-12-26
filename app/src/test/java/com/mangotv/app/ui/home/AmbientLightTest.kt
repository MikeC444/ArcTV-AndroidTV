package com.mangotv.app.ui.home

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmbientLightTest {
    private val w = 64
    private val h = 36
    private fun picture(colour: (x: Int, y: Int) -> Int) = IntArray(w * h) { (0xFF shl 24) or colour(it % w, it / w) }
    private fun IntArray.at(x: Int, y: Int) = this[y * LIGHT_W + x]
    private val Int.red get() = (this shr 16) and 0xFF
    private val Int.green get() = (this shr 8) and 0xFF
    private val Int.blue get() = this and 0xFF

    @Test
    fun `each side takes the colours of that side of the picture`() {
        val light = ambientLight(picture { x, _ -> if (x < w / 2) 0xC02020 else 0x2020C0 }, w, h)
        val left = light.at(1, 20)
        val right = light.at(LIGHT_W - 2, 20)
        assertTrue(left.red > left.blue * 1.5)
        assertTrue(right.blue > right.red * 1.5)
    }

    @Test
    fun `white is never brighter than text can be read on, and a dark picture still gives light`() {
        assertTrue(ambientLight(picture { _, _ -> 0xFFFFFF }, w, h).all { it.red <= 111 && it.green <= 111 && it.blue <= 111 })
        val dark = ambientLight(picture { x, y -> if ((x + y) % 3 == 0) 0x402010 else 0x080404 }, w, h)
        assertTrue("${dark.at(32, 20).red}", dark.at(32, 20).red > 14)
        assertTrue(ambientLight(picture { _, _ -> 0 }, w, h).all { it.red == 0 })
    }

    @Test
    fun `it has no detail and no steps to be seen`() {
        val light = ambientLight(picture { x, y -> if ((x / 8 + y / 8) % 2 == 0) 0xFF8000 else 0x0040FF }, w, h)
        for (y in 0 until LIGHT_H) for (x in 1 until LIGHT_W) assertTrue(abs(light.at(x, y).red - light.at(x - 1, y).red) <= 8)
    }

    @Test
    fun `at its foot only the page's own dark is left`() {
        val light = ambientLight(picture { _, _ -> 0xFF4020 }, w, h, LightFall(foot = 0.3f))
        assertEquals(0xFF08080A.toInt(), light.at(30, LIGHT_H - 1))
        assertTrue(light.at(30, LIGHT_H / 2).red > 80)
    }

    @Test
    fun `any size of picture will do`() {
        for ((pw, ph) in listOf(1 to 1, 3 to 40, 40 to 3, 300 to 169)) assertEquals(LIGHT_W * LIGHT_H, ambientLight(IntArray(pw * ph) { -1 }, pw, ph).size)
    }

    @Test
    fun `the smallest copy is asked for where the address says which there are`() {
        assertEquals("https://images.metahub.space/background/small/tt1/img", lightPictureUrl("https://images.metahub.space/background/medium/tt1/img"))
        assertEquals("https://image.tmdb.org/t/p/w300/a.jpg", lightPictureUrl("https://image.tmdb.org/t/p/original/a.jpg"))
        assertEquals("https://x.org/a.jpg", lightPictureUrl("https://x.org/a.jpg"))
    }

    @Test
    fun `it falls off down the page as asked, never past what it started with`() {
        val fall = LightFall(top = 0.72f, bottom = 0.32f)
        assertEquals(0.72f, fall.at(0f), 0.001f)
        assertEquals(0.72f, fall.at(0.2f), 0.001f)
        assertEquals(0.32f, fall.at(1f), 0.001f)
        val light = ambientLight(picture { _, _ -> 0xFF4020 }, w, h, fall)
        assertTrue(light.at(30, 2).red > light.at(30, LIGHT_H - 2).red * 1.8)
        assertTrue("it never goes out", light.at(30, LIGHT_H - 1).red > 25)
    }

    @Test
    fun `all of a poster counts, not only its middle`() {
        // red at the very top and bottom, blue in the middle: a landscape crop would see blue only
        val light = ambientLight(IntArray(40 * 60) { (0xFF shl 24) or if (it / 40 in 20 until 40) 0x2020C0 else 0xC02020 }, 40, 60)
        assertTrue(light.at(32, 1).red > light.at(32, 1).blue)
    }

    @Test
    fun `a service's own light is around its logo and at the sides, and only a little of it is left under a picture's`() {
        val red = Color(229, 9, 20)
        val own = serviceLight(red)
        fun red(pixels: IntArray, x: Int, y: Int) = (pixels[y * LIGHT_W + x] shr 16) and 0xFF
        assertTrue(red(own, LIGHT_W / 2, 0) > 60)
        assertTrue(red(own, 0, LIGHT_H / 2) > 50)
        assertTrue("dark in the middle", red(own, LIGHT_W / 2, LIGHT_H * 6 / 10) < 25)
        val black = IntArray(32 * 18) { 0xFF000000.toInt() }
        val plain = ambientLight(black, 32, 18)
        val tinted = ambientLight(black, 32, 18, glow = red)
        val more = red(tinted, LIGHT_W / 2, 0) - red(plain, LIGHT_W / 2, 0)
        assertTrue("$more", more in 8..25)
    }
}
