package com.mangotv.app.ui.search

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.HomeSection
import com.mangotv.app.data.provider.HomeRowPreferences
import com.mangotv.app.data.provider.ProviderRegistry
import com.mangotv.app.data.provider.StreamingService
import com.mangotv.app.data.provider.blockedGenreSet
import com.mangotv.app.data.provider.inUserOrder
import com.mangotv.app.data.provider.streamingServiceById
import com.mangotv.app.data.provider.visibleServices
import com.mangotv.app.data.provider.withoutBlocked
import com.mangotv.app.data.search.OnService
import com.mangotv.app.data.search.SEARCH_ADDON_TIMEOUT_MS
import com.mangotv.app.data.search.SearchFound
import com.mangotv.app.data.search.SearchSection
import com.mangotv.app.data.search.ServiceHits
import com.mangotv.app.data.search.TitleSearch
import com.mangotv.app.data.search.inOneList
import com.mangotv.app.data.search.serviceSections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What a search that named a streaming service shows: titles under headings of their own, and what is said about them. */
class ServiceAnswer(
    val id: String,
    val name: String,
    val sections: List<SearchSection>,
    /** That the title is not on it in this country. */
    val note: String? = null,
    /** An installed addon has the service, so it has a page with everything on it. */
    val hasPage: Boolean = false,
    /** Whose information it is where a title can be watched: that must be said. */
    val credit: String? = null
)

sealed interface SearchUiState {
    data object Idle : SearchUiState
    data object Searching : SearchUiState
    /** [loading] while slower addons are still answering ("Still checking other addons..."). */
    data class Results(
        val movies: List<Content>,
        val tvShows: List<Content>,
        val loading: Boolean = false,
        /** The anime-only line (first on the page): what the addons that have anime catalogues found. */
        val anime: List<Content> = emptyList(),
        /** How many addons were asked for anime, how many of them failed, and whether every one has answered: a search that finds no anime still says so. */
        val animeAsked: Int = 0,
        val animeFailed: Int = 0,
        val animeDone: Boolean = false,
        val query: String = "",
        /** When set, its sections are what to show, and the lists above are not. */
        val service: ServiceAnswer? = null
    ) : SearchUiState
    data class NoResults(val query: String) : SearchUiState
    data class Error(val message: String) : SearchUiState
}

/** What there is to look at before anything is typed: Home's Popular row. */
class SearchIdeas(val title: String, val items: List<Content>)

private val POPULAR = Regex("^popular\\b", RegexOption.IGNORE_CASE)
private const val IDEAS = 24

/** Home's Popular row, or its first one if there is none by that name; null when Home has no rows. */
internal fun searchIdeas(rows: List<HomeSection>, preferences: HomeRowPreferences, blocked: Set<String>): SearchIdeas? {
    val shown = preferences.applyOrder(rows.withoutBlocked(blocked)).filter { it.id !in preferences.hiddenRowIds && it.items.isNotEmpty() }
    val row = shown.find { POPULAR.containsMatchIn(it.title) } ?: shown.firstOrNull() ?: return null
    return SearchIdeas(if (row.title.equals("Popular", ignoreCase = true)) "Popular right now" else row.title, row.items.distinctBy { it.id }.take(IDEAS))
}

/** The pause after the last typed letter before a search starts, and the fewest letters that start one (same as the web app). */
const val SEARCH_TYPING_PAUSE_MS = 250L
const val SEARCH_MIN_LETTERS = 2

/**
 * Search as you type, like the web app: a short pause after the last letter (from [SEARCH_MIN_LETTERS] letters) starts the search, every
 * addon is asked at once and each answer shows the moment it arrives. Enter on the keyboard searches straight away.
 */
class SearchViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as MangoTvApplication).container
    private val myListRepository = container.myListRepository
    private val blockedGenresRepository = container.blockedGenresRepository
    private val searchHistoryRepository = container.searchHistoryRepository
    private val rowPreferences = container.homeRowPreferencesRepository
    private val titleSearch = TitleSearch(container.whereToWatchRepository)
    private var blocked: Set<String> = blockedGenreSet(blockedGenresRepository.effectiveGenres.value)

    private val _uiState = MutableStateFlow<SearchUiState>(SearchUiState.Idle)
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    /** The last few searches (newest first), shown under the bar while nothing is being searched. */
    val recents: StateFlow<List<String>> = searchHistoryRepository.recents

    /** The streaming services an addon has titles for, as Home shows them. */
    val services: StateFlow<List<StreamingService>> = combine(ProviderRegistry.providers, rowPreferences.preferences) { providers, prefs ->
        visibleServices(inUserOrder(ProviderRegistry.streamingServices(providers), prefs.order), prefs.hiddenRowIds).mapNotNull(::streamingServiceById)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val homeRows = MutableStateFlow<List<HomeSection>?>(null)
    /** Null while Home's rows are fetched, and with no titles when there are none. */
    private val _ideas = MutableStateFlow<SearchIdeas?>(null)
    val ideas: StateFlow<SearchIdeas?> = _ideas.asStateFlow()

    // Pristine (never-stamped) results from the latest answers -- the state is always re-derived from these rather than from whatever's
    // already in _uiState, so a title removed from My List after being watched correctly loses its tick on the next re-publish.
    private var found: SearchFound? = null

    // Ids My List has marked watched -- drives the poster tick on search results too, not just My List's own screen.
    private var watchedIds: Set<String> = emptySet()

    private var searchJob: Job? = null
    private var typingJob: Job? = null
    private val lock = Any()

    init {
        viewModelScope.launch {
            blockedGenresRepository.effectiveGenres.collect { genres ->
                blocked = blockedGenreSet(genres)
                refresh()
            }
        }
        // Re-publishes the last results whenever watched status changes, so a title crossing the completion threshold (or being removed from
        // My List) ticks/unticks immediately even if the user is still looking at old results rather than searching again.
        viewModelScope.launch {
            myListRepository.items.collect { items ->
                watchedIds = items.filter { it.watched }.map { it.id }.toSet()
                refresh()
            }
        }
    }

    private fun refresh() {
        synchronized(lock) {
            found?.takeIf { _uiState.value is SearchUiState.Results || _uiState.value is SearchUiState.NoResults }?.let { _uiState.value = stateOf(it) }
            publishIdeas()
        }
    }

    /** Asks for [ideas]: the rows Home fetched last, else those of the first addon that has any. The original layout has no use for them. */
    fun loadIdeas() {
        if (homeRows.value != null) return
        viewModelScope.launch {
            val kept = runCatching { container.homeCacheRepository.read() }.getOrNull()?.second?.takeIf { rows -> rows.any { it.items.isNotEmpty() } }
            homeRows.value = kept ?: ProviderRegistry.activeProviders().firstNotNullOfOrNull { provider ->
                try {
                    withTimeoutOrNull(SEARCH_ADDON_TIMEOUT_MS) { provider.getHomeSections().firstOrNull { rows -> rows.any { it.items.isNotEmpty() } } }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }.orEmpty()
            synchronized(lock) { publishIdeas() }
        }
    }

    private fun publishIdeas() {
        val rows = homeRows.value ?: return
        val row = searchIdeas(rows, rowPreferences.preferences.value, blocked)
        _ideas.value = SearchIdeas(row?.title.orEmpty(), row?.items.orEmpty().withWatchedFlags())
    }

    private fun List<Content>.withWatchedFlags(): List<Content> = map { if (it.id in watchedIds) it.copy(watched = true) else it }

    private fun stateOf(found: SearchFound): SearchUiState {
        val movies = found.movies.withoutBlocked(blocked)
        val shows = found.tvShows.withoutBlocked(blocked)
        val anime = found.anime.withoutBlocked(blocked)
        val service = found.service?.let { answerOf(it, inOneList(it.asked.rest.ifEmpty { found.query }, listOf(anime, movies, shows)), found.loading) }
        return when {
            if (service != null) service.sections.isNotEmpty() else !found.empty -> SearchUiState.Results(
                movies.withWatchedFlags(), shows.withWatchedFlags(), found.loading, anime.withWatchedFlags(), found.animeAsked, found.animeFailed, found.animeDone, found.query, service
            )
            found.loading -> SearchUiState.Searching
            found.unreachable -> SearchUiState.Error("Couldn't reach your installed addons. Check your connection and try again.")
            else -> SearchUiState.NoResults(found.query)
        }
    }

    private fun answerOf(hits: ServiceHits, list: List<Content>, loading: Boolean): ServiceAnswer {
        val asked = hits.asked
        val where = hits as? ServiceHits.Where
        return ServiceAnswer(
            id = asked.service,
            name = asked.name,
            sections = serviceSections(hits, list, blocked).map { it.copy(items = it.items.withWatchedFlags()) },
            note = if (where != null && !loading && OnService.HERE !in where.where.values) "We couldn't find \"${asked.rest}\" on ${asked.name} in your country." else null,
            hasPage = hits is ServiceHits.Titles && asked.service in ProviderRegistry.streamingServices(),
            credit = if (where?.looked == true) "Where to watch: JustWatch, through TMDB." else null
        )
    }

    /** The text in the bar changed: search after a short pause (never for a single letter), and go back to the start page when it is emptied. */
    fun onQueryChanged(query: String) {
        typingJob?.cancel()
        val q = query.trim()
        if (q.isEmpty()) {
            searchJob?.cancel()
            synchronized(lock) {
                found = null
                _uiState.value = SearchUiState.Idle
            }
            return
        }
        if (q.length < SEARCH_MIN_LETTERS) return
        typingJob = viewModelScope.launch {
            delay(SEARCH_TYPING_PAUSE_MS)
            search(q)
        }
    }

    /** Enter on the keyboard (or picking a recent search): search now, and remember it. */
    fun submit(query: String) {
        typingJob?.cancel()
        val q = query.trim()
        if (q.isEmpty()) return
        searchHistoryRepository.add(q)
        search(q)
    }

    /** Opening a result counts the search as a real one worth remembering. */
    fun rememberSearch(query: String) = searchHistoryRepository.add(query)

    fun removeRecent(term: String) = searchHistoryRepository.remove(term)

    fun clearRecents() = searchHistoryRepository.clearCurrent()

    private fun search(query: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val job = coroutineContext[Job]
            val providers = ProviderRegistry.activeProviders()
            // Keep the old results up until the new ones arrive (no flash back to a spinner on every refinement).
            val previous = _uiState.value
            if (providers.isEmpty()) {
                found = null
                _uiState.value = SearchUiState.NoResults(query)
                return@launch
            }
            _uiState.value = if (previous is SearchUiState.Results) previous.copy(loading = true) else SearchUiState.Searching
            titleSearch.run(providers, query, anyGenre = blocked.isEmpty()) { now ->
                synchronized(lock) {
                    if (job?.isActive == false) return@synchronized
                    // Nothing in yet from the new search but older results are on screen: keep them (marked "still checking") rather than
                    // swapping them for a spinner, which would pull the rug from under a result the user is already moving onto.
                    if (now.empty && now.service == null && now.loading && previous is SearchUiState.Results) return@synchronized
                    found = now
                    _uiState.value = stateOf(now)
                }
            }
        }
    }
}
