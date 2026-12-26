package com.mangotv.app.data.search

import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.provider.CatalogProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/** How long Search waits for any one addon; a slow one is left behind instead of holding up everyone else's results. */
const val SEARCH_ADDON_TIMEOUT_MS = 6_000L

/** How long an ordinary word that is also a service ("max") waits to hear whether the whole search is a title ("mad max"). */
private const val TITLE_CHECK_MS = 2_000L

/** What a search has found so far. */
data class SearchFound(
    val query: String,
    val movies: List<Content> = emptyList(),
    val tvShows: List<Content> = emptyList(),
    /** What the addons that have anime catalogues found; without such an addon none is asked. */
    val anime: List<Content> = emptyList(),
    /** Slower addons are still answering. */
    val loading: Boolean = false,
    /** Not one addon could be asked. */
    val unreachable: Boolean = false,
    val animeAsked: Int = 0,
    val animeFailed: Int = 0,
    val animeDone: Boolean = true,
    /** Set when the search named a streaming service: the titles go under its own headings then. */
    val service: ServiceHits? = null
) {
    val empty: Boolean get() = movies.isEmpty() && tvShows.isEmpty() && anime.isEmpty()
    internal fun only(keep: (Content) -> Boolean) = copy(movies = movies.filter(keep), tvShows = tvShows.filter(keep), anime = anime.filter(keep))
}

/** What the addons have said so far, merged into one list (addon order is stable, so rows don't jump about), split into movies and shows. */
fun mergeSearchAnswers(answers: List<List<Content>?>): Pair<List<Content>, List<Content>> = mergeAnimeAnswers(answers).partition { it.type == ContentType.MOVIE }

/** What the anime addons have said so far, merged the same way. */
fun mergeAnimeAnswers(answers: List<List<Content>?>): List<Content> = inTurn(answers.filterNotNull()).distinctBy { it.id }

/**
 * Asks every addon at once and tells what there is after each answer. A search that names a streaming service (the web app's `Search.tsx`) shows what is on it
 * ("netflix"), or looks for the title alone and puts the ones on that service first ("stranger things netflix").
 */
class TitleSearch(private val whereToWatch: WhereToWatchRepository) {

    /** [anyGenre] is false for someone with blocked genres. [show] is called from any thread, but never twice at once, and not after the search was cancelled. */
    suspend fun run(providers: List<CatalogProvider>, query: String, anyGenre: Boolean, show: (SearchFound) -> Unit) {
        val asked = parseServiceQuery(query)
        if (asked == null || !onService(providers, query, asked, anyGenre, show)) titles(providers, query, show)
    }

    /** False when it turned out to be an ordinary search: a service nothing is known of. */
    private suspend fun onService(providers: List<CatalogProvider>, query: String, asked: ServiceQuery, anyGenre: Boolean, show: (SearchFound) -> Unit): Boolean {
        if (asked.rest.isEmpty()) {
            val titles = whereToWatch.serviceTitles(providers, asked.service, anyGenre).filter { asked.type == null || it.type == asked.type }
            if (titles.isEmpty()) return false
            val hits = ServiceHits.Titles(asked, titles)
            show(SearchFound(query, loading = asked.type == null, service = hits))
            if (asked.type != null) return true
            val shown = titles.take(SERVICE_TITLES).map { it.id }.toSet()
            val name = plain(query)
            titles(providers, query) { found -> show(found.only { name in plain(it.title) && it.id !in shown }.copy(animeAsked = 0, unreachable = false, service = hits)) }
            return true
        }
        if (asked.unsure && isTitle(providers, query, show)) return true
        coroutineScope {
            val lock = Any()
            var latest: SearchFound? = null
            titles(providers, asked.rest) { found ->
                synchronized(lock) { latest = found }
                if (found.empty) {
                    if (!found.loading) show(found.copy(query = query))
                } else launch {
                    val first = inOneList(asked.rest, listOf(found.anime, found.movies, found.tvShows)).take(WhereToWatchRepository.LOOKUP_LIMIT)
                    val hits = whereToWatch.onService(asked, first, providers)
                    synchronized(lock) { if (latest === found) show(found.copy(query = query, animeAsked = 0, service = hits)) }
                }
            }
        }
        return true
    }

    /** Whether the whole search is (in) the name of a title; its results are shown then. */
    private suspend fun isTitle(providers: List<CatalogProvider>, query: String, show: (SearchFound) -> Unit): Boolean = coroutineScope {
        val whole = plain(query)
        val answer = CompletableDeferred<Boolean>()
        val lock = Any()
        var latest: SearchFound? = null
        var open = false
        val search = launch {
            titles(providers, query) { found ->
                synchronized(lock) {
                    latest = found
                    if (open) show(found)
                }
                if ((found.movies + found.tvShows).any { whole in plain(it.title) }) answer.complete(true)
            }
            answer.complete(false)
        }
        val yes = withTimeoutOrNull(TITLE_CHECK_MS) { answer.await() } == true
        if (yes) {
            synchronized(lock) {
                open = true
                latest?.let(show)
            }
            search.join()
        } else search.cancelAndJoin()
        yes
    }

    /** Asks every addon for titles by a name; [show] hears after each answer, and last with everything. */
    private suspend fun titles(providers: List<CatalogProvider>, query: String, show: (SearchFound) -> Unit) = coroutineScope {
        val lock = Any()
        val answers = arrayOfNulls<List<Content>>(providers.size)
        // Anime is asked only of the addons that have anime catalogues: without one there is never an anime line
        val animeProviders = providers.filter { it.hasAnimeSearch }
        val animeAnswers = arrayOfNulls<List<Content>>(animeProviders.size)
        var pending = providers.size
        var failed = 0
        var animePending = animeProviders.size
        var animeFailed = 0
        val job = coroutineContext[Job]

        fun publish() {
            if (job?.isActive == false) return
            val (movies, shows) = mergeSearchAnswers(answers.toList())
            show(
                SearchFound(
                    query, movies, shows, mergeAnimeAnswers(animeAnswers.toList()), loading = pending > 0 || animePending > 0, unreachable = failed == providers.size,
                    animeAsked = animeProviders.size, animeFailed = animeFailed, animeDone = animePending == 0
                )
            )
        }

        /** The addon's answer, told as it grows; false when it failed or took too long. */
        suspend fun listen(into: Array<List<Content>?>, index: Int, ask: suspend ((List<Content>) -> Unit) -> List<Content>): Boolean = try {
            val whole = withTimeout(SEARCH_ADDON_TIMEOUT_MS) {
                ask { partial ->
                    synchronized(lock) {
                        into[index] = partial
                        publish()
                    }
                }
            }
            synchronized(lock) { into[index] = whole }
            true
        } catch (e: TimeoutCancellationException) {
            false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }

        providers.forEachIndexed { index, provider ->
            launch {
                val answered = listen(answers, index) { provider.search(query, it) }
                synchronized(lock) {
                    if (!answered) failed++
                    pending--
                    publish()
                }
            }
        }
        animeProviders.forEachIndexed { index, provider ->
            launch {
                val answered = listen(animeAnswers, index) { provider.searchAnime(query, it) }
                synchronized(lock) {
                    if (!answered) animeFailed++
                    animePending--
                    publish()
                }
            }
        }
    }
}
