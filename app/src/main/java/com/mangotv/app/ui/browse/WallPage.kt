package com.mangotv.app.ui.browse

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.navigation.MangoRoutes
import com.mangotv.app.navigation.routeForNavLabel
import com.mangotv.app.ui.components.CardPlace
import com.mangotv.app.ui.components.Choices
import com.mangotv.app.ui.components.FirstPicture
import com.mangotv.app.ui.components.HeroPlayButton
import com.mangotv.app.ui.components.LocalCardActionsMenu
import com.mangotv.app.ui.components.SlideTabs
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.components.cardPlace
import com.mangotv.app.ui.components.limitVerticalKeyRepeat
import com.mangotv.app.ui.components.metahub
import com.mangotv.app.ui.components.sidewaysStaysInside
import com.mangotv.app.ui.detail.PendingDetailCache
import com.mangotv.app.ui.home.LightFall
import com.mangotv.app.ui.home.PanelDetails
import com.mangotv.app.ui.home.TopNavBar
import com.mangotv.app.ui.home.glideToStart
import com.mangotv.app.ui.home.rememberAmbientLight
import com.mangotv.app.ui.home.rememberPanelDetails
import com.mangotv.app.ui.home.shortRuntime
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.MangoMotion
import com.mangotv.app.ui.theme.MangoSurface
import com.mangotv.app.ui.theme.TextPrimary
import com.mangotv.app.ui.theme.WatchedGreen
import java.util.Locale
import kotlin.math.max
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Posters across, and between them and their rows. */
internal const val WALL_ACROSS = 6
private val WallGap = 14.dp
private val WallCorner = 10.dp
private val LogoHeight = 60.dp

/** Free above the heading of a wall: what is over it is out of sight behind the top bar once the heading has come up to it. */
private val UnderBar = 12.dp

/** How far the poster with the remote grows: by less than half the gap, so it covers none of its neighbours. */
private const val GROWN = 1.05f

/** How long the remote rests on a poster before its facts show (so none are drawn while running along), before what is not known of it is looked up, and before the page takes its colours. */
private const val FACTS_MS = 90L
private const val LOOKUP_MS = 260L
private const val SETTLE_MS = 600L
private const val LIGHT_FADE_MS = 2200
private val WallLight = LightFall(top = 0.72f, bottom = 0.34f)

/** The posters disappear under the top bar from here up; when the page is at rest there is nothing on this line. */
private val BandHeight = 60.dp
private val BandFade = 6.dp

/** What a page of posters says when it has none: an icon, a line or two, and perhaps something to do. */
class WallMessage(val icon: ImageVector?, val title: String, val text: String? = null, val button: String? = null, val buttonIcon: ImageVector? = null, val onButton: () -> Unit = {})

/**
 * What a streaming service's page has above its wall instead of a name: its [logo] in its own light ([glow]), then the choices and the sort in one line, then
 * perhaps a [band] of its own, and a [heading] over the posters. [credit] is said under the last of them.
 */
class WallTop(val navLabel: String, val glow: Color, val logo: @Composable () -> Unit, val heading: String, val band: WallBand? = null, val credit: String? = null)

/** A row of its own between the choices and the wall. The remote only goes there once it is [ready]; from above it lands on its [BandDoor.first] when it has [twoDoors]. */
class WallBand(val ready: Boolean, val twoDoors: Boolean = false, val content: @Composable (BandDoor) -> Unit)

/** How a band and the page around it work together. */
class BandDoor(
    /** Where the remote was last in it, or starts. */
    val spot: FocusRequester,
    val first: FocusRequester,
    /** The remote is on something in the band, with this picture; the page takes its colours after a while. */
    val onFocus: (picture: String?) -> Unit,
    val onLeave: (picture: String?) -> Unit
)

/**
 * Movies, TV Shows and My List in the modern layout: the name with the sort at its right, a line of choices, and a wall of large posters, lit by the one the
 * remote was on last (the web app's `WallLayout` and `PosterWall`). A poster only lifts a little and shows its facts, and no other one moves.
 *
 * With the remote: down from the top bar is the chosen of the [tabs], then the posters; up from the tabs is the [sort], then the bar. The row the remote is on
 * comes to rest right under the bar. Coming back from a title finds the same poster again. [listKey] says which list this is: another one starts at its top.
 *
 * With a [top] it is a streaming service's page. [more] shows grey posters after the last one while others are on their way, and [read] is another number for each
 * lot of titles that came, also when none of them is listed: then the next lot is asked for.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WallPage(
    title: String,
    items: List<Content>,
    listKey: String,
    sort: Choices?,
    tabs: Choices?,
    onNavigate: (String) -> Unit,
    loading: Boolean = false,
    message: WallMessage? = null,
    onLoadMore: () -> Unit = {},
    top: WallTop? = null,
    more: Boolean = false,
    read: Int = 0
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val menu = LocalCardActionsMenu.current
    val nav = remember { FocusRequester() }
    val sortFocus = remember { FocusRequester() }
    val tabsFocus = remember { FocusRequester() }
    val posterFocus = remember { FocusRequester() }
    val buttonFocus = remember { FocusRequester() }
    val bandSpot = remember { FocusRequester() }
    val bandFirst = remember { FocusRequester() }
    val band by rememberUpdatedState(top?.band)
    /** What is in the list above the first row of posters, the heading right over it included. */
    val above = if (top == null) 1 else if (top.band == null) 2 else 3
    val heading = rememberUpdatedState(above - 1)
    val now by rememberUpdatedState(items)
    val showing = !loading && items.isNotEmpty()
    val rows = remember(items) { items.chunked(WALL_ACROSS) }

    // The poster the remote was on last, kept while a title is open. Only read in effects and key presses, so moving about recomposes nothing but the two posters.
    val spotKey = rememberSaveable { mutableStateOf<String?>(null) }
    val spotId = rememberSaveable { mutableStateOf<String?>(null) }
    val spotIndex = rememberSaveable { mutableIntStateOf(0) }
    /** The poster that [posterFocus] belongs to. */
    var asked by remember { mutableIntStateOf(-1) }
    /** The row the remote is on; -1 above the posters, null when it has not been anywhere yet. */
    var row by remember { mutableStateOf<Int?>(null) }
    /** The remote is, or was before a title was opened, in the band. */
    val inBand = rememberSaveable { mutableStateOf(false) }

    /** The page may be on its way (see [row]): the remote is put there as soon as that part of it is in sight. */
    suspend fun land(requester: FocusRequester) {
        repeat(60) {
            withFrameNanos { }
            if (runCatching { requester.requestFocus() }.isSuccess) return
        }
    }
    suspend fun toPoster(index: Int) {
        val i = index.coerceIn(0, (now.size - 1).coerceAtLeast(0))
        asked = i
        val at = i / WALL_ACROSS
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == at + heading.value + 1 }) {
            // Under a tall band the first posters are not in sight yet. The page goes to where it will rest: jumping to the poster itself took it too far, and it came back down
            if (row != at) row = at else listState.scrollToItem(at + heading.value + 1)
        }
        land(posterFocus)
    }
    fun spot(): Int = if (spotKey.value != listKey) 0 else now.indexOfFirst { it.id == spotId.value }.takeIf { it >= 0 } ?: spotIndex.intValue
    fun toHead(requester: FocusRequester) {
        row = -1
        inBand.value = false
        scope.launch {
            if (top != null) return@launch land(requester)
            if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0)
            withFrameNanos { }
            runCatching { requester.requestFocus() }
        }
    }
    fun toBand(fromAbove: Boolean) {
        row = -1
        inBand.value = true
        scope.launch { land(if (fromAbove && band?.twoDoors == true) bandFirst else bandSpot) }
    }
    fun downFromBand() {
        if (showing) scope.launch { toPoster(spot()) } else if (!loading && message?.button != null) {
            row = 0 // (under a tall band the button is not in sight yet)
            scope.launch { land(buttonFocus) }
        }
    }
    fun downFromTabs() = if (band?.ready == true) toBand(fromAbove = true) else downFromBand()
    fun upFromPosters() {
        if (band?.ready == true) toBand(fromAbove = false) else toHead(if (tabs != null) tabsFocus else if (sort != null) sortFocus else nav)
    }
    // What the button does can take it off the page (Retry): the remote goes up to the choices then, not to whatever Compose finds first
    val hasButton by rememberUpdatedState(!loading && items.isEmpty())
    fun press(button: () -> Unit) {
        button()
        scope.launch {
            repeat(2) { withFrameNanos { } }
            if (!hasButton) toHead(if (tabs != null) tabsFocus else nav)
        }
    }
    fun open(content: Content) {
        val provider = content.providerId ?: return
        PendingDetailCache.stash(content)
        onNavigate(MangoRoutes.detail(provider, content.type, content.id))
    }

    var started by remember { mutableStateOf(false) }
    LaunchedEffect(showing, loading, top?.band?.ready) {
        if (started) return@LaunchedEffect
        val own = top?.band
        if (inBand.value && own != null) {
            if (!own.ready) return@LaunchedEffect
            started = true
            return@LaunchedEffect toBand(fromAbove = false)
        }
        if (!inBand.value && spotKey.value == listKey && spotId.value != null) {
            if (loading) return@LaunchedEffect // it is about to be there
            started = true
            if (showing) return@LaunchedEffect toPoster(spot())
        }
        started = true
        if (top != null && tabs != null) return@LaunchedEffect toHead(tabsFocus)
        runCatching { nav.requestFocus() }
    }
    // The band went from under the remote (its genre was blocked)
    LaunchedEffect(top?.band?.ready == true) { if (started && inBand.value && row == -1 && top?.band?.ready != true) toHead(if (tabs != null) tabsFocus else nav) }
    // The posters went from under the remote (the addons changed, or the list is empty now)
    LaunchedEffect(showing) { if (!showing && (row ?: -1) >= 0 && menu.target == null) toHead(if (tabs != null) tabsFocus else nav) }
    // More titles came into a sorted list and pushed the poster to another place: the remote stays on that title
    LaunchedEffect(items) {
        if (!showing || (row ?: -1) < 0 || menu.target != null || spotKey.value != listKey) return@LaunchedEffect
        if (items.getOrNull(spotIndex.intValue)?.id != spotId.value) toPoster(spot())
    }
    // A menu entry took the poster off the page: the remote goes to the one that is in its place now
    DisposableEffect(menu) {
        val back: () -> Unit = { if (inBand.value) toBand(fromAbove = false) else if (now.isNotEmpty()) scope.launch { toPoster(spotIndex.intValue) } else toHead(if (tabs != null) tabsFocus else nav) }
        menu.fallbackFocus = back
        onDispose { if (menu.fallbackFocus === back) menu.fallbackFocus = null }
    }
    // Another genre or sort: from the top again
    LaunchedEffect(listKey) { if (row != null) listState.scrollToItem(0) }
    val density = LocalDensity.current
    LaunchedEffect(row) {
        val at = row ?: return@LaunchedEffect
        when {
            at < 0 || heading.value + at == 0 -> listState.animateScrollToItem(0)
            // The first posters rest with their heading over them, which is out of sight on the way up from the second ones
            at == 0 -> listState.glideToStart(heading.value, height = with(density) { HeadingAbove.roundToPx() + HeadingLine.roundToPx() + HeadingBelow.roundToPx() })
            else -> listState.glideToStart(heading.value + at + 1)
        }
    }
    LaunchedEffect(listState, rows.size, showing, read) {
        if (!showing) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { if (it >= rows.size + heading.value - 2) onLoadMore() }
    }

    // The page's light: the first title's, then that of the poster the remote rests on
    var litKey by rememberSaveable { mutableStateOf<String?>(null) }
    var litUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var pointed by remember { mutableStateOf<String?>(null) }
    val key by rememberUpdatedState(listKey)
    LaunchedEffect(pointed) {
        val url = pointed ?: return@LaunchedEffect
        do {
            snapshotFlow { listState.isScrollInProgress }.first { !it }
            delay(SETTLE_MS)
        } while (listState.isScrollInProgress)
        litUrl = url
        litKey = key
    }
    val held = remember { arrayOfNulls<String>(1) }
    val url = when {
        litKey == listKey -> litUrl
        top != null -> null // the service's own light
        loading -> held[0] // while titles are fetched it stays as it is
        else -> items.firstOrNull()?.picture
    }
    held[0] = url
    val light = rememberAmbientLight(url, null, WallLight, LIGHT_FADE_MS, top?.glow)
    val door = remember { BandDoor(bandSpot, bandFirst, onFocus = { row = -1; inBand.value = true; pointed = it }, onLeave = { if (pointed == it) pointed = null }) }

    BoxWithConstraints(Modifier.fillMaxSize().background(MangoBackground).drawBehind { with(light) { draw(size) } }.limitVerticalKeyRepeat()) {
        val screenHeight = maxHeight
        val posterWidth = (maxWidth - MangoDimens.ScreenPaddingHorizontal * 2 - WallGap * (WALL_ACROSS - 1)) / WALL_ACROSS

        // The rows are moved by the page alone
        CompositionLocalProvider(LocalBringIntoViewSpec provides MangoMotion.DisabledBringIntoViewSpec) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = MangoDimens.NavBarHeight, bottom = 30.dp)) {
                if (top != null) {
                    item(key = "head") {
                        Column(Modifier.fillMaxWidth().padding(bottom = if (top.band == null) UnderBar else 0.dp)) {
                            Box(Modifier.fillMaxWidth().height(LogoHeight), contentAlignment = Alignment.Center) { top.logo() }
                            Row(Modifier.fillMaxWidth().padding(start = MangoDimens.ScreenPaddingHorizontal, end = MangoDimens.ScreenPaddingHorizontal, top = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                val line = Modifier.upDown(up = { runCatching { nav.requestFocus() } }, down = ::downFromTabs)
                                if (tabs != null) SlideTabs(tabs, tabsFocus, line, after = if (sort != null) sortFocus else null)
                                if (sort != null) SlideTabs(sort, sortFocus, line, before = if (tabs != null) tabsFocus else null)
                            }
                        }
                    }
                    top.band?.let { own ->
                        item(key = "band") {
                            Box(Modifier.fillMaxWidth().padding(bottom = UnderBar).upDownAfter(up = { toHead(if (tabs != null) tabsFocus else nav) }, down = ::downFromBand)) { own.content(door) }
                        }
                    }
                    item(key = "heading") { WallHeading(top.heading, Modifier.padding(horizontal = MangoDimens.ScreenPaddingHorizontal), above = HeadingAbove) }
                } else item(key = "head") {
                    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = MangoDimens.ScreenPaddingHorizontal).heightIn(min = 38.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(title, color = TextPrimary, style = MaterialTheme.typography.displayMedium.copy(fontSize = 27.sp, lineHeight = 32.sp), fontWeight = FontWeight.ExtraBold)
                            if (sort != null) {
                                SlideTabs(sort, sortFocus, Modifier.upDown(up = { runCatching { nav.requestFocus() } }, down = { if (tabs != null) runCatching { tabsFocus.requestFocus() } else downFromTabs() }))
                            }
                        }
                        if (tabs != null) {
                            SlideTabs(
                                choices = tabs,
                                requester = tabsFocus,
                                separate = true,
                                edge = MangoDimens.ScreenPaddingHorizontal,
                                modifier = Modifier.padding(top = 12.dp).fillMaxWidth().upDown(up = { runCatching { (if (sort != null) sortFocus else nav).requestFocus() } }, down = ::downFromTabs)
                            )
                        }
                    }
                }
                if (loading) {
                    // still ones: a screen full of shimmering boxes stalled a Fire TV
                    items(2, key = { "grey_$it" }) { GreyRow(posterWidth) }
                } else if (rows.isEmpty()) {
                    if (message != null) item(key = "message") { Message(message, buttonFocus, ::press, Modifier.height(if (top == null) screenHeight - 200.dp else 170.dp), up = ::upFromPosters) }
                } else {
                    itemsIndexed(rows, key = { index, _ -> "row_$index" }) { rowIndex, titles ->
                        val up: (() -> Unit)? = if (rowIndex > 0) null else ::upFromPosters
                        // a last row that is shorter: down lands on its last poster, from any column
                        val next = rows.getOrNull(rowIndex + 1)
                        Row(
                            Modifier.padding(start = MangoDimens.ScreenPaddingHorizontal, bottom = WallGap).sidewaysStaysInside().then(if (up != null) Modifier.upDown(up = up) else Modifier),
                            horizontalArrangement = Arrangement.spacedBy(WallGap)
                        ) {
                            titles.forEachIndexed { column, content ->
                                val index = rowIndex * WALL_ACROSS + column
                                key(content.id) {
                                    WallPoster(
                                        content = content,
                                        width = posterWidth,
                                        onClick = { open(content) },
                                        modifier = Modifier
                                            .then(if (index == asked) Modifier.focusRequester(posterFocus) else Modifier)
                                            .then(if (next != null && column >= next.size) Modifier.upDown(down = { scope.launch { toPoster(now.lastIndex) } }) else Modifier),
                                        onFocusChanged = { has ->
                                            if (has) {
                                                row = rowIndex
                                                spotKey.value = listKey
                                                spotId.value = content.id
                                                spotIndex.intValue = index
                                                pointed = content.picture
                                                inBand.value = false
                                            } else if (pointed == content.picture) pointed = null
                                        }
                                    )
                                }
                            }
                            if (more && next == null) repeat(WALL_ACROSS - titles.size) { GreyPoster(posterWidth) }
                        }
                    }
                    if (more) item(key = "ahead") { GreyRow(posterWidth) }
                    else if (top?.credit != null) item(key = "credit") {
                        Text(top.credit, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp), modifier = Modifier.padding(horizontal = MangoDimens.ScreenPaddingHorizontal, vertical = 6.dp))
                    }
                }
            }
        }

        // Once the page is scrolled, the light lies over the posters that pass under the top bar as well
        Box(
            Modifier.fillMaxWidth().height(BandHeight + BandFade).drawBehind {
                if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) return@drawBehind
                val whole = Size(size.width, screenHeight.toPx())
                fun strip(from: Float, to: Float, alpha: Float) = clipRect(top = from, bottom = to) { with(light) { draw(whole, alpha) } }
                val solid = BandHeight.toPx()
                drawRect(MangoBackground, size = Size(size.width, solid))
                strip(0f, solid, 1f)
                val steps = 4
                val step = BandFade.toPx() / steps
                repeat(steps) { strip(solid + it * step, solid + (it + 1) * step, (steps - it) / (steps + 1f)) }
            }
        )
        TopNavBar(
            transparentBackground = true,
            modifier = Modifier.align(Alignment.TopCenter),
            selectedLabel = top?.navLabel ?: title,
            selectedItemFocusRequester = nav,
            contentFocusRequester = if (tabs != null) tabsFocus else if (sort != null) sortFocus else null,
            onItemClick = { label -> routeForNavLabel(label)?.let(onNavigate) },
            onNavigateDown = { if (tabs != null || sort != null) toHead(if (tabs != null) tabsFocus else sortFocus) else downFromTabs() }
        )
    }
}

/** The picture a title lights the page with. */
private val Content.picture: String? get() = posterUrl ?: backdropUrl

private val HeadingAbove = 4.dp
private val HeadingLine = 21.sp
private val HeadingBelow = 9.dp

/** A heading over a row or a wall on a service's page. */
@Composable
internal fun WallHeading(text: String, modifier: Modifier = Modifier, above: Dp = 16.dp) {
    Text(text, color = TextPrimary, style = MaterialTheme.typography.headlineSmall.copy(fontSize = 17.sp, lineHeight = HeadingLine), fontWeight = FontWeight.ExtraBold, maxLines = 1, modifier = modifier.padding(top = above, bottom = HeadingBelow))
}

@Composable
private fun GreyPoster(width: Dp) = Box(Modifier.size(width, width * 1.5f).background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(WallCorner)))

@Composable
private fun GreyRow(width: Dp) = Row(Modifier.padding(start = MangoDimens.ScreenPaddingHorizontal, bottom = WallGap), horizontalArrangement = Arrangement.spacedBy(WallGap)) { repeat(WALL_ACROSS) { GreyPoster(width) } }

/** As [upDown], but only for presses that nothing inside has taken. */
private fun Modifier.upDownAfter(up: () -> Unit, down: () -> Unit): Modifier = onKeyEvent { event ->
    val act = if (event.key == Key.DirectionUp) up else if (event.key == Key.DirectionDown) down else return@onKeyEvent false
    if (event.type == KeyEventType.KeyDown) act()
    true
}

/** What the remote's up and down do here, instead of going to whatever is nearest. Both halves of a press are taken. */
internal fun Modifier.upDown(up: (() -> Unit)? = null, down: (() -> Unit)? = null): Modifier = onPreviewKeyEvent { event ->
    val act = (if (event.key == Key.DirectionUp) up else if (event.key == Key.DirectionDown) down else null) ?: return@onPreviewKeyEvent false
    if (event.type == KeyEventType.KeyDown) act()
    true
}

@Composable
private fun Message(message: WallMessage, buttonFocus: FocusRequester, onPress: (() -> Unit) -> Unit, modifier: Modifier, up: () -> Unit) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        message.icon?.let { Icon(it, contentDescription = null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.padding(bottom = 14.dp).size(44.dp)) }
        Text(message.title, color = TextPrimary, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        message.text?.let {
            Text(it, color = Color.White.copy(alpha = 0.78f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp).widthIn(max = 520.dp))
        }
        if (message.button != null && message.buttonIcon != null) {
            Spacer(Modifier.height(24.dp))
            HeroPlayButton(onClick = { onPress(message.onButton) }, modifier = Modifier.upDown(up = up, down = {}), focusRequester = buttonFocus, label = message.button, icon = message.buttonIcon)
        }
    }
}

/** The two lines under a poster's name: genre and year, then length or seasons and rating. */
internal fun wallFacts(content: Content, details: PanelDetails?): Pair<String, String> {
    val seasons = max(details?.seasons ?: 0, content.seasons.count { it.seasonNumber > 0 })
    val runtime = (content.runtimeMinutes ?: details?.runtimeMinutes)?.takeIf { it > 0 }
    val long = if (content.type == ContentType.TV_SHOW) seasons.takeIf { it > 0 }?.let { if (it == 1) "1 Season" else "$it Seasons" } else runtime?.let(::shortRuntime)
    val rating = (content.rating ?: details?.rating)?.takeIf { it > 0 }?.let { String.format(Locale.US, "⭐ %.1f", it) }
    return listOfNotNull(content.genres.firstOrNull()?.name ?: details?.genre, (content.year ?: details?.year)?.toString()).joinToString(" • ") to listOfNotNull(long, rating).joinToString(" • ")
}

@Composable
private fun WallPoster(content: Content, width: Dp, onClick: () -> Unit, modifier: Modifier, onFocusChanged: (Boolean) -> Unit) {
    val menu = LocalCardActionsMenu.current
    val place = remember { CardPlace(WallCorner) }
    var focused by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    var rested by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (!focused) {
            open = false
            return@LaunchedEffect
        }
        delay(FACTS_MS)
        open = true
        delay(LOOKUP_MS - FACTS_MS)
        rested = true
    }
    TvFocusSurface(
        onClick = onClick,
        onLongClick = { menu.open(content, place) },
        onLongClickKeyReleased = { requester -> menu.armFocus(requester) },
        modifier = modifier.cardPlace(place).size(width, width * 1.5f),
        shape = RoundedCornerShape(WallCorner),
        focusedScale = GROWN,
        focusedElevation = 0f,
        borderColor = Color.White,
        borderWidth = 3.dp,
        backgroundColor = MangoSurface,
        onFocusChanged = {
            focused = it
            onFocusChanged(it)
        },
        bringIntoViewOnFocus = false
    ) {
        FirstPicture(
            sources = listOf(content.posterUrl, metahub("poster", content.id), content.backdropUrl),
            description = content.title,
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center,
            opaque = true,
            modifier = Modifier.fillMaxSize()
        ) {
            Text(content.title, color = TextPrimary, style = MaterialTheme.typography.titleMedium, maxLines = 4, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(12.dp))
        }
        if (open || rested) Facts(content, open, rested)
        if (content.watched) {
            Box(Modifier.align(Alignment.TopStart).padding(7.dp).size(20.dp).background(WatchedGreen, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, contentDescription = "Watched", tint = Color.White, modifier = Modifier.size(13.dp))
            }
        }
        // a faint light rim, so a dark poster has an edge on the page
        if (!focused) Box(Modifier.fillMaxSize().border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(WallCorner)))
    }
}

private const val RISE_MS = 340
private val RiseEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
private val FactsShade = Brush.verticalGradient(0f to Color.Transparent, 0.42f to Color(0xE6060609), 1f to Color(0xF5060609))

/** The poster's name and facts at its foot: while [shown] they rise from behind its lower edge, on a shade that fades in. What the catalogue leaves out is looked up once [lookUp]. */
@Composable
private fun BoxScope.Facts(content: Content, shown: Boolean, lookUp: Boolean) {
    // It starts at nothing: this is only made once it is to be shown
    val risen = remember { Animatable(0f) }
    LaunchedEffect(shown) { risen.animateTo(if (shown) 1f else 0f, if (shown) tween(RISE_MS, easing = RiseEasing) else tween(200)) }
    val details by rememberPanelDetails(content, enabled = lookUp)
    val there by remember { derivedStateOf { risen.value > 0f } }
    if (!shown && !there) return
    val (first, second) = wallFacts(content, details)
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = risen.value }.background(FactsShade))
        Column(Modifier.fillMaxWidth().padding(top = 58.dp).graphicsLayer { translationY = (1f - risen.value) * size.height }.padding(start = 11.dp, end = 9.dp, bottom = 11.dp)) {
            Text(content.title, color = Color.White, style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp, lineHeight = 17.sp), fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            val line = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp, lineHeight = 16.sp)
            Text(first, color = Color.White.copy(alpha = 0.9f), style = line, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // its line is kept free until it is known that there is nothing for it, so the name does not jump
            if (second.isNotEmpty() || details == null) Text(second, color = Color.White.copy(alpha = 0.9f), style = line, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
