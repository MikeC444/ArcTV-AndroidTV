package com.mangotv.app.data.similar

import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.Genre
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** [closestByGenre] is the web app's `domain/similar.test.ts`; [moreLikeThis] is what its title page does (`state/detailData.ts`). */
class MoreLikeThisTest {
    private fun title(id: String, genres: List<String>, type: ContentType = ContentType.MOVIE, rating: Double? = null) =
        Content(id = id, type = type, title = id, description = "", posterUrl = null, backdropUrl = null, year = 2020, rating = rating, genres = genres.map { Genre(it, it) }, providerId = "a")

    private val heat = title("heat", listOf("crime", "drama", "thriller"))

    @Test
    fun `puts the most shared genres first, then the best rated, and wants two in common`() {
        val pool = listOf(
            heat, title("pride", listOf("drama", "romance")), title("low", listOf("crime", "drama", "thriller"), rating = 5.0),
            title("high", listOf("crime", "drama", "thriller"), rating = 8.0), title("loose", listOf("crime", "drama", "action", "comedy"))
        )
        assertEquals(listOf("high", "low", "loose"), closestByGenre(heat, pool).map { it.id })
    }

    @Test
    fun `keeps films with films, takes one genre when the title has only one, and none when it has none`() {
        assertEquals(emptyList<Content>(), closestByGenre(heat, listOf(title("show", listOf("crime", "drama"), ContentType.TV_SHOW))))
        assertEquals(listOf("b"), closestByGenre(title("a", listOf("horror")), listOf(title("b", listOf("horror", "comedy")))).map { it.id })
        assertEquals(emptyList<Content>(), closestByGenre(title("a", emptyList()), listOf(title("b", listOf("horror")))))
    }

    private fun rows(recommended: suspend () -> List<Content>, blocked: Set<String> = emptySet(), addon: suspend () -> List<Content> = { error("the whole catalogue was asked for") }) =
        runBlocking { moreLikeThis(heat, blocked, recommended, addon).toList().map { row -> row.map { it.id } } }

    @Test
    fun `with enough from the server that is the row, and the addon is not asked`() {
        val twenty = List(20) { title("s$it", listOf("crime")) }
        assertEquals(listOf(List(15) { "s$it" }), rows({ listOf(heat) + twenty }))
    }

    @Test
    fun `leaves out blocked genres`() {
        val row = rows({ List(10) { title("s$it", listOf(if (it < 2) "Horror" else "crime")) } }, blocked = setOf("horror")).single()
        assertFalse("s0" in row || "s1" in row)
        assertEquals(8, row.size)
    }

    @Test
    fun `too few are shown at once and completed with the addon's closest`() {
        val server = listOf(title("s", listOf("crime")))
        val addon = listOf(title("s", listOf("crime", "drama")), title("near", listOf("crime", "drama")), title("far", listOf("comedy")))
        assertEquals(listOf(listOf("s"), listOf("s", "near")), rows({ server }, addon = { addon }))
    }

    @Test
    fun `says so, once, when nothing can be had`() {
        assertEquals(listOf(emptyList<String>()), rows({ error("offline") }, addon = { error("offline") }))
        assertEquals(listOf(listOf("s")), rows({ listOf(title("s", listOf("crime"))) }, addon = { error("offline") }))
    }
}
