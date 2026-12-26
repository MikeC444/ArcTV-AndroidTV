package com.mangotv.app.data.search

import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.provider.withoutBlocked

/** Titles under a heading of their own. */
data class SearchSection(val title: String, val items: List<Content>)

/** What a search that named a streaming service found out about it. */
sealed interface ServiceHits {
    val asked: ServiceQuery

    /** "netflix": what is on it. */
    class Titles(override val asked: ServiceQuery, val titles: List<Content>) : ServiceHits

    /** "stranger things netflix": where each of the titles found can be seen. [looked] is true when that is JustWatch's data, which must be named. */
    class Where(override val asked: ServiceQuery, val where: Map<String, OnService>, val looked: Boolean) : ServiceHits
}

/** How many of a service's titles Search shows; its own page has them all. */
internal const val SERVICE_TITLES = 60

private val ARTICLE = Regex("^(the|a|an) ")

/**
 * The one title to put first for a search: the exact name first, then a name that starts with what was typed, then one that has it in it. Within a list equals
 * go by the addons' own order (most relevant first); a film and a show that fit equally well go by the newer one.
 */
fun bestMatch(query: String, lists: List<List<Content>>): Content? {
    val q = plain(query)
    fun fit(content: Content): Int {
        val title = plain(content.title)
        val bare = ARTICLE.replace(title, "")
        return when {
            title == q -> 4
            bare == q -> 3
            title.startsWith(q) || bare.startsWith(q) -> 2
            q in title -> 1
            else -> 0
        }
    }
    return lists.mapNotNull { list -> list.map { it to fit(it) }.maxByOrNull { it.second } }
        .maxWithOrNull(compareBy({ it.second }, { it.first.year ?: 0 }))?.first
}

/** Takes one of each list in turn. */
internal fun <T> inTurn(lists: List<List<T>>): List<T> = (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }

/** Every kind in one list: the best match first, and then the kinds in turn. */
fun inOneList(query: String, lists: List<List<Content>>): List<Content> = (listOfNotNull(bestMatch(query, lists)) + inTurn(lists)).distinctBy { it.id }

/** What to show, under which headings, for a search that named a service. [list] is what was found by the title. */
fun serviceSections(hits: ServiceHits, list: List<Content>, blocked: Set<String>): List<SearchSection> {
    val name = hits.asked.name
    return when (hits) {
        is ServiceHits.Titles -> {
            val kind = when (hits.asked.type) { ContentType.MOVIE -> "movies"; ContentType.TV_SHOW -> "TV shows"; null -> "movies & TV shows" }
            listOf(SearchSection("$name $kind", hits.titles.withoutBlocked(blocked).take(SERVICE_TITLES)), SearchSection("Titles with that name", list))
        }
        is ServiceHits.Where -> {
            fun at(where: OnService) = list.filter { (hits.where[it.id] ?: OnService.NO) == where }
            val here = at(OnService.HERE)
            if (here.isNotEmpty()) listOf(SearchSection("On $name", here), SearchSection("Other matches", list - here.toSet()))
            else listOf(SearchSection("On $name in other countries", at(OnService.ELSEWHERE)), SearchSection("Other matches", at(OnService.NO)))
        }
    }.filter { it.items.isNotEmpty() }
}
