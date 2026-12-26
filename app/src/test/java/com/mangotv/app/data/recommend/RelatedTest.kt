package com.mangotv.app.data.recommend

import com.mangotv.app.data.model.ContentType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Ported from the web app's `domain/recommend/related.test.ts`: the same titles and the same expectations. */
class RelatedTest {
    private fun said(id: String, feedback: Feedback? = Feedback.LIKE, inWatchlist: Boolean = false) = InteractionInput(id, id.uppercase(), feedback, inWatchlist = inWatchlist)

    private val cartoon = listOf("animation", "adventure", "comedy")
    private fun film(id: String, rating: Double? = 7.0, year: Int = 2010, type: ContentType = ContentType.MOVIE, genres: List<String> = cartoon) =
        Candidate(id, id, genres = genres, rating = rating, year = year, type = type)

    // -- which titles are asked what is like them

    @Test
    fun `takes a bounded number, others with another seed, and all of them when there are few`() {
        val many = collectInteractions(List(40) { said("l$it") } + List(9) { said("d$it", Feedback.DISLIKE) })
        val one = relatedSeeds(many, 1)
        assertEquals(RecommendConfig.RELATED_LIKED, one.count { it.weight > 0 })
        assertEquals(RecommendConfig.RELATED_DISLIKED, one.count { it.weight < 0 })
        assertEquals(one, relatedSeeds(many, 1))
        assertNotEquals(one, relatedSeeds(many, 2))
        assertEquals(3, relatedSeeds(collectInteractions(listOf(said("a"), said("b"), said("c", Feedback.DISLIKE)))).size)
    }

    // -- closeness to the profile's own titles

    @Test
    fun `counts the place in the list, being like several, how strong the signal is, and dislikes against it`() {
        val own = collectInteractions(listOf(said("a"), said("b"), said("saved", null, inWatchlist = true), said("no", Feedback.DISLIKE)))
        val near = closenessOf(mapOf("a" to listOf("both", "first", "last"), "b" to listOf("both", "x"), "saved" to listOf("mild"), "no" to listOf("bad", "last")), own)
        fun score(id: String) = near.getValue(id).score
        assertTrue(score("both") > score("first"))
        assertTrue(score("first") > score("last"))
        assertTrue(score("first") > score("mild"))
        assertTrue(score("bad") < 0)
        assertEquals(0.0, score("last"), 0.005) // as close to a liked one as to a disliked one
        assertEquals(listOf("a", "b"), near.getValue("both").sources.map { it.id })
        assertTrue(near.getValue("bad").sources.isEmpty())
    }

    // -- recommend() with what is like the profile's titles

    private fun run(own: List<InteractionInput>, pool: List<Candidate>, related: Related = emptyMap(), types: Map<String, ContentType> = emptyMap()) = runBlocking {
        recommend(
            EngineInput(
                interactions = collectInteractions(own),
                excludeIds = own.map { it.id }.toSet(),
                pool = pool,
                interactionRefs = own.associate { it.id to MovieRef(it.id, type = types[it.id] ?: ContentType.MOVIE) },
                loadFeatures = { refs, _ -> refs.associate { it.id to Features(cartoon, if (it.id.startsWith("show")) emptyList() else listOf("director of ${it.id}")) } },
                related = related
            )
        )
    }

    private fun ids(r: EngineResult) = r.items.map { it.id }
    private val kids = listOf(said("toys"), said("fish"), said("ice"))

    @Test
    fun `puts what is really like them before what only has the same genres, and says which one it is like`() {
        val result = run(kids, listOf(film("adult", rating = 9.5), film("toys2"), film("cars")), mapOf("toys" to listOf("toys2", "cars"), "fish" to listOf("cars")))
        assertEquals(listOf("cars", "toys2", "adult"), ids(result))
        assertEquals("Because you liked TOYS", result.items[1].reason)
    }

    @Test
    fun `does not put series before films because they list no director`() {
        val pool = List(30) { film("show$it", rating = 9.0, type = ContentType.TV_SHOW) } + List(30) { film("film$it") }
        assertTrue(ids(run(kids, pool)).none { it.startsWith("show") })
        val mixed = ids(run(kids + said("series"), pool, types = mapOf("series" to ContentType.TV_SHOW)))
        assertEquals(RecommendConfig.MAX_RESULTS, mixed.size)
        assertTrue(mixed.count { it.startsWith("show") } in 5..9) // its share: a quarter
    }

    @Test
    fun `leaves out what is not out yet, has no rating or a bad one, unless the addon gives no ratings`() {
        val nextYear = Calendar.getInstance().get(Calendar.YEAR) + 1
        val pool = listOf(film("good"), film("fine"), film("ok"), film("next year", year = nextYear), film("unrated", rating = null), film("bad", rating = 4.0))
        assertEquals(listOf("fine", "good", "ok"), ids(run(kids, pool)).sorted())
        assertEquals(listOf("fine", "good", "ok"), ids(run(emptyList(), pool)).sorted()) // the popular row too
        assertEquals(listOf("a", "b"), ids(run(kids, listOf(film("a", rating = null), film("b", rating = null)))).sorted())
    }

    @Test
    fun `puts the better rated of two alike first, but a good rating does not make up for being disliked`() {
        val result = run(
            listOf(said("toys"), said("fish"), said("saw", Feedback.DISLIKE)),
            listOf(film("so-so", rating = 6.0), film("great", rating = 8.5), film("saw2", rating = 9.9, genres = listOf("horror"))),
            mapOf("saw" to listOf("saw2"))
        )
        assertEquals(listOf("great", "so-so"), ids(result).take(2))
        assertTrue((result.items.find { it.id == "saw2" }?.score ?: -1.0) < 0.5)
    }
}
