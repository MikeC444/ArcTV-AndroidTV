package com.mangotv.app.data.search

import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.Genre
import com.mangotv.app.data.model.HomeSection
import com.mangotv.app.data.model.Stream
import com.mangotv.app.data.network.WhereToWatchResponse
import com.mangotv.app.data.provider.CatalogProvider
import com.mangotv.app.data.provider.HomeRowPreferences
import com.mangotv.app.ui.search.searchIdeas
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as the web app's `serviceQuery.test.ts` and `bestMatch.test.ts`, and what a search that names a streaming service shows. */
class ServiceSearchTest {
    private fun parsed(q: String) = parseServiceQuery(q)?.let { listOf(it.service, it.rest, it.type, it.unsure) }

    @Test
    fun `knows a service typed on its own, however it is written`() {
        assertEquals(listOf("netflix", "", null, false), parsed("Netflix"))
        for (q in listOf("disney+", "Disney Plus", "disneyplus", "disney +")) assertEquals(q, listOf("disney", "", null, false), parsed(q))
        assertEquals(listOf("prime", "", null, false), parsed("amazon prime"))
        assertEquals(listOf("max", "", null, false), parsed("hbo"))
        assertEquals(listOf("iplayer", "", null, false), parsed("bbc iplayer"))
    }

    @Test
    fun `takes the service off either end of a title`() {
        assertEquals(listOf("netflix", "Stranger Things", null, false), parsed("Stranger Things netflix"))
        assertEquals(listOf("netflix", "stranger things", null, false), parsed("netflix stranger things"))
        assertEquals(listOf("netflix", "dark", null, false), parsed("dark on netflix"))
        assertEquals(listOf("disney", "Wall-E", null, false), parsed("Wall-E (Disney+)"))
        assertEquals(listOf("prime", "the boys", null, false), parsed("the boys - prime video"))
    }

    @Test
    fun `understands movies and shows`() {
        assertEquals(listOf("netflix", "", ContentType.MOVIE, false), parsed("netflix movies"))
        assertEquals(listOf("hulu", "", ContentType.TV_SHOW, false), parsed("tv shows on hulu"))
        assertEquals(listOf("netflix", "scary movie", null, false), parsed("scary movie netflix"))
    }

    @Test
    fun `is unsure about words that are often part of a title, and leaves every other search alone`() {
        assertEquals(listOf("max", "mad", null, true), parsed("mad max"))
        assertEquals(listOf("discovery", "star trek", null, true), parsed("star trek discovery"))
        for (q in listOf("", "stranger things", "netf", "maximum", "skyfall", "the netflix story", "sky's")) assertNull(q, parsed(q))
    }

    @Test
    fun `has the names other lists use`() {
        assertTrue("disney plus" in serviceNames("disney"))
        assertTrue("amazon prime video" in serviceNames("prime"))
        for (name in serviceNames("prime") + serviceNames("max")) assertTrue(name, Regex("[a-z0-9 ]{2,30}").matches(name))
    }

    private fun t(title: String, type: ContentType = ContentType.MOVIE, year: Int? = null, id: String = title, genres: List<String> = emptyList()) =
        Content(id, type, title, "", null, null, year = year, providerId = "a", genres = genres.map { Genre(it, it) })

    @Test
    fun `the best match comes first`() {
        val show = ContentType.TV_SHOW
        assertEquals("Batman", bestMatch("batman", listOf(listOf(t("Batman Begins"), t("Batman"))))?.title)
        assertEquals("Breaking Bad", bestMatch("Breaking bad", listOf(listOf(t("El Camino: A Breaking Bad Movie")), listOf(t("Breaking Bad", show))))?.title)
        assertEquals(show, bestMatch("fargo", listOf(listOf(t("Fargo", year = 1996)), listOf(t("Fargo", show, 2014))))?.type)
        assertEquals(ContentType.MOVIE, bestMatch("batman", listOf(listOf(t("Batman Begins"), t("Batman", year = 1989)), listOf(t("Batman", show, 1966))))?.type)
        assertEquals("Amélie", bestMatch("amelie", listOf(listOf(t("Amelia"), t("Amélie"))))?.title)
        assertEquals("Spider-Man", bestMatch("spider man", listOf(listOf(t("Spider-Verse"), t("Spider-Man"))))?.title)
        assertEquals("The Odyssey", bestMatch("odyssey", listOf(listOf(t("Odyssey 5"), t("The Odyssey"))))?.title)
        assertEquals("Fast & Furious", bestMatch("fast and furious", listOf(listOf(t("2 Fast"), t("Fast & Furious"))))?.title)
        assertEquals("Batman", bestMatch("bat", listOf(listOf(t("Combat"), t("Batman"), t("Batwoman"))))?.title)
        assertEquals("Inception", bestMatch("nolan", listOf(listOf(t("Inception"), t("Tenet"))))?.title)
        assertNull(bestMatch("x", listOf(emptyList(), emptyList())))
        assertEquals(listOf("b", "a", "s"), inOneList("b", listOf(listOf(t("a"), t("b")), listOf(t("s", show)))).map { it.title })
    }

    private open inner class Addon(override val id: String = "a", val titles: List<Content> = emptyList(), val service: String? = null, val has: List<Content> = emptyList(), val waits: Long = 0) : CatalogProvider {
        val asked = CopyOnWriteArrayList<String>()
        override val name = id
        override fun getHomeSections() = flowOf(emptyList<HomeSection>())
        override suspend fun getDetails(type: ContentType, id: String): Content? = null
        override suspend fun getStreams(type: ContentType, id: String, season: Int?, episode: Int?) = emptyList<Stream>()
        override suspend fun getSectionsByType(type: ContentType, genre: String?) = emptyList<HomeSection>()
        override suspend fun getAvailableGenres() = emptyList<String>()
        override suspend fun getGenreSection(genre: String): HomeSection? = null
        override suspend fun getMoreItemsByType(type: ContentType, page: Int, genre: String?) = emptyList<Content>()
        override suspend fun getMoreGenreItems(genre: String, page: Int) = emptyList<Content>()
        override fun streamingServices() = listOfNotNull(service)
        override suspend fun getServiceItems(service: String) = has
        override suspend fun search(query: String, onPartial: ((List<Content>) -> Unit)?): List<Content> {
            asked += query
            delay(waits)
            return titles.filter { plain(query) in plain(it.title) }
        }
    }

    private val lookups = CopyOnWriteArrayList<List<String>>()
    private val answers = HashMap<String, String>()
    private var knows = true
    private var tmdb = emptyList<Content>()
    private val where = WhereToWatchRepository({ "GB" }, popular = { _, type, _ -> tmdb.filter { it.type == type } }) { names, titles, region ->
        assertEquals("GB", region)
        assertTrue("netflix" in names)
        lookups += titles
        if (!knows) error("down")
        WhereToWatchResponse(true, titles.associate { it.substringAfter(":") to (answers[it.substringAfter(":")] ?: "no") })
    }

    private fun search(query: String, vararg addons: CatalogProvider, anyGenre: Boolean = true): List<SearchFound> = runBlocking {
        val shown = CopyOnWriteArrayList<SearchFound>()
        TitleSearch(where).run(addons.toList(), query, anyGenre) { shown += it }
        shown
    }
    private fun sections(found: SearchFound, blocked: Set<String> = emptySet()) =
        serviceSections(found.service!!, inOneList(found.service!!.asked.rest.ifEmpty { found.query }, listOf(found.anime, found.movies, found.tvShows)), blocked).map { it.title to it.items.map { t -> t.id } }

    private val things = t("Stranger Things", ContentType.TV_SHOW, id = "tt1")
    private val beyond = t("Beyond Stranger Things", ContentType.TV_SHOW, id = "tt2")
    private val other = t("Stranger Things Happen", id = "tt3")

    @Test
    fun `a title with a service - the ones on it first, the rest under Other matches`() {
        answers += mapOf("tt1" to "here", "tt2" to "elsewhere")
        val addon = Addon(titles = listOf(other, beyond, things))
        val last = search("stranger things netflix", addon).last()
        assertEquals("only the title is looked for", listOf("stranger things"), addon.asked)
        assertFalse(last.loading)
        assertEquals(listOf("On Netflix" to listOf("tt1"), "Other matches" to listOf("tt3", "tt2")), sections(last))
        assertTrue((last.service as ServiceHits.Where).looked)
        search("stranger things on netflix", addon)
        assertEquals("what is known is not asked again", 1, lookups.size)
    }

    @Test
    fun `only abroad, and not at all`() {
        answers += mapOf("tt1" to "elsewhere")
        assertEquals(listOf("On Netflix in other countries" to listOf("tt1"), "Other matches" to listOf("tt3")), sections(search("stranger things netflix", Addon(titles = listOf(things, other))).last()))
        assertEquals(listOf("Other matches" to listOf("tt3")), sections(search("stranger things happen netflix", Addon(titles = listOf(other))).last()))
    }

    @Test
    fun `without the server's answer the addon's own list of the service says what is on it`() {
        knows = false
        val last = search("stranger things netflix", Addon(titles = listOf(things, other), service = "netflix", has = listOf(things))).last()
        assertEquals(listOf("On Netflix" to listOf("tt1"), "Other matches" to listOf("tt3")), sections(last))
        assertFalse((last.service as ServiceHits.Where).looked)
    }

    @Test
    fun `a service alone shows what is on it, and titles with that name`() {
        val on = List(70) { t("On $it", if (it % 2 == 0) ContentType.MOVIE else ContentType.TV_SHOW, id = "n$it") }
        val named = t("Netflix vs. the World", id = "v")
        val addon = Addon(titles = listOf(named, on[0]), service = "netflix", has = on)
        val shown = sections(search("netflix", addon).last())
        assertEquals(listOf("Netflix movies & TV shows", "Titles with that name"), shown.map { it.first })
        assertEquals(60, shown[0].second.size)
        assertEquals(listOf("v"), shown[1].second)
        assertEquals("Netflix TV shows", sections(search("netflix shows", addon).last()).single().first)
        assertEquals(35, sections(search("netflix shows", addon).last()).single().second.size)
        assertTrue(lookups.isEmpty())
    }

    @Test
    fun `no addon has the service - TMDB's popular ones, but not for someone with blocked genres`() {
        tmdb = listOf(t("Film", id = "f"), t("Show", ContentType.TV_SHOW, id = "s"))
        assertEquals(listOf("f", "s"), sections(search("netflix", Addon()).last())[0].second)
        assertNull("an ordinary search then", search("netflix", Addon(), anyGenre = false).last().service)
    }

    @Test
    fun `nothing known of the service - an ordinary search`() {
        val last = search("netflix", Addon(titles = listOf(t("The Netflix Effect")))).last()
        assertNull(last.service)
        assertEquals(1, last.movies.size)
    }

    @Test
    fun `mad max is a film, not a search on HBO Max`() {
        val addon = Addon(titles = listOf(t("Mad Max: Fury Road", id = "tt5")))
        val last = search("mad max", addon).last()
        assertNull(last.service)
        assertFalse(last.loading)
        assertEquals(listOf("tt5"), last.movies.map { it.id })
        assertEquals("asked once", listOf("mad max"), addon.asked)
    }

    @Test
    fun `a blocked genre stays out of the service's list`() {
        val last = search("netflix", Addon(service = "netflix", has = listOf(t("A", id = "a1", genres = listOf("Horror")), t("B", id = "b1")))).last()
        assertEquals(listOf("b1"), sections(last, setOf("horror"))[0].second)
    }

    @Test
    fun `an ordinary search tells of each addon as it answers, and of one that fails`() {
        val slow = Addon("b", titles = listOf(t("Dune Two", id = "tt8")), waits = 80)
        val broken = object : Addon("c") { override suspend fun search(query: String, onPartial: ((List<Content>) -> Unit)?): List<Content> = error("no") }
        val shown = search("dune", Addon(titles = listOf(t("Dune", id = "tt7"))), slow, broken)
        assertTrue(shown.any { it.loading && it.movies.map { m -> m.id } == listOf("tt7") })
        assertEquals(listOf("tt7", "tt8"), shown.last().movies.map { it.id })
        assertFalse(shown.last().unreachable)
        assertTrue(search("dune", broken).last().unreachable)
    }

    @Test
    fun `a cancelled search says nothing any more`() = runBlocking {
        val shown = CopyOnWriteArrayList<SearchFound>()
        val never = object : Addon("n") { override suspend fun search(query: String, onPartial: ((List<Content>) -> Unit)?): List<Content> = awaitCancellation() }
        val job = launch(Dispatchers.Default) { TitleSearch(where).run(listOf(never), "dune", true) { shown += it } }
        delay(50)
        job.cancel()
        job.join()
        assertTrue(shown.isEmpty())
    }

    @Test
    fun `before anything is typed - Home's Popular row, or its first that is not hidden`() {
        fun row(title: String, vararg items: Content) = HomeSection("id:$title", title, items.toList())
        val rows = listOf(row("Drama", t("d")), row("Popular", t("p"), t("p"), t("h", genres = listOf("Horror"))))
        val ideas = searchIdeas(rows, HomeRowPreferences(), setOf("horror"))!!
        assertEquals("Popular right now", ideas.title)
        assertEquals(listOf("p"), ideas.items.map { it.id })
        assertEquals("Drama", searchIdeas(rows, HomeRowPreferences(hiddenRowIds = setOf("id:Popular")), emptySet())!!.title)
        assertNull(searchIdeas(emptyList(), HomeRowPreferences(), emptySet()))
    }
}
