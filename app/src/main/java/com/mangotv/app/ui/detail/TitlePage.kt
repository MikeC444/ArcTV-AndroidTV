package com.mangotv.app.ui.detail

import android.widget.Toast
import com.mangotv.app.ui.home.HomeTrailers
import com.mangotv.app.ui.home.PanelTrailer
import com.mangotv.app.ui.components.LocalCardActionsMenu
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangotv.app.data.history.ContinueWatchingEntry
import com.mangotv.app.data.history.EpisodeStatus
import com.mangotv.app.data.history.nextEpisodeAfterWatched
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.Episode
import com.mangotv.app.data.model.Season
import com.mangotv.app.data.recommend.Feedback
import com.mangotv.app.navigation.MangoRoutes
import com.mangotv.app.navigation.routeForNavLabel
import com.mangotv.app.ui.browse.WallHeading
import com.mangotv.app.ui.components.FirstPicture
import com.mangotv.app.ui.components.WideTile
import com.mangotv.app.ui.components.WideTileCorner
import com.mangotv.app.ui.components.limitVerticalKeyRepeat
import com.mangotv.app.ui.components.metahub
import com.mangotv.app.ui.home.TopNavBar
import com.mangotv.app.ui.home.TrailerWindow
import com.mangotv.app.ui.home.glideToStart
import com.mangotv.app.ui.plus.PICKED_ASK
import com.mangotv.app.ui.plus.PlusAskDialog
import com.mangotv.app.ui.settings.PendingSettingsTab
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.MangoMotion
import kotlinx.coroutines.launch

/** The column at the left: how far from the side of the screen (closer than other pages' content), how wide, and what is between it and the rest. */
private val SideStart = 30.dp
private val SideWidth = 250.dp
private val SideGap = 30.dp

/** Pictures across in "More like this", and between them. */
private const val TILES_ACROSS = 3
private val TileGap = 11.dp
private val PictureCorner = 15.dp

/** What scrolls disappears under the top bar from here up. */
private val BandHeight = 61.dp
private val BandFade = 6.dp

/** Acts on the remote's directions before the page's own search for what is next to it; one that is null is left to that search. */
internal fun Modifier.onArrows(up: (() -> Unit)? = null, down: (() -> Unit)? = null, left: (() -> Unit)? = null, right: (() -> Unit)? = null): Modifier = onPreviewKeyEvent { event ->
    val act = when (event.key) {
        Key.DirectionUp -> up
        Key.DirectionDown -> down
        Key.DirectionLeft -> left
        Key.DirectionRight -> right
        else -> null
    } ?: return@onPreviewKeyEvent false
    if (event.type == KeyEventType.KeyDown) act()
    true
}

/** The episode Play starts: where Continue Watching is, else the one after the furthest watched, else the first. */
internal fun startingEpisode(content: Content, resume: ContinueWatchingEntry?, statuses: Map<String, EpisodeStatus>): Episode? {
    if (content.type != ContentType.TV_SHOW) return null
    return resume?.let { at -> content.seasons.find { it.seasonNumber == at.seasonNumber }?.episodes?.find { it.episodeNumber == at.episodeNumber } }
        ?: nextEpisodeAfterWatched(content.seasons, statuses)
        ?: content.seasons.firstOrNull { it.seasonNumber > 0 && it.episodes.isNotEmpty() }?.episodes?.first()
        ?: content.seasons.firstOrNull()?.episodes?.firstOrNull()
}

/** Where the remote is in the part at the right: the seasons, "Mark season watched", an episode, its tick, or one of "More like this". */
private object Spot {
    const val SEASONS = "seasons"
    const val MARK = "mark"
    fun episode(id: String) = "ep:$id"
    fun tick(id: String) = "tick:$id"
    fun tile(id: String) = "tile:$id"
}

/**
 * A title's page in the modern layout (the web app's `DetailWide`): what it is and a menu of what can be done with it at the left, with the cast under it; at the
 * right a show has its episodes as a list and a film its picture, and both have more titles like it. Behind it all is its picture, soft and dark.
 *
 * With the remote: up and down go through the menu and the cast; right goes to the episode Play would start (or to the first of "More like this"), left goes back
 * to where the menu was left. Coming back from an episode or another title finds the same place again.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TitlePage(
    content: Content,
    /** Null while they are being looked up. */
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
    onTrailer: () -> Unit,
    trailerReady: Boolean,
    releaseDateState: ReleaseDateState,
    /** Plays in a film's picture; null: the picture only. */
    trailers: HomeTrailers? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val side = rememberScrollState()
    val nav = remember { FocusRequester() }
    val cardMenu = LocalCardActionsMenu.current

    val next = startingEpisode(content, resumeEntry, episodeStatuses)
    val withEpisodes = content.type == ContentType.TV_SHOW && content.seasons.isNotEmpty()
    /** The chosen season; null until the remote has been in the list, and then the season of the episode Play starts is open. */
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    val season = if (!withEpisodes) null else content.seasons.find { it.seasonNumber == (picked ?: next?.seasonNumber) } ?: content.seasons.first()
    val episodes = season?.episodes.orEmpty()
    val tiles = similar.orEmpty()
    val tileRows = remember(tiles) { tiles.chunked(TILES_ACROSS) }
    /** What is in the list at the right before the heading of "More like this". */
    val headingAt = 1 + episodes.size

    // ── the menu at the left ──
    val menu = menuEntries(moreLikeThis = withEpisodes && similar?.isEmpty() != true, rating = hasPlus || plusAskEligible, cast = content.cast.isRow)
    val menuFocus = remember { MenuEntry.entries.associateWith { FocusRequester() } }
    var menuSpot by rememberSaveable { mutableStateOf(MenuEntry.PLAY) }
    val menuHome = if (menu.any { menuSpot in it }) menuSpot else MenuEntry.PLAY
    var atRight by rememberSaveable { mutableStateOf(false) }
    fun toMenu(entry: MenuEntry = menuHome) {
        runCatching { menuFocus.getValue(entry).requestFocus() }
    }

    // ── the part at the right ──
    var spot by rememberSaveable { mutableStateOf<String?>(null) }
    /** The one that [paneFocus] belongs to. */
    var asked by remember { mutableStateOf<String?>(null) }
    val paneFocus = remember { FocusRequester() }
    val seasonsFocus = remember { FocusRequester() }
    /** Which item of the list the remote is in; null when it has not been there yet. */
    var row by remember { mutableStateOf<Int?>(null) }

    fun itemOf(at: String): Int = when (at) {
        Spot.SEASONS, Spot.MARK -> 0
        else -> episodes.indexOfFirst { Spot.episode(it.id) == at || Spot.tick(it.id) == at }.takeIf { it >= 0 }?.let { it + 1 }
            ?: tiles.indexOfFirst { Spot.tile(it.id) == at }.takeIf { it >= 0 }?.let { headingAt + 1 + it / TILES_ACROSS }
            ?: -1
    }
    suspend fun toSpot(at: String) {
        val item = itemOf(at)
        if (item < 0) return
        asked = at
        if (list.layoutInfo.visibleItemsInfo.none { it.index == item }) list.scrollToItem((item - 1).coerceAtLeast(0))
        repeat(6) {
            withFrameNanos { }
            if (runCatching { (if (at == Spot.SEASONS) seasonsFocus else paneFocus).requestFocus() }.isSuccess) return
        }
    }
    /** Where the remote was in this part, or where it starts. Null when there is nothing (yet) to go to. */
    fun entry(): String? = spot?.takeIf { itemOf(it) >= 0 }
        ?: (episodes.find { it.id == next?.id } ?: episodes.firstOrNull())?.let { Spot.episode(it.id) }
        ?: (if (withEpisodes) (if (content.seasons.size > 1) Spot.SEASONS else Spot.MARK) else tiles.firstOrNull()?.let { Spot.tile(it.id) })
    fun go(at: String?) {
        if (at != null) scope.launch { toSpot(at) }
    }
    fun arrived(at: String, item: Int) {
        spot = at
        atRight = true
        row = item
        // from here on the list stays on this season: ticking all of it off makes Play go on in the next one, and must not swap the list under the remote
        if (picked == null) picked = season?.seasonNumber
    }

    LaunchedEffect(Unit) {
        val before = spot
        if (atRight && before != null && itemOf(before) >= 0) return@LaunchedEffect toSpot(before)
        repeat(6) {
            if (runCatching { menuFocus.getValue(menuHome).requestFocus() }.isSuccess) return@LaunchedEffect
            withFrameNanos { }
        }
    }
    // One before the one the remote is on stays in sight over it, so it is clear that there is more that way
    LaunchedEffect(row) {
        val at = row ?: return@LaunchedEffect
        when {
            at <= 1 || (!withEpisodes && at == headingAt + 1) -> list.animateScrollToItem(0)
            at == 2 && withEpisodes && at < headingAt -> list.glideToStart(1)
            else -> list.glideToStart(at - 1)
        }
    }

    fun play(episode: Episode?) {
        val provider = content.providerId ?: return
        // a source that is remembered for exactly this one is played at once, without the list of sources
        val stream = lastStreamIdFor(episode?.seasonNumber, episode?.episodeNumber)
        onNavigate(
            if (stream != null) MangoRoutes.player(provider, content.type, content.id, episode?.seasonNumber, episode?.episodeNumber, stream)
            else MangoRoutes.sources(provider, content.type, content.id, episode?.seasonNumber, episode?.episodeNumber)
        )
    }
    fun open(title: Content) {
        val provider = title.providerId ?: return
        PendingDetailCache.stash(title)
        onNavigate(MangoRoutes.detail(provider, title.type, title.id))
    }

    var showPlusAsk by remember { mutableStateOf(false) }
    if (showPlusAsk) PlusAskDialog(
        ask = PICKED_ASK,
        onClose = { showPlusAsk = false },
        onGo = {
            showPlusAsk = false
            PendingSettingsTab.openPlus()
            onNavigate(MangoRoutes.SETTINGS)
        }
    )
    var asking by remember { mutableStateOf<Episode?>(null) }
    asking?.let { episode ->
        val watched = episodeStatuses.watched(episode)
        val all = episodeStatuses.allWatched(episodes)
        EpisodeActionsDialog(
            episode = episode, watched = watched, seasonWatched = all,
            onPlay = { asking = null; play(episode) },
            onToggleWatched = { asking = null; onSetEpisodeWatched(episode, !watched) },
            onToggleSeason = { asking = null; season?.let { onSetSeasonWatched(it, !all) } },
            onDismiss = { asking = null }
        )
    }

    TitleFrame(
        content = content,
        nav = nav,
        start = menuFocus.getValue(MenuEntry.PLAY),
        onNavigate = onNavigate,
        scrolled = { side.value > 0 || list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 }
    ) {
        val paneWidth = maxWidth - SideStart - MangoDimens.ScreenPaddingHorizontal - SideWidth - SideGap
        val tileHeight = (paneWidth - TileGap * (TILES_ACROSS - 1)) / TILES_ACROSS * 9 / 16
        // Everything is moved by the page alone
        CompositionLocalProvider(LocalBringIntoViewSpec provides MangoMotion.DisabledBringIntoViewSpec) {
            TitleMenu(
                content = content,
                entries = menu,
                requesters = menuFocus,
                scroll = side,
                facts = titleFacts(content, releaseDateState),
                playLabel = (if (resumeEntry != null) "Resume" else "Play") + (next?.let { " S${it.seasonNumber}E${it.episodeNumber}" } ?: ""),
                trailerReady = trailerReady,
                inList = isInMyList,
                feedback = feedback,
                feedbackLocked = !hasPlus,
                similarReady = similar != null,
                onPress = { entry ->
                    when (entry) {
                        MenuEntry.PLAY -> play(next)
                        MenuEntry.TRAILER -> onTrailer()
                        MenuEntry.LIST -> onToggleMyList()
                        MenuEntry.WATCHED -> onToggleWatched()
                        MenuEntry.MORE -> tiles.firstOrNull()?.let { go(Spot.tile(it.id)) } ?: Toast.makeText(context, "Looking for titles like it\u2026", Toast.LENGTH_SHORT).show()
                        MenuEntry.LIKE -> if (hasPlus) onFeedback(Feedback.LIKE) else showPlusAsk = true
                        MenuEntry.DISLIKE -> if (hasPlus) onFeedback(Feedback.DISLIKE) else showPlusAsk = true
                        MenuEntry.CAST -> Unit
                    }
                },
                onFocus = {
                    menuSpot = it
                    atRight = false
                },
                onUp = { runCatching { nav.requestFocus() } },
                onRight = { go(entry()) },
                modifier = Modifier.padding(start = SideStart).width(SideWidth).fillMaxHeight()
            )
            // (it goes on to the edge of the screen, so a long line of seasons is not cut off before it)
            LazyColumn(
                state = list,
                contentPadding = PaddingValues(top = MangoDimens.NavBarHeight, bottom = 26.dp),
                modifier = Modifier.align(Alignment.TopEnd).width(paneWidth + MangoDimens.ScreenPaddingHorizontal).fillMaxHeight()
            ) {
                val inside = Modifier.padding(end = MangoDimens.ScreenPaddingHorizontal)
                val firstTile = tiles.firstOrNull()?.let { Spot.tile(it.id) }
                fun Modifier.at(place: String) = if (asked == place) focusRequester(paneFocus) else this
                if (season != null) {
                    item(key = "seasons") {
                        SeasonHead(
                            seasons = content.seasons,
                            season = season,
                            watched = episodeStatuses.allWatched(episodes),
                            onChoose = { picked = it.seasonNumber },
                            onMark = { onSetSeasonWatched(season, !episodeStatuses.allWatched(episodes)) },
                            seasonsFocus = seasonsFocus,
                            menuFocus = menuFocus.getValue(menuHome),
                            markModifier = Modifier.at(Spot.MARK).onArrows(
                                up = { if (content.seasons.size > 1) go(Spot.SEASONS) else runCatching { nav.requestFocus() } },
                                down = { go(episodes.firstOrNull()?.let { Spot.episode(it.id) } ?: firstTile) },
                                left = { toMenu() },
                                right = {}
                            ),
                            seasonsModifier = Modifier.onArrows(up = { runCatching { nav.requestFocus() } }, down = { go(episodes.firstOrNull()?.let { Spot.episode(it.id) } ?: Spot.MARK) }),
                            onFocus = { mark -> arrived(if (mark) Spot.MARK else Spot.SEASONS, 0) }
                        )
                    }
                    itemsIndexed(episodes, key = { index, _ -> "episode_${season.seasonNumber}_$index" }) { index, episode ->
                        val up: (() -> Unit)? = if (index == 0) ({ go(Spot.MARK) }) else null
                        val down: (() -> Unit)? = if (index == episodes.lastIndex) ({ go(firstTile) }) else null
                        val watched = episodeStatuses.watched(episode)
                        EpisodeRow(
                            episode = episode,
                            status = episodeStatuses.of(episode),
                            next = episode.id == next?.id,
                            onPlay = { play(episode) },
                            onMenu = { asking = episode },
                            onToggleWatched = { onSetEpisodeWatched(episode, !watched) },
                            playModifier = Modifier.at(Spot.episode(episode.id)).onArrows(up = up, down = down, left = { toMenu() }),
                            tickModifier = Modifier.at(Spot.tick(episode.id)).onArrows(up = up, down = down, right = {}),
                            onFocus = { tick -> arrived(if (tick) Spot.tick(episode.id) else Spot.episode(episode.id), index + 1) },
                            modifier = inside
                        )
                    }
                } else item(key = "picture") {
                    // as tall as leaves room for one line of "More like this"
                    // The trailer in it is put aside once less than half of it can be seen, and under anything that is laid over the page
                    val inSight by remember { derivedStateOf { list.firstVisibleItemIndex == 0 && list.layoutInfo.visibleItemsInfo.firstOrNull()?.let { -it.offset < it.size / 2 } != false } }
                    BigPicture(content, trailers, inSight && !showPlusAsk && cardMenu.target == null, inside.fillMaxWidth().height((this@TitleFrame.maxHeight - MangoDimens.NavBarHeight - HeadingHeight - tileHeight - 26.dp).coerceAtLeast(180.dp)))
                }
                if (similar?.isEmpty() != true) item(key = "more") { WallHeading("More like this", inside, above = 14.dp) }
                if (similar == null) items(if (withEpisodes) 2 else 1, key = { "grey_$it" }) {
                    // still ones: many shimmering boxes at once stalled a Fire TV
                    Row(inside.padding(bottom = TileGap), horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                        repeat(TILES_ACROSS) { Box(Modifier.weight(1f).height(tileHeight).background(Color.White.copy(alpha = 0.09f), RoundedCornerShape(WideTileCorner))) }
                    }
                } else itemsIndexed(tileRows, key = { index, _ -> "tiles_$index" }) { index, titles ->
                    val below = tileRows.getOrNull(index + 1)
                    Row(inside.padding(bottom = TileGap), horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                        titles.forEachIndexed { column, title ->
                            key(title.id) {
                                val place = Spot.tile(title.id)
                                WideTile(
                                    content = title,
                                    onClick = { open(title) },
                                    onFocusChanged = { if (it) arrived(place, headingAt + 1 + index) },
                                    modifier = Modifier.weight(1f).height(tileHeight).at(place).onArrows(
                                        up = if (index > 0) null else ({ if (episodes.isNotEmpty()) go(Spot.episode(episodes.last().id)) else if (withEpisodes) go(Spot.MARK) else runCatching { nav.requestFocus() } }),
                                        down = if (below == null) ({}) else if (column >= below.size) ({ go(Spot.tile(tiles.last().id)) }) else null,
                                        left = if (column == 0) ({ toMenu() }) else null,
                                        right = if (column == titles.lastIndex) ({}) else null
                                    )
                                )
                            }
                        }
                        repeat(TILES_ACROSS - titles.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private val HeadingHeight = 14.dp + 21.dp + 9.dp

/** The picture behind the page and the top bar over it, which what scrolls goes under. */
@Composable
private fun TitleFrame(content: Content, nav: FocusRequester, start: FocusRequester?, onNavigate: (String) -> Unit, scrolled: () -> Boolean, page: @Composable BoxWithConstraintsScope.() -> Unit) {
    val backdrop = rememberSoftBackdrop(remember(content.id, content.backdropUrl, content.posterUrl) { listOf(content.backdropUrl.takeIf { it != content.posterUrl }, metahub("background", content.id), content.posterUrl) })
    val moved by rememberUpdatedState(scrolled)
    BoxWithConstraints(Modifier.fillMaxSize().background(MangoBackground).drawBehind { with(backdrop) { draw(size) } }.limitVerticalKeyRepeat()) {
        val screenHeight = maxHeight
        page()
        Box(
            Modifier.fillMaxWidth().height(BandHeight + BandFade).drawBehind {
                if (!moved()) return@drawBehind
                val whole = Size(size.width, screenHeight.toPx())
                fun strip(from: Float, to: Float, alpha: Float) = clipRect(top = from, bottom = to) { with(backdrop) { draw(whole, alpha) } }
                val solid = BandHeight.toPx()
                strip(0f, solid, 1f)
                val steps = 4
                val step = BandFade.toPx() / steps
                repeat(steps) { strip(solid + it * step, solid + (it + 1) * step, (steps - it) / (steps + 1f)) }
            }
        )
        TopNavBar(
            transparentBackground = true,
            modifier = Modifier.align(Alignment.TopCenter),
            selectedLabel = "Home",
            selectedItemFocusRequester = nav,
            contentFocusRequester = start,
            onItemClick = { label -> routeForNavLabel(label)?.let(onNavigate) },
            onNavigateDown = { start?.let { runCatching { it.requestFocus() } } }
        )
    }
}

/** How long a film's page is open before its trailer is fetched, unseen at first: the page itself comes first. */
private const val TRAILER_MS = 1200L

/** A film's picture with its logo in the corner. Its trailer plays in their place, as in Home's posters. */
@Composable
private fun BigPicture(content: Content, trailers: HomeTrailers?, inSight: Boolean, modifier: Modifier) {
    BoxWithConstraints(modifier.clip(RoundedCornerShape(PictureCorner)).background(Color(0xFF15151A))) {
        var playing by remember { mutableStateOf(false) }
        if (trailers != null) {
            // so wide that the black bars of a 2.39:1 trailer fall outside
            val width = maxOf(maxWidth, maxHeight * 2.39f)
            PanelTrailer(content, content.trailerIds, DpSize(width, width * 9f / 16f), trailers, wait = TRAILER_MS, goOn = true, inSight = inSight, window = TrailerWindow(corner = PictureCorner, below = BandHeight + BandFade, cover = { StillPicture(content) }), onPlaying = { playing = it })
        }
        val shown = animateFloatAsState(if (playing) 0f else 1f, tween(if (playing) 600 else 200), label = "bigPicture")
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }) { StillPicture(content) }
    }
}

@Composable
private fun BoxScope.StillPicture(content: Content) {
    FirstPicture(
        sources = remember(content) { listOf(content.backdropUrl.takeIf { it != content.posterUrl }, metahub("background", content.id), content.posterUrl) },
        description = null,
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop,
        alignment = BiasAlignment(0f, -0.76f), // faces are high in most of them
        opaque = true
    )
    Box(Modifier.fillMaxSize().drawBehind {
        drawRect(Brush.radialGradient(listOf(Color(0xB808080A), Color(0x0008080A)), center = Offset(0f, size.height), radius = size.width * 0.5f))
        drawRect(Brush.verticalGradient(0.65f to Color(0x0008080A), 1f to Color(0x7308080A)))
    })
    FirstPicture(
        sources = remember(content) { listOf(content.logoUrl, metahub("logo", content.id)) },
        description = null,
        contentScale = ContentScale.Fit,
        alignment = Alignment.BottomStart,
        opaque = false,
        modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 18.dp).size(width = 188.dp, height = 80.dp)
    ) {
        Text(
            text = content.title,
            color = Color.White,
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp, lineHeight = 27.sp, shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 2f), 8f)),
            fontWeight = FontWeight.ExtraBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(0.6f).padding(start = 20.dp, bottom = 18.dp)
        )
    }
}

/** The page's outline while the title is looked up: its own picture and logo when the page before knew them, and still grey boxes. */
@Composable
internal fun TitlePageSkeleton(preview: Content?, onNavigate: (String) -> Unit) {
    val nav = remember { FocusRequester() }
    TitleFrame(preview ?: Content("", ContentType.MOVIE, "", "", null, null), nav, null, onNavigate, { false }) {
        @Composable
        fun grey(width: Float, height: Dp, top: Dp, corner: Dp = 5.dp) = Box(Modifier.padding(top = top).fillMaxWidth(width).height(height).background(Color.White.copy(alpha = 0.09f), RoundedCornerShape(corner)))
        Column(Modifier.padding(start = SideStart, top = MangoDimens.NavBarHeight).width(SideWidth)) {
            if (preview != null) TitleName(preview) else grey(0.7f, TitleNameHeight, 0.dp)
            grey(0.8f, 13.dp, 12.dp)
            grey(0.55f, 13.dp, 7.dp)
            grey(1f, 62.dp, 12.dp)
            grey(1f, 33.dp, 16.dp, 9.dp)
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(top = MangoDimens.NavBarHeight, end = MangoDimens.ScreenPaddingHorizontal)
                .width(maxWidth - SideStart - MangoDimens.ScreenPaddingHorizontal - SideWidth - SideGap).height(290.dp).background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(PictureCorner))
        )
    }
}
