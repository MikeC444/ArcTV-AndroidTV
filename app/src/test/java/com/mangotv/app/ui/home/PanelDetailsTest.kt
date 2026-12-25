package com.mangotv.app.ui.home

import com.mangotv.app.data.addon.trailerIdsOf
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.Genre
import com.mangotv.app.data.model.WatchProgress
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PanelDetailsTest {

    private fun title(type: ContentType, rating: Double? = null, reason: String? = null, progress: WatchProgress? = null) =
        Content(id = "tt1", type = type, title = "T", description = "", posterUrl = null, backdropUrl = null, rating = rating, recommendReason = reason, watchProgress = progress)

    private val details = PanelDetails(null, null, null, "Drama", 2022, "TV-MA", 47, 8.7, 2, emptyList())

    @Test
    fun `what the row does not know is filled in from the details, and what nobody knows is left out`() {
        assertEquals(listOf("Show", "Drama", "2022", "2 Seasons", "TV-MA"), panelFacts(title(ContentType.TV_SHOW), details))
        assertEquals(listOf("Movie", "Drama", "2022", "47m", "TV-MA"), panelFacts(title(ContentType.MOVIE), details))
        assertEquals(listOf("Movie"), panelFacts(title(ContentType.MOVIE), null))
        assertEquals("1 Season", panelFacts(title(ContentType.TV_SHOW), details.copy(seasons = 1))[3])
        val own = title(ContentType.MOVIE).copy(year = 2014, runtimeMinutes = 169, genres = listOf(Genre("a", "Adventure")))
        assertEquals("the row's own facts win", listOf("Movie", "Adventure", "2014", "2h 49m", "TV-MA"), panelFacts(own, details))
    }

    @Test
    fun `the chip says where you are, else why it was picked, else its rating`() {
        val watching = title(ContentType.TV_SHOW, rating = 9.0, progress = WatchProgress(31 * 60_000L, 54 * 60_000L, 2, 4))
        assertEquals("▶  S2 E4 · 23m left", panelNote(watching, null, continueWatching = true))
        assertEquals("▶  1h 5m left", panelNote(title(ContentType.MOVIE, progress = WatchProgress(0, 65 * 60_000L)), null, continueWatching = true))
        assertNull("nothing known about how long it is", panelNote(title(ContentType.MOVIE, progress = WatchProgress(5, 0)), null, continueWatching = true))
        assertEquals("👍  Because you liked Dune", panelNote(title(ContentType.MOVIE, 8.0, "Because you liked Dune"), null, false))
        assertEquals("⭐  8.7 on IMDb", panelNote(title(ContentType.TV_SHOW), details, false))
        assertNull(panelNote(title(ContentType.TV_SHOW), null, false))
    }

    @Test
    fun `trailer ids come from both of an addon's lists, once each, and anything odd is dropped`() {
        fun json(text: String) = Json.parseToJsonElement(text)
        assertEquals(
            listOf("LY19rHKAaAg", "R8teZZ-loaI"),
            trailerIdsOf(json("""[{"title":"x","ytId":"LY19rHKAaAg"}]"""), json("""[{"source":"LY19rHKAaAg","type":"Trailer"},{"source":"R8teZZ-loaI"},{"source":"no"},{"source":7},"x",null]"""))
        )
        assertEquals(emptyList<String>(), trailerIdsOf(null, json("\"not a list\"")))
        assertEquals(emptyList<String>(), trailerIdsOf(json("{}"), null))
    }

    @Test
    fun `search comes first in the bar`() {
        assertEquals(listOf("Search", "Home", "Movies", "TV Shows", "My List", "Settings"), navBarOrder(MangoNavItems))
    }
}
