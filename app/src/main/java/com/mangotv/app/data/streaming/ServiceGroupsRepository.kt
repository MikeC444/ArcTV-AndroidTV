package com.mangotv.app.data.streaming

import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.Genre
import com.mangotv.app.data.network.GroupTitleDto
import com.mangotv.app.data.network.GroupTitlesResponse
import com.mangotv.app.data.network.NewEpisodeDto
import com.mangotv.app.data.network.NewEpisodesResponse
import java.time.Instant
import kotlinx.coroutines.CancellationException

/** A title of a group, and how many seasons it has where the row is about that. */
data class GroupTitle(val content: Content, val seasons: Int?)

/** One page (about 20 titles) of a group. */
class GroupPage(val items: List<GroupTitle>, val totalPages: Int)

/** An episode that came, or comes, to a service at [airs]. */
data class NewEpisode(val content: Content, val season: Int, val number: Int?, val airs: Instant, val weight: Int)

/**
 * What only one service has: the titles of its groups and its new episodes, from the web app's server (the web app's `state/serviceGroups.ts`). Answers are
 * kept while the app is open, so coming back to a page finds it as it was; failures never are. Never throws: what cannot be had is null.
 */
class ServiceGroupsRepository(
    private val now: () -> Long = System::currentTimeMillis,
    private val askEpisodes: suspend (service: String, from: String) -> NewEpisodesResponse,
    private val askTitles: suspend (service: String, group: String, type: ContentType, page: Int) -> GroupTitlesResponse
) {
    private val pages = lastUsed<GroupTitlesResponse>(MOST_PAGES)
    private val episodeLists = lastUsed<Pair<Long, NewEpisodesResponse>>(4)

    /** [providerId] is the addon the titles open through. */
    suspend fun page(service: String, group: String, type: ContentType, page: Int, providerId: String): GroupPage? {
        val key = "$service|$group|$type|$page"
        val answer = synchronized(pages) { pages[key] }
            ?: orNull { askTitles(service, group, type, page) }?.takeIf { it.available }?.also { synchronized(pages) { pages[key] = it } }
            ?: return null
        return GroupPage(answer.items.mapNotNull { it.toGroupTitle(providerId) }, answer.totalPages)
    }

    /** Every episode of the week from [from] ("2026-12-21"). */
    suspend fun episodes(service: String, from: String, providerId: String): List<NewEpisode>? {
        val key = "$service|$from"
        val answer = synchronized(episodeLists) { episodeLists[key] }?.takeIf { now() - it.first < EPISODES_MS }?.second
            ?: orNull { askEpisodes(service, from) }?.takeIf { it.available }?.also { synchronized(episodeLists) { episodeLists[key] = now() to it } }
            ?: return null
        return answer.episodes.mapNotNull { it.toNewEpisode(providerId) }
    }

    private suspend fun <T> orNull(ask: suspend () -> T): T? = try {
        ask()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun <T> lastUsed(most: Int) = object : LinkedHashMap<String, T>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, T>?) = size > most
    }

    private companion object {
        const val EPISODES_MS = 30L * 60_000
        const val MOST_PAGES = 60
    }
}

private fun genres(names: List<String>) = names.map { Genre(it.lowercase(), it) }

private fun GroupTitleDto.toGroupTitle(providerId: String): GroupTitle? {
    val contentType = ContentType.values().firstOrNull { it.name == type } ?: return null
    return GroupTitle(
        Content(id = imdbId, type = contentType, title = title, description = overview, posterUrl = poster, backdropUrl = backdrop, year = year, rating = rating, genres = genres(genres), providerId = providerId),
        seasons?.takeIf { it > 0 }
    )
}

private fun NewEpisodeDto.toNewEpisode(providerId: String): NewEpisode? {
    val at = runCatching { Instant.parse(airs) }.getOrNull() ?: return null
    val content = Content(id = imdbId, type = ContentType.TV_SHOW, title = show, description = overview, posterUrl = poster, backdropUrl = null, year = year, genres = genres(genres), providerId = providerId)
    return NewEpisode(content, season, number, at, weight)
}
