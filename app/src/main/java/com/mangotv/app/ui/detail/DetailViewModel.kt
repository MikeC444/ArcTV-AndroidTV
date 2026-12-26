package com.mangotv.app.ui.detail

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.history.ContinueWatchingEntry
import com.mangotv.app.data.history.EpisodeStatus
import com.mangotv.app.data.layout.LayoutChoice
import com.mangotv.app.data.history.episodeKey
import com.mangotv.app.data.model.Episode
import com.mangotv.app.data.model.Season
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.feedback.FeedbackTarget
import com.mangotv.app.data.provider.CatalogProvider
import com.mangotv.app.data.recommend.Feedback
import com.mangotv.app.data.provider.blockedGenreSet
import com.mangotv.app.data.similar.moreLikeThis
import com.mangotv.app.data.similar.toContent
import com.mangotv.app.data.provider.ProviderRegistry
import com.mangotv.app.data.provider.loadDetails
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import java.net.URLDecoder

sealed interface DetailUiState {
    data object Loading : DetailUiState
    /** [similar] is null while it is being looked up, and empty when there is nothing to show. */
    data class Success(val content: Content, val similar: List<Content>?) : DetailUiState
    data class Error(val message: String) : DetailUiState
}

/** Backs DetailHeroSection's Trailer button -- Idle/Loading before/while a lookup is running and NotFound after one that found nothing: the button is shown throughout but dimmed until Found. */
sealed interface TrailerState {
    data object Idle : TrailerState
    data object Loading : TrailerState
    data class Found(val youtubeVideoId: String) : TrailerState
    data object NotFound : TrailerState
}

/**
 * Backs DetailHeroSection's release-date meta text -- same shape as
 * TrailerState and for the same reason: Idle/Loading hide the slot
 * entirely (Idle and Loading get identical treatment today, same as
 * TrailerState's own), rather than showing content.year first and then
 * visibly swapping it for the real date a moment later once the lookup
 * resolves, which read as broken/flaky rather than as a normal loading-in.
 * NotFound falls back to content.year -- covers both "TMDB has nothing for
 * this title" and "not a movie, no lookup was even attempted."
 */
sealed interface ReleaseDateState {
    data object Idle : ReleaseDateState
    data object Loading : ReleaseDateState
    data class Found(val releaseDate: String) : ReleaseDateState
    data object NotFound : ReleaseDateState
}

class DetailViewModel(application: Application, private val savedStateHandle: SavedStateHandle) : AndroidViewModel(application) {

    private val myListRepository = (application as MangoTvApplication).container.myListRepository
    private val continueWatchingRepository = (application as MangoTvApplication).container.continueWatchingRepository
    private val lastSourceRepository = (application as MangoTvApplication).container.lastSourceRepository
    private val trailerRepository = (application as MangoTvApplication).container.trailerRepository
    private val releaseDateRepository = (application as MangoTvApplication).container.releaseDateRepository
    private val castRepository = (application as MangoTvApplication).container.castRepository
    private val similarTitlesRepository = (application as MangoTvApplication).container.similarTitlesRepository
    private val guestGate = (application as MangoTvApplication).container.guestGate
    private val blockedGenresRepository = (application as MangoTvApplication).container.blockedGenresRepository
    private val feedbackRepository = (application as MangoTvApplication).container.feedbackRepository
    private val plusRepository = (application as MangoTvApplication).container.plusRepository
    private val layoutPreferences = (application as MangoTvApplication).container.layoutPreferencesRepository
    private val episodeHistoryRepository = (application as MangoTvApplication).container.episodeHistoryRepository
    private val continueWatchingSyncRepository = (application as MangoTvApplication).container.continueWatchingSyncRepository

    private val providerId: String =
        URLDecoder.decode(savedStateHandle.get<String>("providerId").orEmpty(), "UTF-8")
    private val contentType: ContentType =
        if (savedStateHandle.get<String>("type") == ContentType.TV_SHOW.name) {
            ContentType.TV_SHOW
        } else {
            ContentType.MOVIE
        }
    private val contentId: String =
        URLDecoder.decode(savedStateHandle.get<String>("id").orEmpty(), "UTF-8")

    // Seeded from whatever preview Content the previous screen already had
    // (see PendingDetailCache) so the backdrop/title/poster can render
    // immediately instead of waiting on the full getDetails() round trip --
    // load() below still runs and overwrites this with real data (or an
    // Error) once it resolves, so a missing/stale entry (e.g. a deep link)
    // just falls back to today's Loading-first behavior.
    // Captured once (PendingDetailCache.consume is consume-once) and reused
    // for both the initial _uiState value below and rawContent, rather than
    // calling consume() twice and losing the preview the second time.
    private val pendingPreview: Content? = PendingDetailCache.consume(contentId)

    /** What the page before this one already knew of the title, for the outline that shows while its details are looked up. */
    val preview: Content? get() = pendingPreview

    private val _uiState = MutableStateFlow<DetailUiState>(
        pendingPreview?.let { DetailUiState.Success(it, similar = null) } ?: DetailUiState.Loading
    )
    val uiState: StateFlow<DetailUiState> = _uiState.asStateFlow()

    val isInMyList: StateFlow<Boolean> = myListRepository.items
        .map { items -> items.any { it.id == contentId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /** Whether this account has ArcTV Plus, which Like / Not for me need. */
    val hasPlus: StateFlow<Boolean> = plusRepository.status
        .map { it.active }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), plusRepository.status.value.active)

    /** This title's Like / Not for me, for the Detail buttons (movies only; the "Picked for you" preview). */
    val feedback: StateFlow<Feedback?> = feedbackRepository.entries
        .map { entries -> entries[contentId]?.feedback }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Pressing Like when already liked clears it; pressing it when "Not for me" switches it. A guest is asked to sign in. */
    fun toggleFeedback(value: Feedback) {
        val content = (uiState.value as? DetailUiState.Success)?.content ?: return
        val target = FeedbackTarget(content.id, content.title, content.providerId, content.type, content.posterUrl)
        guestGate.requireAccount { viewModelScope.launch { feedbackRepository.toggle(target, value) } }
    }

    // Pristine (never-stamped) content/similar backing whatever's currently
    // published -- publish() always re-derives from these rather than from
    // _uiState's own last value, so a title removed from My List after being
    // watched correctly loses its tick on the next re-publish instead of
    // staying stuck true.
    private var rawContent: Content? = pendingPreview
    private var rawSimilar: List<Content>? = null

    // Ids My List has marked watched -- drives the watched tick on the
    // Similar row's ContentCards too, not just My List's own screen. Plain
    // field + collector (not a StateFlow) since it only needs to feed
    // publish() below.
    private var watchedIds: Set<String> = emptySet()

    private val _trailerState = MutableStateFlow<TrailerState>(TrailerState.Idle)
    val trailerState: StateFlow<TrailerState> = _trailerState.asStateFlow()

    private val _releaseDateState = MutableStateFlow<ReleaseDateState>(ReleaseDateState.Idle)
    val releaseDateState: StateFlow<ReleaseDateState> = _releaseDateState.asStateFlow()

    // Drives DetailHeroSection's Play -> Resume switch and which episode it
    // targets for a TV show -- reactive (not just a one-off findResumePoint
    // snapshot) so finishing an episode while this screen is still open
    // (e.g. the player's own back button) updates the button immediately
    // instead of only on the next full navigation into Detail.
    val resumeEntry: StateFlow<ContinueWatchingEntry?> = continueWatchingRepository.items
        .map { items -> items.firstOrNull { it.providerId == providerId && it.contentId == contentId && it.contentType == contentType } }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            continueWatchingRepository.findResumePoint(providerId, contentId, contentType)
        )

    /**
     * The stream id last used for this exact title/episode, if any -- a
     * plain synchronous lookup (not reactive; called once at the moment
     * Resume/an episode is actually clicked, same as PlayerViewModel's own
     * resumePositionMs()). DetailScreen uses this to skip the Sources
     * picker entirely and jump straight into Player when there's a
     * remembered source to reuse, rather than routing through Sources just
     * to have it auto-redirect -- the user still sees a real picker if
     * this comes back null (nothing remembered yet) or if the remembered
     * stream turns out to be gone (Player's own error state offers a way
     * back to the picker then).
     */
    fun lastStreamIdFor(season: Int?, episode: Int?): String? =
        lastSourceRepository.findLastStreamId(providerId, contentId, contentType, season, episode)

    fun toggleMyList() {
        val content = (uiState.value as? DetailUiState.Success)?.content ?: return
        // Saving a title needs an account: a guest is asked to sign in instead.
        guestGate.requireAccount { viewModelScope.launch { myListRepository.toggle(content) } }
    }

    /**
     * Backs the three-dot menu's "Mark as watched"/"Watched" button --
     * MyListRepository.toggleWatched(), not the player's own one-way
     * markWatched(): this button flips watched in either direction on each
     * tap, the same way the neighboring Watchlist button toggles list
     * membership, so a title marked watched by mistake (or one the user no
     * longer considers finished) can be flipped back. Works for a TV show
     * too: the movie-only scoping lives in PlayerViewModel's own live
     * auto-detection logic (a single episode crossing 85% shouldn't
     * auto-mark a whole show watched), not in toggleWatched() itself, which
     * has no type restriction -- a user explicitly toggling a show they
     * finished (or didn't) is a distinct, deliberate action.
     *
     * Non-suspend: toggleWatched() already fires fire-and-forget on
     * MyListRepository's own long-lived scope, so no viewModelScope.launch
     * wrapper is needed (unlike toggleMyList() above, whose toggle() call
     * is genuinely suspend).
     */
    fun toggleWatched() {
        val content = (uiState.value as? DetailUiState.Success)?.content ?: return
        guestGate.requireAccount { myListRepository.toggleWatched(content) }
    }


    // What the account's history says about this show's episodes ("season:episode" keys): finished, or how far in. Read when the page opens and
    // again whenever it comes back into view, with this page's own marks on top. Empty for a guest, or when the history can't be read.
    private val _episodeStatuses = MutableStateFlow<Map<String, EpisodeStatus>>(emptyMap())
    val episodeStatuses: StateFlow<Map<String, EpisodeStatus>> = _episodeStatuses.asStateFlow()

    /** Reads the history again (the page came back into view, e.g. after an episode finished playing). */
    fun refreshEpisodeStatuses() {
        if (contentType != ContentType.TV_SHOW) return
        viewModelScope.launch {
            val fromHistory = runCatching { episodeHistoryRepository.statuses(providerId, contentId) }.getOrNull() ?: return@launch
            _episodeStatuses.value = fromHistory
        }
    }

    /**
     * Marks one episode watched or not watched from the episode list. A guest is asked to sign in. The tick changes at once; the account is
     * told through [ContinueWatchingSyncRepository.setEpisodeWatched], which also keeps the episode the person is partway through in
     * Continue Watching.
     */
    fun setEpisodeWatched(episode: Episode, watched: Boolean) = setEpisodesWatched(listOf(episode), watched)

    /** Marks a whole season's episodes watched or not watched in one go. */
    fun setSeasonWatched(season: Season, watched: Boolean) = setEpisodesWatched(season.episodes, watched)

    private fun setEpisodesWatched(episodes: List<Episode>, watched: Boolean) {
        val content = (uiState.value as? DetailUiState.Success)?.content ?: return
        val changing = episodes.filter { (_episodeStatuses.value[episodeKey(it.seasonNumber, it.episodeNumber)]?.watched == true) != watched }
        if (changing.isEmpty()) return
        guestGate.requireAccount {
            val keys = changing.map { episodeKey(it.seasonNumber, it.episodeNumber) }
            _episodeStatuses.value = if (watched) {
                _episodeStatuses.value + keys.associateWith { EpisodeStatus(watched = true, fraction = 1f) }
            } else {
                _episodeStatuses.value - keys.toSet()
            }
            // The show's Continue Watching pointer, read once up front, goes back afterwards unless the person is un-marking that very episode.
            val resume = resumeEntry.value
            changing.forEach { episode ->
                val keep = resume?.takeUnless { it.seasonNumber == episode.seasonNumber && it.episodeNumber == episode.episodeNumber }
                continueWatchingSyncRepository.setEpisodeWatched(
                    providerId = providerId,
                    contentId = contentId,
                    seasonNumber = episode.seasonNumber,
                    episodeNumber = episode.episodeNumber,
                    episodeTitle = episode.title,
                    title = content.title,
                    posterUrl = content.posterUrl,
                    backdropUrl = content.backdropUrl,
                    durationMs = (episode.runtimeMinutes ?: DEFAULT_EPISODE_MINUTES) * 60_000L,
                    watched = watched,
                    restore = keep
                )
            }
        }
    }

    init {
        load()
        refreshEpisodeStatuses()
        // Re-publishes the current content/similar whenever watched status
        // changes, so a title crossing the completion threshold (or being
        // removed from My List) ticks/unticks on the Similar row immediately
        // even while this screen just sits on the back stack. Guarded to
        // Success only so a Loading/Error state (e.g. a load() in flight or
        // a failed fetch) is never clobbered back to a stale Success.
        viewModelScope.launch {
            myListRepository.items.collect { items ->
                watchedIds = items.filter { it.watched }.map { it.id }.toSet()
                if (_uiState.value is DetailUiState.Success) publish()
            }
        }
    }

    private fun Content.withWatchedFlag(): Content = if (id in watchedIds) copy(watched = true) else this

    private fun publish() {
        val content = rawContent ?: return
        _uiState.value = DetailUiState.Success(content.withWatchedFlag(), rawSimilar?.map { it.withWatchedFlag() })
    }

    fun load() {
        viewModelScope.launch {
            _uiState.value = DetailUiState.Loading
            _trailerState.value = TrailerState.Idle
            _releaseDateState.value = ReleaseDateState.Idle

            val providers = ProviderRegistry.activeProviders()
            if (providers.isEmpty()) {
                _uiState.value = DetailUiState.Error("This addon is no longer installed.")
                return@launch
            }

            // Cinemeta first, then the addon the title came from, then the rest: a catalogue-only addon lists titles it has no details for.
            val detail = loadDetails(providers, providerId, contentType, contentId)
            if (detail == null) {
                _uiState.value = DetailUiState.Error("Couldn't load details for this title.")
                return@launch
            }

            // Show the core page as soon as the detail fetch resolves,
            // rather than also waiting on "You May Also Like" — that used
            // to re-fetch every catalog the addon defines before anything
            // at all appeared, turning one network round trip into two
            // sequential ones and making every detail page open noticeably
            // slower than it needed to. The row shows grey boxes until it's ready.
            rawContent = detail
            rawSimilar = null
            publish()
            loadTrailer(detail)
            loadReleaseDate(detail)
            loadCast(detail)

            loadSimilar(providers, detail)
        }
    }

    // A separate child coroutine, not awaited inline here -- the Trailer
    // lookup is an extra network round trip on top of the addon's own
    // getDetails() call, and must never delay (or be delayed by) the
    // "You May Also Like" row loading right below it.
    private fun loadTrailer(content: Content) {
        _trailerState.value = TrailerState.Loading
        viewModelScope.launch {
            val videoId = trailerRepository.findTrailer(content.title, content.year, content.type)
            _trailerState.value = videoId?.let { TrailerState.Found(it) } ?: TrailerState.NotFound
        }
    }

    // A separate child coroutine, same reasoning as loadTrailer above: an
    // extra network round trip that must never delay (or be delayed by)
    // the rest of the page. Movies only -- a TV show doesn't have a single
    // "release date" the same way (first-air-date vs. a whole run still in
    // progress), so there's nothing useful to upgrade content.year to yet;
    // NotFound is set immediately (not Idle) so DetailHeroSection shows the
    // plain year for a TV show right away instead of waiting on a lookup
    // that was never going to run.
    private fun loadReleaseDate(content: Content) {
        if (content.type != ContentType.MOVIE) {
            _releaseDateState.value = ReleaseDateState.NotFound
            return
        }
        _releaseDateState.value = ReleaseDateState.Loading
        viewModelScope.launch {
            val date = releaseDateRepository.findReleaseDate(content.title, content.year)
            _releaseDateState.value = date?.let { ReleaseDateState.Found(it) } ?: ReleaseDateState.NotFound
        }
    }

    // A separate child coroutine, same reasoning as loadTrailer/loadReleaseDate above: an extra network round trip that
    // must never delay (or be delayed by) the rest of the page. Addons only send cast names; this fills in photos and
    // characters from TMDB when it can and republishes, so the avatars pop in a moment after the page appears. Guarded
    // so a slow answer for a title the person has already left can't overwrite the one now on screen.
    private fun loadCast(content: Content) {
        viewModelScope.launch {
            val enriched = castRepository.withTmdbDetails(content.id, content.type, content.cast)
            val current = rawContent
            if (enriched !== content.cast && current != null && current.id == content.id) {
                rawContent = current.copy(cast = enriched)
                publish()
            }
        }
    }

    /**
     * "You May Also Like" ("More like this" in the modern layout): what the web app's server says is most like the title (see [moreLikeThis]). In the
     * original layout it is not asked for on a show with a list of episodes, whose page does not show it there; should the layout be changed, it still is.
     */
    private suspend fun loadSimilar(providers: List<CatalogProvider>, detail: Content) {
        if (detail.type == ContentType.TV_SHOW && detail.seasons.isNotEmpty()) {
            layoutPreferences.choice.first { it == LayoutChoice.MODERN }
        }
        // The addon the title came from, or whichever is first when that one has since been removed
        val provider = providers.find { it.id == providerId } ?: providers.first()
        moreLikeThis(
            title = detail,
            blockedGenres = blockedGenreSet(blockedGenresRepository.effectiveGenres.value),
            recommended = { similarTitlesRepository.of(detail.id, detail.type).orEmpty().mapNotNull { it.toContent(provider.id) } },
            addonTitles = { provider.getHomeSections().toList().flatten().flatMap { it.items } }
        ).collect { similar ->
            rawSimilar = similar
            publish()
        }
    }
}

/** The length used for an episode with no listed runtime when it is marked watched (the history wants a duration). */
private const val DEFAULT_EPISODE_MINUTES = 45
