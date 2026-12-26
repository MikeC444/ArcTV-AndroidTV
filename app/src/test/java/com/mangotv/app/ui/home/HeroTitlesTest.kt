package com.mangotv.app.ui.home

import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HeroTitlesTest {
    private fun title(id: String, wide: Boolean = true) =
        Content(id = id, type = ContentType.MOVIE, title = id, description = "", posterUrl = "p/$id", backdropUrl = if (wide) "b/$id" else "p/$id")

    private fun titles(range: IntRange, wide: Boolean = true) = range.map { title("t$it", wide) }
    private fun grow(current: List<Content>, pool: List<Content>, complete: Boolean = false) = growHeroTitles(current, pool, 10, complete, Random(1))

    @Test
    fun `it waits for three titles with a wide picture`() {
        assertTrue(grow(emptyList(), emptyList()).isEmpty())
        assertTrue(grow(emptyList(), titles(1..2) + titles(3..6, wide = false)).isEmpty())
        assertEquals(setOf("t1", "t2", "t3"), grow(emptyList(), titles(1..3) + titles(4..5, wide = false)).map { it.id }.toSet())
    }

    @Test
    fun `an addon with posters only still gets a featured title`() {
        assertEquals(10, grow(emptyList(), titles(1..12, wide = false)).size)
    }

    @Test
    fun `what is on the screen stays where it is, and others join after it`() {
        val shown = titles(1..3)
        val grown = grow(shown, titles(1..6) + titles(7..9, wide = false))
        assertEquals(listOf("t1", "t2", "t3"), grown.take(3).map { it.id })
        assertEquals(setOf("t4", "t5", "t6"), grown.drop(3).map { it.id }.toSet())
        assertSame(shown, grow(shown, titles(1..3)))
        val full = titles(1..10)
        assertSame(full, grow(full, titles(1..40), complete = true))
    }

    @Test
    fun `once every addon has answered it makes do with what there is, wide pictures first`() {
        val all = grow(emptyList(), titles(1..2, wide = false) + title("w"), complete = true)
        assertEquals("w", all.first().id)
        assertEquals(3, all.size)
    }
}
