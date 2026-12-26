package com.mangotv.app.data.search

import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.network.WhereToWatchResponse
import com.mangotv.app.data.provider.CatalogProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/** On the service in the viewer's country, only in other countries, or not on it. */
enum class OnService { HERE, ELSEWHERE, NO }

/** Which titles are on a streaming service, and what a service has (the web app's `state/whereToWatch.ts`). Answers are kept while the app is open. Never throws. */
class WhereToWatchRepository(
    private val region: () -> String,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    /** The most popular titles of a service from TMDB, for one that no addon has; [providerId] is the addon they open through. */
    private val popular: suspend (service: String, type: ContentType, providerId: String) -> List<Content>,
    private val ask: suspend (names: List<String>, titles: List<String>, region: String) -> WhereToWatchResponse
) {
    private val known = lastUsed<OnService>(MOST_KNOWN)
    /** Titles being asked about now: results arrive addon by addon, each time with the earlier ones among them. Each answers whether the server knew. */
    private val pending = HashMap<String, Deferred<Boolean>>()
    private val lists = lastUsed<List<Content>>(MOST_LISTS)

    /**
     * What a streaming service has: its installed addons' lists, else (no addon has the service) the most popular titles from TMDB. TMDB's titles carry no
     * genres, so [anyGenre] must be false for someone with blocked genres: they get the addons' titles only.
     */
    suspend fun serviceTitles(providers: List<CatalogProvider>, service: String, anyGenre: Boolean): List<Content> {
        val key = "${providers.joinToString(",") { it.id }}|$service|$anyGenre"
        synchronized(lists) { lists[key] }?.let { return it }
        val found = coroutineScope {
            val own = providers.filter { service in it.streamingServices() }.map { async { listOrNone { it.getServiceItems(service) } } }.awaitAll()
            inTurn(own).distinctBy { it.id }.ifEmpty {
                val opener = providers.firstOrNull()?.takeIf { anyGenre } ?: return@ifEmpty emptyList()
                inTurn(listOf(ContentType.MOVIE, ContentType.TV_SHOW).map { async { listOrNone { popular(service, it, opener.id) } } }.awaitAll()).distinctBy { it.id }
            }
        }
        if (found.isNotEmpty()) synchronized(lists) { lists[key] = found }
        return found
    }

    /**
     * Which of these titles are on a service. Asked of the web app's server; where it cannot say, a title counts as on the service if the installed addons
     * list it there.
     */
    suspend fun onService(asked: ServiceQuery, titles: List<Content>, providers: List<CatalogProvider>): ServiceHits.Where {
        val country = region()
        fun key(id: String) = "${asked.service}|$country|$id"
        val looked = titles.filter { IMDB_ID.matches(it.id) }.take(LOOKUP_LIMIT)
        val waiting = synchronized(pending) {
            val missing = looked.filter { known[key(it.id)] == null && key(it.id) !in pending }
            if (missing.isNotEmpty()) {
                val run = scope.async { lookUp(asked.service, missing, country, ::key) }
                missing.forEach { pending[key(it.id)] = run }
            }
            looked.mapNotNull { pending[key(it.id)] }.distinct()
        }
        val answered = waiting.awaitAll().all { it }
        val places = synchronized(pending) { titles.associate { it.id to known[key(it.id)] } }
        // a title the server could not look up (no IMDb id, or no answer) goes by the addons' list
        val listed = if (places.values.any { it == null }) serviceTitles(providers, asked.service, anyGenre = false).map { it.id }.toSet() else emptySet()
        return ServiceHits.Where(asked, places.mapValues { (id, where) -> where ?: if (id in listed) OnService.HERE else OnService.NO }, looked = answered && looked.isNotEmpty())
    }

    // In the repository's own scope, so that an answer on its way is kept when someone types on
    private suspend fun lookUp(service: String, titles: List<Content>, country: String, key: (String) -> String): Boolean {
        val answer = try {
            withTimeoutOrNull(TIMEOUT_MS) { ask(serviceNames(service), titles.map { "${it.type.name}:${it.id}" }, country) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        synchronized(pending) {
            answer?.titles?.forEach { (id, where) -> OnService.values().find { it.name.equals(where, ignoreCase = true) }?.let { known[key(id)] = it } }
            titles.forEach { pending.remove(key(it.id)) }
        }
        return answer?.available == true
    }

    private suspend fun listOrNone(ask: suspend () -> List<Content>): List<Content> = try {
        withTimeoutOrNull(TIMEOUT_MS) { ask() }.orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    private fun <T> lastUsed(most: Int) = object : LinkedHashMap<String, T>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, T>?) = size > most
    }

    companion object {
        /** How many titles of one search are looked up (the server takes no more at once). */
        const val LOOKUP_LIMIT = 30
        private const val TIMEOUT_MS = 6_000L
        private const val MOST_KNOWN = 1_500
        private const val MOST_LISTS = 6
        private val IMDB_ID = Regex("tt\\d{1,10}")
    }
}
