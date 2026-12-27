package com.mangotv.app.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.mangotv.app.data.model.WatchProgress
import com.mangotv.app.data.trailer.TrailerSpot
import com.mangotv.app.data.trailer.trailersNeedWindow
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.mangotv.app.R
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.HomeSection
import com.mangotv.app.data.model.RowStyle
import com.mangotv.app.data.trailer.TrailerBox
import com.mangotv.app.data.trailer.TrailerPlayer
import com.mangotv.app.ui.components.CardPlace
import com.mangotv.app.ui.components.FirstPicture
import com.mangotv.app.ui.components.LocalCardActionsMenu
import com.mangotv.app.ui.components.cardPlace
import com.mangotv.app.ui.components.metahub
import com.mangotv.app.ui.components.StreamingTile
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.components.rememberOpaqueImageRequest
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.MangoMotion
import com.mangotv.app.ui.theme.MangoSurface
import com.mangotv.app.ui.theme.ProgressFill
import com.mangotv.app.ui.theme.ProgressTrack
import com.mangotv.app.ui.theme.TextPrimary
import com.mangotv.app.ui.theme.WatchedGreen
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** How long the remote rests on a poster before it opens, so running along a row does not set every poster off. */
private const val OPEN_MS = 1800L

/** Its wide picture is fetched this long before, and waited for this long after, so that it is there when the poster opens. */
private const val READY_MS = 400L
private const val PATIENCE_MS = 700L

/** Opening: first the wide picture comes over the tall one within the poster's own frame, and only then the frame grows, so the tall one is never seen in a wide frame. Closing is the same backwards. */
private const val COVER_MS = 180
private const val PANEL_MS = 560
private const val CLOSE_MS = 300
private const val UNCOVER_MS = 140
private const val GLIDE_MS = 340

/** How long a poster stays open before its trailer is fetched. Making the player is work a Fire TV Stick feels, so it waits for someone who really stopped here. */
private const val TRAILER_MS = 800L

/** Most trailers are wider than 16:9 and carry black bars: the player is this much bigger than the panel, which pushes them out of sight. */
private const val TRAILER_ZOOM = 1.34f

private val PanelGap = 14.dp
private val PanelCorner = 10.dp
private val PanelShape = RoundedCornerShape(PanelCorner)

/** The white line around the poster with the remote. */
private val PanelRing = 3.dp
private val PanelInfoHeight = 90.dp
private const val POSTERS_ACROSS = 5.6f
private const val TILES_ACROSS = 6

/** The row of tiles ends this far past its first and last one: room for a focused tile, and less than the gap, so nothing of the next one shows. */
private val TileEdge = 12.dp
private val PanelEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val OpenEasing = CubicBezierEasing(0.35f, 0f, 0.15f, 1f)
private val ChipColor = Color(0xDB08080A)
private val PanelTextShadow = Shadow(Color.Black.copy(alpha = 0.75f), Offset(0f, 2f), 8f)

/** The sizes of everything on Home, worked out once from the size of the screen. */
data class HomeSizes(val rowWidth: Dp, val screenHeight: Dp) {
    val inner = (rowWidth - MangoDimens.ScreenPaddingHorizontal * 2).coerceAtLeast(1.dp)
    val panelWidth = ((inner - PanelGap * (POSTERS_ACROSS - 1f)) / POSTERS_ACROSS).coerceAtLeast(1.dp)
    val panelHeight = panelWidth * 1.5f
    val openWidth = minOf(inner, panelHeight * 16f / 9f)
    val tileWidth = ((inner - PanelGap * (TILES_ACROSS - 1)) / TILES_ACROSS).coerceAtLeast(1.dp)
    val tileHeight = tileWidth * 0.58f

    /** The featured card: wider than the rows (its writing starts where they do), and as tall as leaves the top of the next row showing at the bottom of the screen. */
    val cardWidth = (rowWidth - CardEdge * 2).coerceAtLeast(1.dp)
    val cardHeight = (screenHeight - MangoDimens.NavBarHeight - CardGap - NextRowShows).coerceAtLeast(200.dp)

    /** Whether a row of [count] posters fits on the screen even with one of them open: it then stays still. */
    fun fits(count: Int): Boolean = (panelWidth + PanelGap) * (count - 1) + openWidth <= inner

    companion object {
        /** Between the featured card and the tiles. */
        val CardGap = 16.dp

        /** Between the featured card and the sides of the screen. */
        val CardEdge = 26.dp

        /** How much of the row under the featured card is on the screen with it. */
        val NextRowShows = 24.dp
    }
}

/** The one trailer player of Home, or of a film's page, and what it may do; null players (previews, tests) and a switched-off setting mean pictures only. */
class HomeTrailers(val player: TrailerPlayer?, val autoplay: Boolean, val volume: Int, val find: suspend (Content) -> String?)

/**
 * Glides item [index] to the start of the list (just inside its padding) and keeps it on course while other items change size on the way: a poster that is closing,
 * or a row whose description is folding away. (animateScrollToItem works its distance out once, at the start, and would end up beside it.)
 *
 * An item that is not laid out is jumped to, unless the one after it is and its own [height] in pixels is given: where it will come into sight is known then.
 */
suspend fun LazyListState.glideToStart(index: Int, millis: Int = GLIDE_MS, height: Int? = null) {
    fun offset(of: Int) = layoutInfo.visibleItemsInfo.firstOrNull { it.index == of }?.offset
    fun at() = offset(index) ?: height?.let { offset(index + 1)?.minus(it) }
    if (at() == null) {
        scrollToItem(index)
        withFrameNanos { }
    }
    val from = (at() ?: return).toFloat()
    scroll {
        val start = withFrameNanos { it }
        var settled = 0
        while (settled < 4) {
            val t = ((withFrameNanos { it } - start) / 1_000_000f / millis).coerceIn(0f, 1f)
            val now = at() ?: break
            val off = now - from * (1f - PanelEasing.transform(t))
            if (abs(off) >= 0.5f) scrollBy(off)
            if (t >= 1f) settled++
        }
    }
}

/** Moving into a row with the remote's up or down lands on the item the remote was on last, not on whichever is nearest on the screen. */
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.enterAt(index: Int, requester: FocusRequester, listState: LazyListState): Modifier = focusProperties {
    enter = { direction ->
        val vertical = direction == FocusDirection.Up || direction == FocusDirection.Down
        if (vertical && listState.layoutInfo.visibleItemsInfo.any { it.index == index }) requester else FocusRequester.Default
    }
}.focusGroup()

/** UP on the first row goes back to the featured card. Both halves of the key press are taken, so Compose's own focus move never runs as well. */
internal fun Modifier.upLeaves(onUp: (() -> Unit)?): Modifier = if (onUp == null) this else onPreviewKeyEvent { event ->
    if (event.key != Key.DirectionUp) return@onPreviewKeyEvent false
    if (event.type == KeyEventType.KeyDown) onUp()
    true
}

/** The streaming services under the featured card: a strip of tiles, exactly six across, with no heading and no captions (the logos say it). It always stops on whole tiles. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeTilesRow(
    section: HomeSection,
    sizes: HomeSizes,
    onItemClick: (Content) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateUpPastRow: (() -> Unit)? = null,
    onFocusChanged: (Boolean) -> Unit = {},
    targetFocusRequester: FocusRequester? = null,
    targetItemIndex: Int = 0,
    onItemFocusChanged: (Int) -> Unit = {},
    listState: LazyListState = rememberLazyListState()
) {
    var last by rememberSaveable { mutableIntStateOf(0) }
    val lastRequester = remember { FocusRequester() }
    // The tile at the left. It only changes when the remote goes past either end, so the row always rests on whole tiles, however fast the remote moves
    var first by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(first, listState) {
        if (listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == first }?.offset != 0) listState.glideToStart(first)
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides MangoMotion.DisabledBringIntoViewSpec) {
        LazyRow(
            state = listState,
            modifier = modifier
                .padding(horizontal = MangoDimens.ScreenPaddingHorizontal - TileEdge)
                .onFocusChanged { onFocusChanged(it.hasFocus) }
                .upLeaves(onNavigateUpPastRow)
                .enterAt(last, lastRequester, listState),
            contentPadding = PaddingValues(horizontal = TileEdge),
            horizontalArrangement = Arrangement.spacedBy(PanelGap)
        ) {
            itemsIndexed(section.items, key = { _, tile -> tile.id }) { index, tile ->
                StreamingTile(
                    content = tile,
                    onClick = { onItemClick(tile) },
                    width = sizes.tileWidth,
                    height = sizes.tileHeight,
                    modifier = Modifier
                        .then(if (index == last) Modifier.focusRequester(lastRequester) else Modifier)
                        .then(if (index == targetItemIndex && targetFocusRequester != null) Modifier.focusRequester(targetFocusRequester) else Modifier),
                    onFocusChanged = { has ->
                        if (has) {
                            last = index
                            first = first.coerceIn(index - TILES_ACROSS + 1, index)
                            onItemFocusChanged(index)
                        }
                    }
                )
            }
        }
    }
}

/**
 * A row of Home: tall posters with nothing under them. The one the remote rests on opens in place into its wide picture (the ones after it move along) with the
 * title's logo on it, and a line of facts and the description appear under the row. Left open, it plays the title's trailer (see [PanelTrailer]).
 *
 * The poster with the remote is always the first one at the left, unless the whole row fits on the screen: the row then stays where it is.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomePanelRow(
    section: HomeSection,
    sizes: HomeSizes,
    trailers: HomeTrailers,
    onItemClick: (Content) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateUpPastRow: (() -> Unit)? = null,
    onFocusChanged: (Boolean) -> Unit = {},
    targetFocusRequester: FocusRequester? = null,
    targetItemIndex: Int = 0,
    onItemFocusChanged: (Int) -> Unit = {},
    listState: LazyListState = rememberLazyListState()
) {
    val continueWatching = section.style == RowStyle.CONTINUE_WATCHING
    val fits = sizes.fits(section.items.size)
    var last by rememberSaveable { mutableIntStateOf(0) }
    val lastRequester = remember { FocusRequester() }
    // the poster with the remote on it, and the one that is open: the same one a moment later. By id, so a row that changes underneath never opens another title
    var focusedId by remember { mutableStateOf<String?>(null) }
    var openId by remember { mutableStateOf<String?>(null) }
    // the one that is about to open, and the one whose wide picture has come
    var nextId by remember { mutableStateOf<String?>(null) }
    var readyId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(focusedId) {
        val id = focusedId
        if (openId != id) openId = null
        nextId = null
        if (id == null) return@LaunchedEffect
        delay(OPEN_MS - READY_MS)
        nextId = id
        delay(READY_MS)
        withTimeoutOrNull(PATIENCE_MS) { snapshotFlow { readyId == id }.first { it } }
        openId = id
    }
    LaunchedEffect(focusedId, fits) {
        val index = section.items.indexOfFirst { it.id == focusedId }
        if (index >= 0 && !fits) listState.glideToStart(index)
    }

    val openIndex = section.items.indexOfFirst { it.id == openId }
    val openContent = section.items.getOrNull(openIndex)
    val details = openContent?.let { key(it.id) { rememberPanelDetails(it, enabled = true).value } }

    Column(modifier = modifier.onFocusChanged { onFocusChanged(it.hasFocus) }) {
        Text(
            text = section.title,
            color = TextPrimary,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 24.sp),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = MangoDimens.ScreenPaddingHorizontal, end = MangoDimens.ScreenPaddingHorizontal, bottom = 10.dp)
        )
        // The row is moved by glideToStart alone
        CompositionLocalProvider(LocalBringIntoViewSpec provides MangoMotion.DisabledBringIntoViewSpec) {
            LazyRow(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(sizes.panelHeight)
                    .upLeaves(onNavigateUpPastRow)
                    .enterAt(last.coerceAtMost(section.items.lastIndex), lastRequester, listState),
                // room after the last poster, so that it too can stand at the left, before it is open as well
                contentPadding = PaddingValues(
                    start = MangoDimens.ScreenPaddingHorizontal,
                    end = if (fits) MangoDimens.ScreenPaddingHorizontal else sizes.rowWidth - MangoDimens.ScreenPaddingHorizontal - sizes.panelWidth
                ),
                horizontalArrangement = Arrangement.spacedBy(PanelGap)
            ) {
                itemsIndexed(section.items, key = { _, content -> content.id }) { index, content ->
                    HomePanel(
                        content = content,
                        continueWatching = continueWatching,
                        open = content.id == openId,
                        next = content.id == nextId,
                        onReady = { readyId = content.id },
                        details = if (content.id == openId) details else null,
                        sizes = sizes,
                        trailers = trailers,
                        onClick = { onItemClick(content) },
                        modifier = Modifier
                            .then(if (index == last) Modifier.focusRequester(lastRequester) else Modifier)
                            .then(if (index == targetItemIndex && targetFocusRequester != null) Modifier.focusRequester(targetFocusRequester) else Modifier),
                        onFocusChanged = { has ->
                            if (has) {
                                last = index
                                focusedId = content.id
                                onItemFocusChanged(index)
                            } else if (focusedId == content.id) {
                                focusedId = null
                            }
                        }
                    )
                }
            }
        }
        PanelInfo(
            content = openContent,
            details = details,
            // moving along the row the room stays: it would fold away and be back each time, and the rows below with it
            stays = focusedId != null,
            start = MangoDimens.ScreenPaddingHorizontal + if (fits && openIndex > 0) (sizes.panelWidth + PanelGap) * openIndex else 0.dp,
            width = sizes.openWidth
        )
    }
}

/** The facts and the description of the open poster, under the row. The rows below move down to make room for it, and back up when nothing is open. */
@Composable
private fun PanelInfo(content: Content?, details: PanelDetails?, stays: Boolean, start: Dp, width: Dp) {
    var made by remember { mutableStateOf(false) }
    if (content != null) made = true else if (!stays) made = false
    val room = animateFloatAsState(if (made) 1f else 0f, if (made) tween(PANEL_MS, COVER_MS, OpenEasing) else tween(CLOSE_MS, easing = PanelEasing), label = "panelInfoRoom")
    val words = animateFloatAsState(if (content != null) 1f else 0f, if (content != null) tween(PANEL_MS / 2, COVER_MS + PANEL_MS / 3) else tween(UNCOVER_MS), label = "panelInfoWords")
    // what was there stays until it has folded away
    var shown by remember { mutableStateOf<Triple<Content, PanelDetails?, Dp>?>(null) }
    if (content != null && (shown?.first != content || shown?.second != details || shown?.third != start)) shown = Triple(content, details, start)
    val present by remember { derivedStateOf { room.value > 0f } }
    val (title, facts, x) = shown?.takeIf { present || content != null } ?: return
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds()
            .layout { measurable, constraints ->
                val full = PanelInfoHeight.roundToPx()
                val child = measurable.measure(constraints.copy(minHeight = full, maxHeight = full))
                layout(child.width, (full * room.value).roundToInt()) { child.place(0, 0) }
            }
            .graphicsLayer { alpha = words.value }
    ) {
        Column(Modifier.offset(x = x).width(width).padding(top = 9.dp)) {
            Text(
                text = panelFacts(title, facts).joinToString("  •  "),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, lineHeight = 18.sp),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = title.description.ifBlank { facts?.description.orEmpty() },
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
    }
}

/** One poster of a [HomePanelRow]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomePanel(
    content: Content,
    continueWatching: Boolean,
    open: Boolean,
    next: Boolean,
    onReady: () -> Unit,
    details: PanelDetails?,
    sizes: HomeSizes,
    trailers: HomeTrailers,
    onClick: () -> Unit,
    modifier: Modifier,
    onFocusChanged: (Boolean) -> Unit
) {
    val menu = LocalCardActionsMenu.current
    val place = remember(sizes) { CardPlace(corner = 10.dp, restWidth = sizes.panelWidth) }
    // read while laying out and drawing only, so opening never recomposes the poster on every frame
    val openness = animateFloatAsState(if (open) 1f else 0f, if (open) tween(PANEL_MS, COVER_MS, OpenEasing) else tween(CLOSE_MS, easing = PanelEasing), label = "panelOpen")
    val cover = animateFloatAsState(if (open) 1f else 0f, if (open) tween(COVER_MS, easing = LinearEasing) else tween(UNCOVER_MS, CLOSE_MS - UNCOVER_MS / 2, LinearEasing), label = "panelCover")
    val wide by remember { derivedStateOf { cover.value > 0f || openness.value > 0f } }
    val progress = content.watchProgress.takeIf { continueWatching }

    TvFocusSurface(
        onClick = {
            if (open && !continueWatching) trailers.player?.carry(content.id) // (one that is being watched goes on, it has no page to open)
            onClick()
        },
        onLongClick = { menu.open(content, place) },
        onLongClickKeyReleased = { requester -> menu.armFocus(requester) },
        modifier = modifier.cardPlace(place).layout { measurable, _ ->
            val rest = sizes.panelWidth.toPx()
            val width = (rest + (sizes.openWidth.toPx() - rest) * openness.value).roundToInt()
            val child = measurable.measure(Constraints.fixed(width, sizes.panelHeight.roundToPx()))
            layout(child.width, child.height) { child.place(0, 0) }
        },
        shape = PanelShape,
        focusedScale = 1f,
        focusedElevation = 0f,
        borderColor = Color.White,
        borderWidth = PanelRing,
        backgroundColor = MangoSurface,
        onFocusChanged = onFocusChanged,
        bringIntoViewOnFocus = false
    ) {
        // Both pictures keep their own size, in the middle, so nothing is stretched or decoded again while the frame opens around them
        FirstPicture(
            sources = listOf(content.posterUrl, metahub("poster", content.id), content.backdropUrl),
            description = content.title,
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center,
            opaque = true,
            modifier = Modifier.align(Alignment.Center).requiredSize(sizes.panelWidth, sizes.panelHeight)
        ) {
            Text(
                text = content.title,
                color = TextPrimary,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(12.dp)
            )
        }
        if (wide || open || next) {
            val widePicture: @Composable BoxScope.(Modifier) -> Unit = { look ->
                FirstPicture(
                    sources = listOf(content.backdropUrl.takeIf { it != content.posterUrl }, metahub("background", content.id), details?.backdropUrl, content.posterUrl),
                    description = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    opaque = true,
                    onReady = onReady,
                    modifier = Modifier.fillMaxSize().then(look)
                )
            }
            // solid, so that the tall poster is covered as well when the wide picture is late
            Box(Modifier.align(Alignment.Center).requiredSize(sizes.openWidth, sizes.panelHeight).graphicsLayer { alpha = cover.value }.background(MangoSurface)) {
                var playing by remember { mutableStateOf(false) }
                if (open) PanelTrailer(
                    content, content.trailerIds.ifEmpty { details?.trailerIds }, DpSize(sizes.openWidth * TRAILER_ZOOM, sizes.panelHeight * TRAILER_ZOOM), trailers,
                    window = TrailerWindow(
                        edge = PanelRing, corner = PanelCorner - PanelRing,
                        cover = { widePicture(Modifier) },
                        over = {
                            WidePanelText(content, details, continueWatching, sizes, Modifier.fillMaxSize())
                            PanelMarks(content.watched, progress)
                        }
                    ),
                    onPlaying = { playing = it }
                ) else playing = false
                // The trailer is under the picture, which fades away once it really plays (and is back the moment it ends)
                val picture = animateFloatAsState(if (playing) 0f else 1f, tween(if (playing) 600 else 200), label = "panelPicture")
                widePicture(Modifier.graphicsLayer { alpha = picture.value })
            }
            if (wide || open) WidePanelText(content, details, continueWatching, sizes, Modifier.fillMaxSize().graphicsLayer { alpha = openness.value * openness.value })
        }

        PanelMarks(content.watched, progress)
        if (!open) {
            episodeLabel(progress)?.let { label ->
                Text(
                    text = label,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = if (content.watched) 33.dp else 7.dp, top = 7.dp)
                        .background(ChipColor, RoundedCornerShape(5.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
            // a faint light rim, so a dark poster has an edge on the dark page
            Box(Modifier.fillMaxSize().border(1.dp, Color.White.copy(alpha = 0.10f), PanelShape))
        }
    }
}

/** The tick of one that was watched, and how far one is that is being watched. */
@Composable
private fun BoxScope.PanelMarks(watched: Boolean, progress: WatchProgress?) {
    if (watched) {
        Box(Modifier.align(Alignment.TopStart).padding(7.dp).size(20.dp).background(WatchedGreen, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, contentDescription = "Watched", tint = Color.White, modifier = Modifier.size(13.dp))
        }
    }
    if (progress != null) {
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp)
                .height(4.dp)
                .background(ProgressTrack, CircleShape)
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(progress.fraction).background(ProgressFill, CircleShape))
        }
    }
}

/** What lies on an open panel's picture: the title's logo at the bottom left, the Arc mark at the top right and a chip at the bottom right. */
@Composable
private fun WidePanelText(content: Content, details: PanelDetails?, continueWatching: Boolean, sizes: HomeSizes, modifier: Modifier) {
    val bottom = if (continueWatching) 24.dp else 14.dp
    Box(
        modifier.drawBehind {
            drawRect(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent), center = Offset(0f, size.height), radius = size.width * 0.72f))
            drawRect(Brush.verticalGradient(0.62f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.5f)))
        }
    ) {
        Image(painterResource(R.drawable.arc_mark), contentDescription = null, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(22.dp))
        FirstPicture(
            sources = listOf(content.logoUrl, metahub("logo", content.id), details?.logoUrl),
            description = null,
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomStart,
            opaque = false,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, bottom = bottom)
                .size(width = sizes.openWidth * 0.40f, height = sizes.panelHeight * 0.32f)
        ) {
            Text(
                text = content.title,
                color = Color.White,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp, shadow = PanelTextShadow),
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = bottom).widthIn(max = sizes.openWidth * 0.46f)
            )
        }
        panelNote(content, details, continueWatching)?.let { note ->
            HomeChip(note, Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = bottom).widthIn(max = sizes.openWidth * 0.48f))
        }
    }
}

/** A dark label with white writing, on the featured card and on an open poster. */
@Composable
fun HomeChip(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = Color.White,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, lineHeight = 15.sp),
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.background(ChipColor, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 6.dp)
    )
}

/**
 * How a trailer looks where it has to play in a window on top of the page (see [trailersNeedWindow]). The page can't draw on it, so what belongs there is drawn in one more window:
 * [cover], which hides the trailer until it plays and then fades away, and [over], which stays.
 */
internal class TrailerWindow(
    /** Of the picture, left free for what the page draws around it. */
    val edge: Dp = 0.dp,
    val corner: Dp,
    /** From here up is the page's bar at the top, which the trailer goes under. */
    val below: Dp = 0.dp,
    val cover: @Composable BoxScope.() -> Unit,
    val over: (@Composable BoxScope.() -> Unit)? = null
)

/** The cover is there that long before the trailer's window is, and that long after, so that neither is ever seen without the other. */
private const val COVER_LEAD_MS = 120L

/** What has not moved for this long is at rest. */
private const val STILL_MS = 200L

/** Exactly on what it is in. */
private object OnTop : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset = anchorBounds.topLeft
}

/**
 * Puts the trailer's window where the picture is, and shows it when the trailer [plays]. It does not move with the page: a window that is moved on every frame made a Firestick
 * stutter while it scrolled. The page's own picture is there from the first movement until all is at rest again.
 */
@Composable
private fun BoxScope.WindowedTrailer(player: TrailerPlayer, box: TrailerBox?, plays: Boolean, size: DpSize, look: TrailerWindow) {
    val density = LocalDensity.current
    var whole by remember { mutableStateOf(IntSize.Zero) }
    var spot by remember { mutableStateOf<TrailerSpot?>(null) }
    var placed by remember { mutableStateOf<TrailerSpot?>(null) }
    Box(Modifier.matchParentSize().onSizeChanged { whole = it }.padding(look.edge).onGloballyPositioned { at ->
        with(density) {
            val seen = at.boundsInWindow().roundToIntRect()
            val middle = at.positionInWindow() + Offset(at.size.width / 2f, at.size.height / 2f)
            val trailer = IntRect((middle - Offset(size.width.toPx() / 2, size.height.toPx() / 2)).round(), IntSize(size.width.roundToPx(), size.height.roundToPx()))
            val now = TrailerSpot(seen.copy(top = maxOf(seen.top, look.below.roundToPx())), trailer, look.corner.toPx())
            if (now == spot) return@onGloballyPositioned
            spot = now
            if (placed == null) return@onGloballyPositioned
            placed = null
            // at once, not with the next frame
            if (box != null) player.show(box, false)
        }
    })
    LaunchedEffect(box) {
        snapshotFlow { spot }.filterNotNull().collectLatest {
            delay(STILL_MS)
            if (box != null) player.place(box, it)
            placed = it
        }
    }
    // The menu of a poster is drawn by the page, so the trailer would lie on it
    val shown = plays && placed != null && LocalCardActionsMenu.current.target == null
    val cover = remember { Animatable(1f) }
    LaunchedEffect(box, shown) {
        if (box == null) return@LaunchedEffect
        if (!shown) return@LaunchedEffect player.show(box, false)
        cover.snapTo(1f)
        delay(COVER_LEAD_MS)
        player.show(box, true)
        delay(COVER_LEAD_MS)
        cover.animateTo(0f, tween(600))
    }
    val covers by remember { derivedStateOf { cover.value > 0f } }
    if (!shown || whole == IntSize.Zero || (!covers && look.over == null)) return
    Popup(OnTop, properties = PopupProperties(focusable = false, dismissOnBackPress = false, dismissOnClickOutside = false, clippingEnabled = false)) {
        Box(with(density) { Modifier.size(whole.width.toDp(), whole.height.toDp()) }.padding(look.edge).clip(RoundedCornerShape(look.corner))) {
            Box(with(density) { Modifier.align(Alignment.Center).requiredSize(whole.width.toDp(), whole.height.toDp()) }) {
                if (covers) Box(Modifier.fillMaxSize().graphicsLayer { alpha = cover.value }) { look.cover(this) }
                look.over?.invoke(this)
            }
        }
    }
}

/**
 * The open panel's trailer: starts a moment after the panel opened and stops with it. The addon's own trailers come first and the account's look-up (the Trailer
 * button's) when it lists none or none of them plays: [listed] is null until it is known. When nothing plays at all, [onPlaying] is never called and the picture simply stays.
 *
 * Where it has to play in a [window] of its own, that is all done in here, and [onPlaying] is never called: the page's own picture stays, under it.
 *
 * While it is not [inSight] it is kept ready, also when its item of the list is scrolled away, and is back at once. One that was over starts again.
 */
@Composable
internal fun BoxScope.PanelTrailer(content: Content, listed: List<String>?, size: DpSize, trailers: HomeTrailers, wait: Long = TRAILER_MS, goOn: Boolean = false, inSight: Boolean = true, window: TrailerWindow? = null, onPlaying: (Boolean) -> Unit) {
    val player = trailers.player ?: return
    if (!trailers.autoplay) return
    var holder by remember { mutableStateOf<TrailerBox?>(null) }
    // (one that came along from Home plays already)
    var lingered by remember { mutableStateOf(player.carries(content.id)) }
    val known by rememberUpdatedState(listed)
    val windowed = window.takeIf { player.inWindow }
    var plays by remember { mutableStateOf(false) }
    val tell by rememberUpdatedState(if (windowed != null) { on: Boolean -> plays = on } else onPlaying)
    val seen by rememberUpdatedState(inSight)
    LaunchedEffect(inSight) {
        if (!inSight || lingered) return@LaunchedEffect
        delay(wait)
        lingered = true
    }
    if (!lingered) return
    if (goOn) {
        val item = LocalPinnableContainer.current
        DisposableEffect(item) {
            val kept = item?.pin()
            onDispose { kept?.release() }
        }
    }
    AndroidView(
        factory = { context ->
            TrailerBox(context).also { holder = it }
        },
        modifier = Modifier.align(Alignment.Center).requiredSize(size)
    )
    // Read here, not in the effect: that runs right after the box was made and would see it before its key has changed, and so start everything twice
    val box = holder
    if (windowed != null) WindowedTrailer(player, box, plays, size, windowed)
    var round by remember { mutableIntStateOf(0) }
    var over by remember { mutableStateOf(false) }
    var away by remember { mutableStateOf(false) }
    LaunchedEffect(box, inSight) {
        if (box == null || away == !inSight) return@LaunchedEffect
        away = !inSight
        if (away) {
            tell(false)
            player.away(box)
        } else if (over) round++ else player.back(box)
    }
    LaunchedEffect(box, trailers.volume, round) {
        if (box == null) return@LaunchedEffect
        over = false
        // Plays until the trailer is over, true, or until it is known that none of them plays, false
        suspend fun plays(ids: List<String>): Boolean = suspendCancellableCoroutine { done ->
            var played = false
            val trying = player.play(box, ids, trailers.volume, goOn) { event ->
                if (event == TrailerPlayer.Event.PLAYING) played = true
                tell(event == TrailerPlayer.Event.PLAYING && seen)
                if (event != TrailerPlayer.Event.PLAYING && done.isActive) done.resume(played || event == TrailerPlayer.Event.LEFT)
            }
            if (!trying) done.resume(false) else if (!seen) player.away(box)
        }
        try {
            val own = withTimeoutOrNull(8_000) { snapshotFlow { known }.filterNotNull().first() }.orEmpty()
            if (own.isNotEmpty() && plays(own)) return@LaunchedEffect
            val looked = trailers.find(content) ?: return@LaunchedEffect player.explain("none was found for ${content.title}")
            if (looked !in own.take(3)) plays(listOf(looked))
        } finally {
            over = true
            tell(false)
            player.stop(box)
        }
    }
}
