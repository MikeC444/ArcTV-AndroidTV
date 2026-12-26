package com.mangotv.app.ui.detail

import com.mangotv.app.ui.settings.PendingSettingsTab
import com.mangotv.app.ui.plus.rememberPlusAskEligible
import com.mangotv.app.ui.plus.PlusAskDialog
import com.mangotv.app.ui.plus.PICKED_ASK
import com.mangotv.app.ui.theme.MangoDimens
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.DisposableEffect
import com.mangotv.app.data.model.Season
import com.mangotv.app.data.model.Episode
import com.mangotv.app.data.history.nextEpisodeAfterWatched
import com.mangotv.app.data.history.EpisodeStatus
import com.mangotv.app.ui.theme.TolerantBringIntoView
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.mangotv.app.data.history.ContinueWatchingEntry
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.HomeSection
import com.mangotv.app.data.recommend.Feedback
import com.mangotv.app.data.layout.isOriginalLayout
import com.mangotv.app.data.trailer.TrailerLauncher
import com.mangotv.app.navigation.MangoRoutes
import com.mangotv.app.navigation.routeForNavLabel
import com.mangotv.app.ui.components.ContentRow
import com.mangotv.app.ui.home.rememberHomeTrailers
import kotlinx.coroutines.flow.first
import com.mangotv.app.ui.components.FullScreenErrorState
import com.mangotv.app.ui.components.HomeLoadingSkeleton
import com.mangotv.app.ui.components.rememberOpaqueImageRequest
import com.mangotv.app.ui.home.TopNavBar
import com.mangotv.app.ui.home.rememberNavBarVisible
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoSurfaceHigh
import kotlinx.coroutines.launch

@Composable
fun DetailScreen(
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DetailViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // The episode ticks and bars are read again whenever this page comes back into view (an episode may have just finished playing).
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) viewModel.refreshEpisodeStatuses()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val context = LocalContext.current
    val original = isOriginalLayout()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MangoBackground)
    ) {
        when (val state = uiState) {
            is DetailUiState.Loading -> if (original) HomeLoadingSkeleton() else TitlePageSkeleton(viewModel.preview, onNavigate)
            is DetailUiState.Error -> FullScreenErrorState(
                message = state.message,
                onRetry = viewModel::load
            )
            is DetailUiState.Success -> {
                val isInMyList by viewModel.isInMyList.collectAsStateWithLifecycle()
                val feedback by viewModel.feedback.collectAsStateWithLifecycle()
                val hasPlus by viewModel.hasPlus.collectAsStateWithLifecycle()
                val plusAskEligible = rememberPlusAskEligible()
                val resumeEntry by viewModel.resumeEntry.collectAsStateWithLifecycle()
                val episodeStatuses by viewModel.episodeStatuses.collectAsStateWithLifecycle()
                val trailerState by viewModel.trailerState.collectAsStateWithLifecycle()
                val foundTrailer = trailerState as? TrailerState.Found
                val releaseDateState by viewModel.releaseDateState.collectAsStateWithLifecycle()
                // Hands the trailer off to whichever app the user picks rather than playing it in-app -- see TrailerLauncher's own kdoc for why
                // MangoTV stopped trying to play YouTube video itself. Pressed before one is found, it says why nothing opened.
                val onTrailer = {
                    when {
                        foundTrailer != null -> TrailerLauncher.launch(context, foundTrailer.youtubeVideoId)
                        trailerState == TrailerState.NotFound -> Toast.makeText(context, "No trailer found for this title", Toast.LENGTH_SHORT).show()
                        else -> Toast.makeText(context, "Looking for a trailer\u2026", Toast.LENGTH_SHORT).show()
                    }
                }
                if (!original) TitlePage(
                    // the look-up is the Trailer button's, so nothing is asked twice
                    trailers = rememberHomeTrailers { (viewModel.trailerState.first { it is TrailerState.Found || it == TrailerState.NotFound } as? TrailerState.Found)?.youtubeVideoId },
                    content = state.content,
                    similar = state.similar,
                    onNavigate = onNavigate,
                    isInMyList = isInMyList,
                    onToggleMyList = viewModel::toggleMyList,
                    onToggleWatched = viewModel::toggleWatched,
                    feedback = feedback,
                    hasPlus = hasPlus,
                    plusAskEligible = plusAskEligible,
                    onFeedback = viewModel::toggleFeedback,
                    resumeEntry = resumeEntry,
                    episodeStatuses = episodeStatuses,
                    onSetEpisodeWatched = viewModel::setEpisodeWatched,
                    onSetSeasonWatched = viewModel::setSeasonWatched,
                    lastStreamIdFor = viewModel::lastStreamIdFor,
                    onTrailer = onTrailer,
                    trailerReady = foundTrailer != null,
                    releaseDateState = releaseDateState
                ) else DetailContent(
                    content = state.content,
                    similar = state.similar,
                    onNavigate = onNavigate,
                    isInMyList = isInMyList,
                    onToggleMyList = viewModel::toggleMyList,
                    onToggleWatched = viewModel::toggleWatched,
                    feedback = feedback,
                    hasPlus = hasPlus,
                    plusAskEligible = plusAskEligible,
                    onFeedback = viewModel::toggleFeedback,
                    resumeEntry = resumeEntry,
                    episodeStatuses = episodeStatuses,
                    onSetEpisodeWatched = viewModel::setEpisodeWatched,
                    onSetSeasonWatched = viewModel::setSeasonWatched,
                    lastStreamIdFor = viewModel::lastStreamIdFor,
                    releaseDateState = releaseDateState,
                    // The button is always there, dimmed until a lookup has found a trailer (trailerReady).
                    onTrailer = onTrailer,
                    trailerReady = foundTrailer != null
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DetailContent(
    content: Content,
    // Null while it is being looked up
    similar: List<Content>?,
    onNavigate: (String) -> Unit,
    isInMyList: Boolean,
    onToggleMyList: () -> Unit,
    onToggleWatched: () -> Unit,
    feedback: Feedback?,
    hasPlus: Boolean,
    plusAskEligible: Boolean,
    onFeedback: (Feedback) -> Unit,
    resumeEntry: ContinueWatchingEntry?,
    episodeStatuses: Map<String, EpisodeStatus>,
    onSetEpisodeWatched: (Episode, Boolean) -> Unit,
    onSetSeasonWatched: (Season, Boolean) -> Unit,
    lastStreamIdFor: (season: Int?, episode: Int?) -> String?,
    onTrailer: (() -> Unit)?,
    trailerReady: Boolean,
    releaseDateState: ReleaseDateState,
    modifier: Modifier = Modifier
) {
    var showPlusAsk by remember { mutableStateOf(false) }
    if (showPlusAsk) {
        PlusAskDialog(
            ask = PICKED_ASK,
            onClose = { showPlusAsk = false },
            onGo = {
                showPlusAsk = false
                PendingSettingsTab.openPlus()
                onNavigate(MangoRoutes.SETTINGS)
            }
        )
    }
    // The episode Play will start (Continue Watching first, else the one after the furthest watched): the season list opens on its season.
    val startEpisode = resumeEntry?.takeIf { it.seasonNumber != null && it.episodeNumber != null }?.let { entry ->
        content.seasons.find { it.seasonNumber == entry.seasonNumber }?.episodes?.find { it.episodeNumber == entry.episodeNumber }
    } ?: nextEpisodeAfterWatched(content.seasons, episodeStatuses)
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val playFocusRequester = remember { FocusRequester() }
    val navFocusRequester = remember { FocusRequester() }
    var hasRequestedInitialFocus by remember { mutableStateOf(false) }

    // Same "keep the nav bar / hero region completely static, only scroll
    // when focus genuinely moves into the content below" setup already
    // proven on Home — see HomeScreen.kt for the full rationale on why both
    // the NestedScrollConnection block and the snapshotFlow watchdog exist.
    var heroRegionFocused by remember { mutableStateOf(true) }

    LaunchedEffect(content.id) {
        if (!hasRequestedInitialFocus) {
            hasRequestedInitialFocus = true
            runCatching { playFocusRequester.requestFocus() }
        }
    }

    val heroScrollLock = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                return if (heroRegionFocused) available else Offset.Zero
            }
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                if (heroRegionFocused && (index != 0 || offset != 0)) {
                    listState.scrollToItem(0, 0)
                }
            }
    }

    fun returnToHero() {
        heroRegionFocused = true
        coroutineScope.launch {
            listState.scrollToItem(0, 0)
            runCatching { playFocusRequester.requestFocus() }
        }
    }

    fun navigateToContent(target: Content) {
        val providerId = target.providerId ?: return
        PendingDetailCache.stash(target)
        onNavigate(MangoRoutes.detail(providerId, target.type, target.id))
    }

    // Shared by the hero's Play/Resume button and a season's individual
    // episode rows: whenever a source is actually remembered for this exact
    // title/season/episode, skip the Sources picker entirely and jump
    // straight into Player on it -- what "Resume" actually means to the
    // user, rather than routing through Sources just to have it
    // auto-redirect there (which still flashed the picker screen/loading
    // state on the way through). Deliberately does NOT also require this to
    // match resumeEntry's own season/episode -- lastStreamIdFor is already
    // keyed on the exact season/episode being requested here, so adding
    // that check on top only made this fragile: if DetailHeroSection's own
    // "find this episode in content.seasons" lookup ever fell back to
    // episode 1 for any reason (a data hiccup on a later fetch, say), the
    // season/episode passed here would silently stop matching resumeEntry
    // and this would wrongly fall through to the picker even though a
    // perfectly good remembered source existed for the episode actually
    // being requested. Falls back to the normal picker for a first-ever
    // play, an episode nothing was ever remembered for, or a remembered
    // source that's gone missing from a fresh fetch (Player's own error
    // state then offers "Choose a Different Source" back to the picker, so
    // this is never a dead end).
    fun navigateToPlayback(providerId: String, season: Int?, episode: Int?) {
        val streamId = lastStreamIdFor(season, episode)
        val route = if (streamId != null) {
            MangoRoutes.player(providerId, content.type, content.id, season, episode, streamId)
        } else {
            MangoRoutes.sources(providerId, content.type, content.id, season, episode)
        }
        onNavigate(route)
    }

    // Movies only, for now: shrink the whole page so it fits on one screen
    // without scrolling. TV shows (whether they have season data or not)
    // keep the existing, larger layout untouched.
    val compact = content.type == ContentType.MOVIE

    Box(modifier = modifier.fillMaxSize()) {
        // Fixed, full-screen, completely static backdrop that stays put
        // behind the scrolling content instead of scrolling away with the
        // hero item — the page background the way Nuvio treats it, rather
        // than an image confined to a "hero" region. No zoom/pan animation
        // and no blur-on-scroll — just the plain image.
        DetailBackdrop(
            url = content.backdropUrl,
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .background(MangoSurfaceHigh)
        )

        // Left-to-right gradient so hero text stays legible. Cast/Seasons
        // further down sit on their own opaque card backgrounds rather
        // than directly on the image, so this doesn't need a bottom fade
        // too — the backdrop just stays visible underneath the whole page.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            MangoBackground.copy(alpha = 0.55f),
                            MangoBackground.copy(alpha = 0.2f),
                            Color.Transparent
                        )
                    )
                )
        )

        TolerantBringIntoView(slackDp = 6) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .nestedScroll(heroScrollLock)
                    .fillMaxSize()
            ) {
                item(key = "hero") {
                    DetailHeroSection(
                        content = content,
                        playFocusRequester = playFocusRequester,
                        onPlay = { episode ->
                            content.providerId?.let { pid ->
                                navigateToPlayback(pid, episode?.seasonNumber, episode?.episodeNumber)
                            }
                        },
                        onWatched = onToggleWatched,
                        isWatched = content.watched,
                        onWatchlist = onToggleMyList,
                        isInMyList = isInMyList,
                        // Like / Not for me are a movie-only, Plus-preview feature (they feed "Picked for you").
                        feedback = feedback,
                        // Without Plus the two buttons still show (tagged Plus) and open the invitation; kids profiles and guests never see them.
                        onFeedback = when {
                            hasPlus -> onFeedback
                            plusAskEligible -> { _ -> showPlusAsk = true }
                            else -> null
                        },
                        feedbackLocked = !hasPlus && plusAskEligible,
                        // A show with seasons: the hero's content drops into the room the seasons block keeps for the nav bar (see DetailHeroSection).
                        contentDrop = if (content.type == ContentType.TV_SHOW && content.seasons.isNotEmpty()) MangoDimens.NavBarHeight + 4.dp else 0.dp,
                        onTrailer = onTrailer,
                        trailerReady = trailerReady,
                        releaseDateState = releaseDateState,
                        onMore = {},
                        navUpFocusRequester = navFocusRequester,
                        // Deliberately NOT returnToHero() -- that re-focuses the
                        // hero's OWN Play/Resume button, which is already
                        // focused when this fires (UP is pressed FROM there),
                        // making the nav bar completely unreachable by D-pad.
                        // This mirrors HomeContent's own onNavigateUpPastHero:
                        // focus the nav bar itself, one level further up.
                        onNavigateUpPastHero = {
                            heroRegionFocused = true
                            coroutineScope.launch {
                                listState.scrollToItem(0, 0)
                                runCatching { navFocusRequester.requestFocus() }
                            }
                        },
                        onNavigateDownFromHero = { heroRegionFocused = false },
                        compact = compact,
                        resumeEntry = resumeEntry,
                        episodeStatuses = episodeStatuses
                    )
                }
                item(key = "seasons_or_cast_and_similar") {
                    // TV shows with real season/episode data get a season
                    // picker + episode list instead — "similar" doesn't apply
                    // the same way once there's something more useful (and more
                    // central to actually watching the show) to show. The cast
                    // still sits under the episodes.
                    if (content.type == ContentType.TV_SHOW && content.seasons.isNotEmpty()) {
                        // This block is exactly one screen tall and the page scrolls so it fills the screen (under the nav bar) as soon as focus
                        // moves down into it: the seasons, the episodes and the cast are all in view together, not cut off by a partial scroll.
                        // Going UP from the seasons returns to the Play screen. Its sizes are the compact ones so all three fit.
                        Column(
                            modifier = Modifier
                                .fillParentMaxHeight()
                                .fillMaxWidth()
                                .onFocusChanged { state ->
                                    if (state.hasFocus) {
                                        coroutineScope.launch { listState.animateScrollToItem(1) }
                                    }
                                }
                                .padding(top = MangoDimens.NavBarHeight + 4.dp)
                        ) {
                            SeasonsSection(
                                compact = true,
                                seasons = content.seasons,
                                modifier = Modifier.fillMaxWidth(),
                                onNavigateUpPastRow = { returnToHero() },
                                statuses = episodeStatuses,
                                startSeason = startEpisode?.seasonNumber,
                                onSetEpisodeWatched = onSetEpisodeWatched,
                                onSetSeasonWatched = onSetSeasonWatched,
                                onEpisodeClick = { episode ->
                                    content.providerId?.let { pid ->
                                        navigateToPlayback(pid, episode.seasonNumber, episode.episodeNumber)
                                    }
                                }
                            )
                            // The cast sits under the episodes, as on the web. Nothing is drawn for a show with no
                            // cast; UP from here falls through to the episode list above rather than the hero.
                            if (content.cast.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                CastRow(cast = content.cast, modifier = Modifier.fillMaxWidth(), compact = true)
                            }
                        }
                    } else {
                        // Left and right stay in here: past the last one there is nothing beside it, and the nearest thing further right is the
                        // bar at the top, which the remote jumped to.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusProperties {
                                    exit = { if (it == FocusDirection.Left || it == FocusDirection.Right) FocusRequester.Cancel else FocusRequester.Default }
                                }
                                .focusGroup()
                        ) {
                            CastRow(
                                cast = content.cast,
                                modifier = Modifier.weight(1f),
                                onNavigateUpPastRow = { returnToHero() },
                                compact = compact
                            )
                            if (similar == null) {
                                SimilarRowPlaceholder(title = "You May Also Like", modifier = Modifier.weight(2f), compact = compact)
                            } else if (similar.isNotEmpty()) {
                                // Movies get the smaller, landscape-card
                                // treatment; the TV show fallback (a show with
                                // no season data) keeps the original ContentRow
                                // layout, since compact is only ever true for
                                // movies.
                                if (compact) {
                                    SimilarRow(
                                        title = "You May Also Like",
                                        items = similar,
                                        onItemClick = ::navigateToContent,
                                        modifier = Modifier.weight(2f),
                                        onNavigateUpPastRow = { returnToHero() }
                                    )
                                } else {
                                    ContentRow(
                                        section = HomeSection(
                                            id = "similar",
                                            title = "You May Also Like",
                                            items = similar
                                        ),
                                        onItemClick = ::navigateToContent,
                                        modifier = Modifier.weight(2f),
                                        onNavigateUpPastRow = { returnToHero() }
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "bottom_spacer") {
                    Spacer(Modifier.height(if (compact) 16.dp else 48.dp))
                }
            }
}

        TopNavBar(
            visible = rememberNavBarVisible(listState),
            // no dark band behind the bar, even once the page has scrolled under it (the pill and the profile chip have their own background)
            transparentBackground = true,
            modifier = Modifier.align(Alignment.TopCenter),
            selectedIndex = 0,
            selectedItemFocusRequester = navFocusRequester,
            contentFocusRequester = playFocusRequester,
            onItemClick = { label -> routeForNavLabel(label)?.let(onNavigate) },
            onNavigateDown = { returnToHero() }
        )
    }
}

@Composable
private fun DetailBackdrop(url: String?, modifier: Modifier = Modifier) {
    AsyncImage(
        model = rememberOpaqueImageRequest(url),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.fillMaxSize()
    )
}
