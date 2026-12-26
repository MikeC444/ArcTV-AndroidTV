package com.mangotv.app.data.streaming

import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.network.GroupTitleDto
import com.mangotv.app.data.network.GroupTitlesResponse
import com.mangotv.app.data.network.NewEpisodeDto
import com.mangotv.app.data.network.NewEpisodesResponse
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceGroupsTest {
    private val london = ZoneId.of("Europe/London")
    private val now = ZonedDateTime.of(2026, 12, 26, 15, 0, 0, 0, london) // a Saturday

    private fun episode(show: String, day: Int, hour: Int = 9, weight: Int = 50, season: Int = 1, number: Int? = 1) = NewEpisode(
        Content(id = show, type = ContentType.TV_SHOW, title = show, description = "", posterUrl = null, backdropUrl = null), season, number, ZonedDateTime.of(2026, 12, day, hour, 0, 0, 0, london).toInstant(), weight
    )

    @Test
    fun `a chosen group has its own heading, and one the service does not have has none`() {
        assertEquals("Pixar on Disney+", groupHeading("disney", "Disney+", "pixar"))
        assertEquals("HBO Originals", groupHeading("max", "HBO Max", "originals"))
        assertEquals("DC on HBO Max", groupHeading("max", "HBO Max", "dc"))
        assertNull(groupHeading("peacock", "Peacock", "comfort")) // cannot be listed
        assertNull(groupHeading("disney", "Disney+", "dc"))
        assertNull(groupHeading("disney", "Disney+", null))
        assertNull(groupHeading("netflix", "Netflix", "pixar"))
    }

    @Test
    fun `the week is Monday to Sunday, each day with its shows, the best known first and each once`() {
        val week = weekOf(listOf(episode("A", 21), episode("B", 21, weight = 90), episode("A", 21, hour = 20, number = 2), episode("C", 27), episode("D", 28)), now)
        assertEquals(LocalDate.of(2026, 12, 21), week.first().first)
        assertEquals(LocalDate.of(2026, 12, 27), week.last().first)
        assertEquals(listOf("B", "A"), week[0].second.map { it.content.id })
        assertEquals(2, week[0].second[1].number)
        assertEquals(listOf(2, 0, 0, 0, 0, 0, 1), week.map { it.second.size })
        assertEquals(LocalDate.of(2026, 12, 21), firstDay(week = true, LocalDate.of(2026, 12, 27)))
    }

    @Test
    fun `the latest are those of the last days that are out, today's first`() {
        val list = latestEpisodes(listOf(episode("old", 19), episode("later", 26, hour = 21), episode("today", 26), episode("known", 25, weight = 90), episode("yesterday", 25), episode("known", 22)), now)
        assertEquals(listOf("today" to 0, "known" to 1, "yesterday" to 1), list.map { it.first.content.id to it.second })
        assertEquals(LocalDate.of(2026, 12, 20), firstDay(week = false, now.toLocalDate()))
    }

    @Test
    fun `an episode is called by its season and number`() {
        assertEquals("S2 E12", episode("A", 21, season = 2, number = 12).label)
        assertEquals("S2", episode("A", 21, season = 2, number = null).label)
        assertEquals("Episode 7", episode("A", 21, season = 2026, number = 7).label)
        assertEquals("Episode", episode("A", 21, season = 2026, number = null).label)
    }

    @Test
    fun `answers are kept, failures are not, and nothing is thrown`() = runBlocking {
        var clock = 0L
        var asked = 0
        var down = true
        val repository = ServiceGroupsRepository(now = { clock }, askEpisodes = { _, _ ->
            asked++
            NewEpisodesResponse(true, listOf(NewEpisodeDto("tt1", "Show", season = 1, airs = "2026-12-20T01:00:00.000Z"), NewEpisodeDto("tt2", "Bad", season = 1, airs = "soon")))
        }) { _, _, type, _ ->
            asked++
            if (down) error("offline")
            GroupTitlesResponse(true, listOf(GroupTitleDto("tt1", type.name, "One", genres = listOf("Crime"), seasons = 9), GroupTitleDto("tt2", "GAME", "Not a title")), 1, 3)
        }
        assertNull(repository.page("disney", "pixar", ContentType.MOVIE, 1, "addon"))
        down = false
        repeat(2) {
            val page = repository.page("disney", "pixar", ContentType.MOVIE, 1, "addon")!!
            assertEquals(3, page.totalPages)
            val title = page.items.single()
            assertEquals(9, title.seasons)
            assertEquals("addon", title.content.providerId)
            assertEquals("crime", title.content.genres.single().id)
        }
        assertEquals(2, asked)
        repeat(2) { assertEquals("Show", repository.episodes("hulu", "2026-12-20", "addon")!!.single().content.title) }
        assertEquals(3, asked)
        clock += 31 * 60_000
        repository.episodes("hulu", "2026-12-20", "addon")
        assertEquals(4, asked)
        val off = ServiceGroupsRepository(askEpisodes = { _, _ -> NewEpisodesResponse() }) { _, _, _, _ -> GroupTitlesResponse() }
        assertNull(off.episodes("hulu", "2026-12-20", "addon"))
        assertNull(off.page("disney", "pixar", ContentType.MOVIE, 1, "addon"))
    }

    @Test
    fun `every service with a row of its own is a known one`() {
        assertTrue(SERVICE_FEATURES.keys.all { com.mangotv.app.data.provider.streamingServiceById(it) != null })
    }
}
