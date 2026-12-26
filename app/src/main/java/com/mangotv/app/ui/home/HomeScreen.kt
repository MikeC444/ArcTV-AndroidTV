package com.mangotv.app.ui.home

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.layout.isOriginalLayout
import com.mangotv.app.ui.components.ContentRow
import com.mangotv.app.ui.components.ShimmerBox
import com.mangotv.app.ui.home.original.ORIGINAL_POSTER_SCALE
import com.mangotv.app.ui.home.original.OriginalHeroLight
import com.mangotv.app.ui.home.original.OriginalHeroSection
import com.mangotv.app.ui.home.original.OriginalTilesRow
import com.mangotv.app.ui.home.original.originalOrder
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import com.mangotv.app.data.trailer.LocalTrailerPlayer
import com.mangotv.app.data.trailer.TrailerPlayer
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import com.mangotv.app.ui.components.LocalCardActionsMenu
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import com.mangotv.app.data.model.RowStyle
import com.mangotv.app.ui.components.limitVerticalKeyRepeat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mangotv.app.data.model.Content
import com.mangotv.app.navigation.MangoRoutes
import com.mangotv.app.navigation.routeForNavLabel
import com.mangotv.app.ui.components.FullScreenErrorState
import com.mangotv.app.ui.components.HomeEmptyState
import com.mangotv.app.ui.components.HomeLoadingSkeleton
import com.mangotv.app.ui.detail.PendingDetailCache
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.MangoMotion
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    onNavigate: (String) -> Unit,
    // Pressing a Continue Watching title: carry straight on (the player on the source it was watched on, or the source list the first time).
    onResume: (Content) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MangoBackground)
    ) {
        when (val state = uiState) {
            is HomeUiState.Loading -> HomeLoadingSkeleton()
            is HomeUiState.Error -> FullScreenErrorState(
                message = state.message,
                onRetry = viewModel::load
            )
            is HomeUiState.Empty -> HomeEmptyScreen(onNavigate = onNavigate)
            is HomeUiState.Success -> {
                val savedIds by viewModel.savedIds.collectAsStateWithLifecycle()
                val original = isOriginalLayout()
                // nothing plays by itself in the original layout, so it has no player at all
                val trailers = if (original) remember { HomeTrailers(null, autoplay = false, sound = false, viewModel::findTrailer) } else rememberHomeTrailers(viewModel::findTrailer)
                HomeContent(
                    state = if (original) remember(state) { state.copy(sections = originalOrder(state.sections)) } else state,
                    onNavigate = onNavigate,
                    onResume = onResume,
                    savedIds = savedIds,
                    onToggleMyList = viewModel::toggleMyList,
                    trailers = trailers,
                    original = original
                )
            }
        }
    }
}

@Composable
private fun HomeEmptyScreen(onNavigate: (String) -> Unit) {
    val navFocusRequester = remember { FocusRequester() }
    val buttonFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { buttonFocusRequester.requestFocus() }
    }

    Column(Modifier.fillMaxSize()) {
        TopNavBar(
            transparentBackground = false,
            selectedIndex = 0,
            selectedItemFocusRequester = navFocusRequester,
            contentFocusRequester = buttonFocusRequester,
            onItemClick = { label -> routeForNavLabel(label)?.let(onNavigate) }
        )
        HomeEmptyState(
            // Addons is now a tab inside the unified Settings screen rather
            // than its own route -- this lands on Settings' default tab,
            // not Addons specifically.
            onBrowseAddons = { onNavigate(MangoRoutes.SETTINGS) },
            modifier = Modifier.weight(1f),
            buttonFocusRequester = buttonFocusRequester,
            buttonFocusUp = navFocusRequester
        )
    }
}

/** The trailer player for Home, or for a film's page, and its settings. Nothing plays unless the page is the one in front. It is the app's, which lets it go; one of the page's own goes with the page. */
@Composable
internal fun rememberHomeTrailers(find: suspend (Content) -> String?): HomeTrailers {
    val context = LocalContext.current
    val repository = remember { (context.applicationContext as MangoTvApplication).container.trailerPreferencesRepository }
    val preferences by repository.preferences.collectAsStateWithLifecycle()
    val shared = LocalTrailerPlayer.current
    val player = shared ?: remember { TrailerPlayer(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var inFront by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) inFront = true
            if (event == Lifecycle.Event.ON_PAUSE) {
                inFront = false
                if (shared == null) player.release()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (shared == null) player.release()
        }
    }
    val autoplay = inFront && preferences?.autoplay == true
    val sound = preferences?.sound == true
    return remember(autoplay, sound) { HomeTrailers(player, autoplay, sound, find) }
}

/**
 * Home itself. [original] draws it as it was before the modern look (Settings > Layout): the picture and the rows are then those of `ui/home/original`, while
 * how the remote moves through the page, and finds its way back to a poster, is the same code for both.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeContent(
    state: HomeUiState.Success,
    onNavigate: (String) -> Unit,
    onResume: (Content) -> Unit,
    savedIds: Set<String>,
    onToggleMyList: (Content) -> Unit,
    trailers: HomeTrailers,
    modifier: Modifier = Modifier,
    original: Boolean = false
) {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val playFocusRequester = remember { FocusRequester() }
    val homeNavFocusRequester = remember { FocusRequester() }
    var hasRequestedInitialFocus by remember { mutableStateOf(false) }
    val hasHero = state.heroItems.isNotEmpty()

    // The poster that held focus when the person left Home (to a title's Detail page and so on), so BACK lands on that
    // exact poster again instead of the nav bar at the top. rememberSaveable, not remember: Navigation-Compose tears
    // down plain remembered state when Home leaves the screen, but keeps saveable state for the back-stack entry (the
    // same choice RowsBrowseScreen makes for Movies / TV Shows). Ids, not indexes, so a changed row list can't point
    // at the wrong title. Null while focus is in the nav bar or hero.
    var lastFocusedSectionId by rememberSaveable { mutableStateOf<String?>(null) }
    var lastFocusedContentId by rememberSaveable { mutableStateOf<String?>(null) }

    // Fixed for this visit to Home -- read once so the row that gets the restore plumbing below can't change under a
    // person who is moving between rows. A target that no longer exists (title or row gone) just means no restore.
    val restoreSectionId = remember { lastFocusedSectionId }
    val restoreContentId = remember { lastFocusedContentId }
    val restoreTarget = findFocusRestoreTarget(state.sections, restoreSectionId, restoreContentId)
    val restoreRowIndex = restoreTarget?.rowIndex
    val restoreItemIndex = restoreTarget?.itemIndex
    val isRestoring = restoreTarget != null
    val restoreFocusRequester = remember { FocusRequester() }
    val restoreRowListState = rememberLazyListState()

    // When the poster the poster-menu was opened from is gone afterwards (a pick that was rated away), focus goes to the poster now at that
    // place in the same row instead of falling back to the hero's Play button. Same plumbing as the restore above, aimed at a row on demand.
    var lastFocusedItemIndex by remember { mutableStateOf(0) }
    var fallbackTarget by remember { mutableStateOf<FocusRestoreTarget?>(null) }
    val fallbackFocusRequester = remember { FocusRequester() }
    val fallbackRowListState = rememberLazyListState()
    val cardMenu = LocalCardActionsMenu.current
    val currentSections by rememberUpdatedState(state.sections)
    DisposableEffect(cardMenu) {
        cardMenu.fallbackFocus = {
            val rowIndex = currentSections.indexOfFirst { it.id == lastFocusedSectionId }
            val count = currentSections.getOrNull(rowIndex)?.items?.size ?: 0
            if (rowIndex >= 0 && count > 0) fallbackTarget = FocusRestoreTarget(rowIndex, lastFocusedItemIndex.coerceIn(0, count - 1))
        }
        onDispose { cardMenu.fallbackFocus = null }
    }
    LaunchedEffect(fallbackTarget) {
        val target = fallbackTarget ?: return@LaunchedEffect
        val lazyIndex = target.rowIndex + 1
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == lazyIndex }) {
            listState.scrollToItem(lazyIndex)
            withFrameNanos { }
        }
        if (fallbackRowListState.layoutInfo.visibleItemsInfo.none { it.index == target.itemIndex }) {
            fallbackRowListState.scrollToItem(target.itemIndex)
            withFrameNanos { }
        }
        // The row may get its requester only on the next frame: try once more before giving up.
        if (runCatching { fallbackFocusRequester.requestFocus() }.isFailure) {
            withFrameNanos { }
            runCatching { fallbackFocusRequester.requestFocus() }
        }
        fallbackTarget = null
    }

    // Whether focus is currently somewhere in the nav bar / hero region,
    // where the user asked the screen to stay completely static. True by
    // default since initial focus lands on the nav bar. Flipped false only
    // when focus intentionally leaves the hero downward into the first
    // content row (see onNavigateDownFromHero below); flipped back true by
    // every explicit path that returns focus to the nav bar or hero.
    var heroRegionFocused by remember { mutableStateOf(!isRestoring) }

    // Focus is back in the nav bar or hero, so there is no poster to return to any more.
    LaunchedEffect(heroRegionFocused) {
        if (heroRegionFocused) {
            lastFocusedSectionId = null
            lastFocusedContentId = null
        }
    }

    // Which row (index into state.sections, not the LazyColumn's own item
    // index) currently holds focus -- drives the explicit centering effect
    // below. null while focus is in the hero/nav region.
    var focusedRowIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(state) {
        // Rows not loaded yet but a poster was remembered: wait for them rather than giving up on the restore.
        val waitingForRows = restoreSectionId != null && restoreTarget == null && state.sections.isEmpty()
        if (!hasRequestedInitialFocus && !waitingForRows) {
            hasRequestedInitialFocus = true
            if (restoreRowIndex != null && restoreItemIndex != null) {
                // Coming back from another screen: bring the remembered row (and the poster within it) on screen if
                // the restored scroll positions left it off screen, then put focus back on that exact poster.
                val lazyIndex = restoreRowIndex + 1 // offset for the "hero" item at index 0
                if (listState.layoutInfo.visibleItemsInfo.none { it.index == lazyIndex }) {
                    listState.scrollToItem(lazyIndex)
                    withFrameNanos { }
                }
                if (restoreRowListState.layoutInfo.visibleItemsInfo.none { it.index == restoreItemIndex }) {
                    restoreRowListState.scrollToItem(restoreItemIndex)
                    withFrameNanos { }
                }
                // The poster may not be placed on the very first frame: try once more before giving up.
                if (runCatching { restoreFocusRequester.requestFocus() }.isFailure) {
                    withFrameNanos { }
                    runCatching { restoreFocusRequester.requestFocus() }
                }
            } else {
                // Land on the "Home" nav tab by default, not the Play button —
                // homeNavFocusRequester targets the nav bar overlay, which is
                // always composed (unlike anything inside the LazyColumn below),
                // so this is safe even before the list has laid out.
                runCatching { homeNavFocusRequester.requestFocus() }
            }
        }
    }

    // Primary defense: swallow any incremental scroll delta the list tries
    // to apply on its own while heroRegionFocused is true — e.g. LazyColumn's
    // built-in "bring the newly focused child into view" behavior firing
    // when focus moves onto a hero button, which isn't gated by
    // TvFocusSurface's bringIntoViewOnFocus flag (that only controls this
    // app's own extra, separate BringIntoViewRequester call). That automatic
    // relocation scrolls incrementally (frame by frame), which dispatches
    // through the standard nested-scroll delta path, so intercepting it here
    // stops the bad frame from ever being drawn. Our own explicit
    // scrollToItem(0, 0) calls jump the list directly to a target index/
    // offset rather than applying a delta, so they're unaffected by this.
    val heroScrollLock = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                return if (heroRegionFocused) available else Offset.Zero
            }
        }
    }

    // Secondary safety net, in case anything still slips past the
    // interception above: watches the list's actual scroll position and
    // snaps it back to (0, 0) any time it drifts while heroRegionFocused is
    // true. Once heroRegionFocused flips false (focus has moved into the
    // content rows), this stops correcting and normal scrolling proceeds
    // freely.
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                if (heroRegionFocused && (index != 0 || offset != 0)) {
                    listState.scrollToItem(0, 0)
                }
            }
    }

    // Brings the row that just gained focus to the top, right under the bar, with the next one showing below it. Done here and not by Compose's own
    // bring-into-view, which stuttered however it was tuned. A new row cancels the move to the one before it, so a held key never piles moves up.
    LaunchedEffect(focusedRowIndex, heroRegionFocused) {
        val rowIndex = focusedRowIndex ?: return@LaunchedEffect
        if (heroRegionFocused) return@LaunchedEffect
        val lazyIndex = rowIndex + 1 // offset for the "hero" item at index 0
        if (original) listState.glideToMiddle(lazyIndex) else listState.glideToStart(lazyIndex)
    }

    fun navigateToContent(target: Content) {
        val providerId = target.providerId ?: return
        PendingDetailCache.stash(target)
        onNavigate(MangoRoutes.detail(providerId, target.type, target.id))
    }

    // The pictures the featured title's light is made of: its own, and the one whose turn is next
    var lightOf by remember { mutableStateOf<String?>(null) }
    var lightNext by remember { mutableStateOf<String?>(null) }
    var washColor by remember { mutableStateOf<Color?>(null) } // the original layout's one-colour light
    if (original) {
        val context = LocalContext.current
        LaunchedEffect(lightOf) { washColor = lightOf?.let { backdropWashColor(context, it) } }
    }
    // At the very top there is nothing behind the bar but that light; once rows pass under it, the bar gets the page's own dark behind it
    val atTop by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 8 } }

    // A streaming-service tile opens that service's page
    fun openStreamingService(tile: Content) {
        serviceOfTileId(tile.id)?.let { onNavigate(MangoRoutes.streaming(it)) }
    }

    Box(modifier = modifier.fillMaxSize().limitVerticalKeyRepeat()) {
        // Only the page itself is in here: what a BoxWithConstraints holds is composed a step later than the rest, and the bar has to be there for the first focus
        BoxWithConstraints(Modifier.fillMaxSize()) {
        val sizes = remember(maxWidth, maxHeight) { HomeSizes(rowWidth = maxWidth, screenHeight = maxHeight) }
        if (!original && hasHero) {
            // The light around the featured card, behind everything: it moves up with the page and is gone by the time the card is. Only the layer is moved, so
            // scrolling draws nothing anew.
            val cardFoot = MangoDimens.NavBarHeight + sizes.cardHeight
            AmbientLightLayer(
                url = lightOf,
                next = lightNext,
                foot = LightSpill / (cardFoot + LightSpill),
                modifier = Modifier.fillMaxWidth().height(cardFoot + LightSpill).graphicsLayer {
                    val scrolled = if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else Float.MAX_VALUE
                    alpha = ((cardFoot.toPx() - scrolled) / (cardFoot.toPx() * 0.6f)).coerceIn(0f, 1f)
                    translationY = -minOf(scrolled, cardFoot.toPx())
                }
            )
        }
        // The outer list is scrolled exclusively by the explicit
        // LaunchedEffect above now -- disabling Compose's own
        // automatic bring-into-view here stops it from also reacting to a
        // card's scale-on-focus rect shifting slightly during purely
        // horizontal moves within a row (see DisabledBringIntoViewSpec's
        // own doc for why that read as the whole page shaking).
        CompositionLocalProvider(LocalBringIntoViewSpec provides MangoMotion.DisabledBringIntoViewSpec) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = if (original) 0.dp else MangoDimens.NavBarHeight),
                modifier = Modifier
                    .nestedScroll(heroScrollLock)
                    .fillMaxSize()
            ) {
                item(key = "hero") {
                    val onPlay = { content: Content ->
                        content.providerId?.let { pid -> onNavigate(MangoRoutes.sources(pid, content.type, content.id)) }
                        Unit
                    }
                    val onShow = { picture: String?, next: String? ->
                        lightOf = picture
                        lightNext = next
                    }
                    // Imperative, not focusProperties-driven: pressing UP from any hero button forces the list back to true top and moves focus straight to
                    // the (always composed, never-virtualized) nav bar, rather than routing through a FocusRequester on a lazily composed list item: that
                    // crashed (see HeroSection).
                    val onUpFromHero = {
                        heroRegionFocused = true
                        coroutineScope.launch {
                            listState.scrollToItem(0, 0)
                            runCatching { homeNavFocusRequester.requestFocus() }
                        }
                        Unit
                    }
                    // Leaving the hero/nav region: let the watchdog above stop pinning the list, since scrolling into the first content row from here is desired.
                    val onDownFromHero = { heroRegionFocused = false }
                    when {
                        !hasHero && state.heroPending -> ShimmerBox(
                            // Its place is kept while the addons are still answering, so the rows do not jump down when it arrives
                            if (original) Modifier.fillMaxWidth().height(sizes.screenHeight * 0.82f)
                            else Modifier.padding(start = HomeSizes.CardEdge, bottom = HomeSizes.CardGap).size(sizes.cardWidth, sizes.cardHeight),
                            shape = RoundedCornerShape(if (original) 0.dp else 18.dp)
                        )
                        // no title to feature: the rows start under the bar (the list's own padding leaves its room in the modern layout)
                        !hasHero -> Spacer(Modifier.height(if (original) MangoDimens.NavBarHeight else 1.dp))
                        original -> OriginalHeroLight(washColor) {
                            OriginalHeroSection(
                                items = state.heroItems,
                                playFocusRequester = playFocusRequester,
                                onPlay = onPlay,
                                onAddToList = onToggleMyList,
                                onMoreInfo = ::navigateToContent,
                                findTrailer = trailers.find,
                                navUpFocusRequester = homeNavFocusRequester,
                                onNavigateUpPastHero = onUpFromHero,
                                onNavigateDownFromHero = onDownFromHero,
                                savedIds = savedIds,
                                onShow = onShow
                            )
                        }
                        else -> HeroSection(
                            items = state.heroItems,
                            width = sizes.cardWidth,
                            height = sizes.cardHeight,
                            playFocusRequester = playFocusRequester,
                            onPlay = onPlay,
                            onAddToList = onToggleMyList,
                            onMoreInfo = ::navigateToContent,
                            modifier = Modifier.padding(start = HomeSizes.CardEdge, bottom = HomeSizes.CardGap),
                            findTrailer = trailers.find,
                            navUpFocusRequester = homeNavFocusRequester,
                            onNavigateUpPastHero = onUpFromHero,
                            onNavigateDownFromHero = onDownFromHero,
                            savedIds = savedIds,
                            onShow = onShow
                        )
                    }
                }
                itemsIndexed(state.sections, key = { _, section -> section.id }) { index, section ->
                    val restoring = isRestoring && index == restoreRowIndex
                    val fallingBack = fallbackTarget?.rowIndex == index
                    val rowState = when {
                        restoring -> restoreRowListState
                        fallingBack -> fallbackRowListState
                        else -> rememberLazyListState()
                    }
                    val requester = if (restoring) restoreFocusRequester else if (fallingBack) fallbackFocusRequester else null
                    val requestedItem = if (restoring) restoreItemIndex ?: 0 else if (fallingBack) fallbackTarget?.itemIndex ?: 0 else 0
                    val onRowFocus = { hasFocus: Boolean ->
                        if (hasFocus) {
                            focusedRowIndex = index
                            heroRegionFocused = false
                        }
                    }
                    val onItemFocus = { itemIndex: Int ->
                        lastFocusedItemIndex = itemIndex
                        lastFocusedSectionId = section.id
                        lastFocusedContentId = section.items.getOrNull(itemIndex)?.id
                    }
                    val onUp: (() -> Unit)? = if (index > 0) null else {
                        {
                            // Hero buttons no longer auto-scroll into view
                            // (see HeroSection) — returning to them from the
                            // first content row needs to be explicit too.
                            // The list glides back up to the hero first, and only then is
                            // it pinned to the top (heroRegionFocused is what holds it
                            // there, and would jump it at once, as it used to) and the
                            // Play button focused.
                            coroutineScope.launch {
                                listState.animateScrollToItem(0, 0)
                                heroRegionFocused = true
                                runCatching { (if (hasHero) playFocusRequester else homeNavFocusRequester).requestFocus() }
                            }
                        }
                    }
                    if (original) {
                        if (section.style == RowStyle.STREAMING_SERVICES) {
                            OriginalTilesRow(
                                section = section,
                                rowWidth = sizes.rowWidth,
                                onItemClick = ::openStreamingService,
                                modifier = Modifier.padding(bottom = MangoDimens.RowSpacing),
                                onNavigateUpPastRow = onUp,
                                onFocusChanged = onRowFocus,
                                targetFocusRequester = requester,
                                targetItemIndex = requestedItem,
                                onItemFocusChanged = onItemFocus,
                                listState = rowState
                            )
                        } else {
                            ContentRow(
                                section = section,
                                onItemClick = if (section.style == RowStyle.CONTINUE_WATCHING) onResume else ::navigateToContent,
                                modifier = Modifier.padding(bottom = MangoDimens.RowSpacing),
                                onNavigateUpPastRow = onUp,
                                posterScale = ORIGINAL_POSTER_SCALE,
                                onFocusChanged = onRowFocus,
                                firstItemFocusRequester = requester,
                                targetItemIndex = requestedItem,
                                onItemFocusChanged = onItemFocus,
                                listState = rowState
                            )
                        }
                    } else if (section.style == RowStyle.STREAMING_SERVICES) {
                        HomeTilesRow(
                            section = section,
                            sizes = sizes,
                            onItemClick = ::openStreamingService,
                            modifier = Modifier.padding(bottom = 24.dp),
                            onNavigateUpPastRow = onUp,
                            onFocusChanged = onRowFocus,
                            targetFocusRequester = requester,
                            targetItemIndex = requestedItem,
                            onItemFocusChanged = onItemFocus,
                            listState = rowState
                        )
                    } else {
                        HomePanelRow(
                            section = section,
                            sizes = sizes,
                            trailers = trailers,
                            onItemClick = if (section.style == RowStyle.CONTINUE_WATCHING) onResume else ::navigateToContent,
                            modifier = Modifier.padding(bottom = 20.dp),
                            onNavigateUpPastRow = onUp,
                            onFocusChanged = onRowFocus,
                            targetFocusRequester = requester,
                            targetItemIndex = requestedItem,
                            onItemFocusChanged = onItemFocus,
                            listState = rowState
                        )
                    }
                }
                item(key = "bottom_spacer") {
                    Spacer(Modifier.height(48.dp))
                }
            }
        }
        }

        TopNavBar(
            // always there on the modern Home: the row the remote is on rests right under it. The original one slides away and never has a band behind it.
            visible = !original || rememberNavBarVisible(listState),
            transparentBackground = original || atTop,
            modifier = Modifier
                .align(Alignment.TopCenter),
            selectedIndex = 0,
            selectedItemFocusRequester = homeNavFocusRequester,
            contentFocusRequester = playFocusRequester.takeIf { hasHero },
            onItemClick = { label -> routeForNavLabel(label)?.let(onNavigate) },
            onNavigateDown = {
                if (hasHero) {
                    // Scroll first, then focus — guarantees the Play button's
                    // hero item is actually composed before we try to focus it.
                    heroRegionFocused = true
                    coroutineScope.launch {
                        listState.scrollToItem(0, 0)
                        runCatching { playFocusRequester.requestFocus() }
                    }
                } else if (state.sections.isNotEmpty()) {
                    fallbackTarget = FocusRestoreTarget(0, 0) // nothing featured (yet): straight to the first row
                }
            }
        )
    }
}

/** How far below the featured card its light reaches. */
private val LightSpill = 190.dp

/** The original layout's way of following the remote: the row it is on is brought to the middle of the screen. */
private suspend fun LazyListState.glideToMiddle(index: Int) {
    val info = layoutInfo.visibleItemsInfo.find { it.index == index }
    // Not in view at all (a big jump): getting it on the screen matters more than having it exactly in the middle.
    if (info == null) return animateScrollToItem(index)
    animateScrollBy(info.offset + info.size / 2f - layoutInfo.viewportSize.height / 2f)
}
