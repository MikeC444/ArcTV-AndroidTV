package com.mangotv.app.ui.browse

import android.text.format.DateFormat
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.streaming.FeatureTile
import com.mangotv.app.data.streaming.GroupTitle
import com.mangotv.app.data.streaming.NewEpisode
import com.mangotv.app.data.streaming.ServiceFeature
import com.mangotv.app.data.streaming.ServiceFeature.TileLook
import com.mangotv.app.data.streaming.ServiceFeature.TitlesLook
import com.mangotv.app.data.streaming.TOP_TEN_COUNT
import com.mangotv.app.data.streaming.label
import com.mangotv.app.data.streaming.latestEpisodes
import com.mangotv.app.data.streaming.weekOf
import com.mangotv.app.ui.components.CardPlace
import com.mangotv.app.ui.components.FirstPicture
import com.mangotv.app.ui.components.HeroIcons
import com.mangotv.app.ui.components.HeroPlayButton
import com.mangotv.app.ui.components.HeroRoundButton
import com.mangotv.app.ui.components.LocalCardActionsMenu
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.components.cardPlace
import com.mangotv.app.ui.components.focusRing
import com.mangotv.app.ui.components.metahub
import com.mangotv.app.ui.components.sidewaysStaysInside
import com.mangotv.app.ui.home.glideToStart
import com.mangotv.app.ui.theme.MangoDimens
import java.time.LocalDate
import java.time.format.TextStyle as DayStyle
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val Gap = 9.dp
private val Corner = 10.dp
private val Side = MangoDimens.ScreenPaddingHorizontal
private val Night = Color(0xFF15151A)

/** A picture is shown from a little above its middle: faces are there. */
private val UpperPart = BiasAlignment(0f, -0.4f)
private const val SPOTLIGHT_MS = 8000L
/** The carousel goes on this long after it last did; after a press it waits longer, so nothing changes under someone who is choosing. */
private const val CAROUSEL_MS = 3000L
private const val CAROUSEL_USED_MS = 7000L
private const val SETTLED_MS = 140L

/** Wide pictures of a title, the best first; [small] is enough for a card in a row. */
private fun wide(content: Content, small: Boolean = false): List<String?> =
    listOf(content.backdropUrl?.let { if (small) it.replace("/t/p/w1280/", "/t/p/w780/") else it }, metahub("background", content.id), content.posterUrl)

/** Upright pictures for a small card. (The server hands out TVmaze's original scans, and TVmaze has each in a size for a card as well.) */
private fun upright(content: Content): List<String?> = listOf(content.posterUrl?.replace("/original_untouched/", "/medium_portrait/"), metahub("poster", content.id), content.posterUrl)

/** The row that only this service has. The titles of a pressed tile, or of "See all", are listed under it; pressing again brings everything back. */
@Composable
internal fun FeatureBand(
    feature: ServiceFeature,
    row: ServiceRow,
    glow: Color,
    group: String?,
    onGroup: (String?) -> Unit,
    onOpen: (Content) -> Unit,
    onPlay: (Content) -> Unit,
    door: BandDoor
) {
    val all = remember { FocusRequester() }
    val group0 = (feature as? ServiceFeature.Titles)?.takeIf { it.all != null }?.group
    /** Up goes to "See all" where there is one; else the page takes it. */
    val up: (() -> Unit)? = if (group0 != null && row is ServiceRow.Titles) ({ runCatching { all.requestFocus() } }) else null
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Side), verticalAlignment = Alignment.CenterVertically) {
            WallHeading(feature.title)
            if (group0 != null && row is ServiceRow.Titles) {
                SeeAll(if (group == group0) "Show everything" else "See all", { onGroup(if (group == group0) null else group0) }, Modifier.padding(start = 12.dp, top = 7.dp).upDown(down = { runCatching { door.spot.requestFocus() } }), all, door)
            }
            if (feature is ServiceFeature.Episodes) {
                Spacer(Modifier.weight(1f))
                Text("Air times from TVmaze", color = Color.White.copy(alpha = 0.8f), style = small(), modifier = Modifier.padding(top = 7.dp))
            }
        }
        when {
            feature is ServiceFeature.Tiles && row is ServiceRow.Tiles -> TileRow(feature, glow, group, onGroup, door)
            feature is ServiceFeature.Titles && row is ServiceRow.Titles -> when (feature.look) {
                TitlesLook.CARDS -> Cards(row.items, feature.tile, glow, group, onGroup, onOpen, up, door)
                TitlesLook.SPOTLIGHT -> Spotlight(row.items.map { it.content }, onOpen, onPlay, up, door)
                TitlesLook.CAROUSEL -> Carousel(row.items.map { it.content }, onOpen, up, door)
                TitlesLook.BOX_SETS -> BoxSets(row.items, onOpen, door)
            }
            feature is ServiceFeature.Episodes && row is ServiceRow.Episodes -> if (feature.week) Week(row, glow, onOpen, door) else Latest(row, glow, onOpen, door)
            else -> Box(Modifier.fillMaxWidth().padding(horizontal = Side).height(heightOf(feature)).background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(Corner)))
        }
    }
}

/** How tall the row is, so nothing under it moves when it comes. */
private fun heightOf(feature: ServiceFeature): Dp = when (feature) {
    is ServiceFeature.Tiles -> heightOf(feature.look)
    is ServiceFeature.Titles -> when (feature.look) {
        TitlesLook.CARDS -> CardHeight
        TitlesLook.SPOTLIGHT -> SpotlightHeight
        TitlesLook.CAROUSEL -> CarouselHeight + DotsHeight
        TitlesLook.BOX_SETS -> BoxHeight
    }
    is ServiceFeature.Episodes -> if (feature.week) DayHeight + Gap + DayCardHeight else EpisodeHeight + EpisodeTextHeight
}

private fun heightOf(look: TileLook) = when (look) {
    TileLook.BRANDS -> 112.dp
    TileLook.UNIVERSES -> 150.dp
    TileLook.CHANNELS -> 138.dp
    TileLook.FEARS -> 182.dp
}

private val CardHeight = 182.dp
private val SpotlightHeight = 236.dp
private val CarouselHeight = 250.dp
private val DotsHeight = 17.dp
private val BoxHeight = 158.dp
private val DayHeight = 28.dp
private val DayCardHeight = 168.dp
private val EpisodeHeight = 134.dp
private val EpisodeTextHeight = 42.dp

@Composable
private fun small(size: Float = 11.5f): TextStyle = MaterialTheme.typography.labelMedium.copy(fontSize = size.sp, lineHeight = (size * 1.35f).sp)

@Composable
private fun strong(size: Float): TextStyle = MaterialTheme.typography.titleSmall.copy(fontSize = size.sp, lineHeight = (size * 1.2f).sp, fontWeight = FontWeight.Bold)

@Composable
private fun SeeAll(text: String, onClick: () -> Unit, modifier: Modifier, requester: FocusRequester, door: BandDoor) {
    var focused by remember { mutableStateOf(false) }
    TvFocusSurface(
        onClick = onClick, modifier = modifier.height(24.dp), shape = RoundedCornerShape(50), backgroundColor = if (focused) Color.White else Color.White.copy(alpha = 0.14f), borderWidth = 0.dp,
        focusedScale = 1f, focusedElevation = 0f, focusRequester = requester, bringIntoViewOnFocus = false,
        onFocusChanged = {
            focused = it
            if (it) door.onFocus(null)
        }
    ) { Text(text, color = if (focused) Color.Black else Color.White, style = small(12f), fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Center).padding(horizontal = 12.dp)) }
}

/**
 * A picture that opens something. The one the remote is on has the white edge and grows by less than half the gap to the next one. With [menuFor] holding OK
 * opens that title's menu. [chosen] gives it a lasting edge in the service's colour.
 */
@Composable
private fun PictureCard(
    name: String,
    pictures: List<String?>,
    onClick: () -> Unit,
    modifier: Modifier,
    door: BandDoor,
    onFocus: () -> Unit,
    menuFor: Content? = null,
    chosen: Color? = null,
    corner: Dp = Corner,
    alignment: Alignment = UpperPart,
    content: @Composable BoxScope.() -> Unit
) {
    val menu = LocalCardActionsMenu.current
    val place = remember(corner) { CardPlace(corner) }
    val picture = remember(pictures) { pictures.firstOrNull { it != null } }
    val shape = RoundedCornerShape(corner)
    var focused by remember { mutableStateOf(false) }
    TvFocusSurface(
        onClick = onClick,
        onLongClick = menuFor?.let { { menu.open(it, place) } },
        onLongClickKeyReleased = { menu.armFocus(it) },
        modifier = modifier.cardPlace(place).semantics {
            contentDescription = name
            if (chosen != null) selected = true
        },
        shape = shape, backgroundColor = Night, borderColor = Color.White, borderWidth = 3.dp, focusedScale = 1.03f, focusedElevation = 0f, bringIntoViewOnFocus = false,
        onFocusChanged = {
            focused = it
            if (it) {
                onFocus()
                door.onFocus(picture)
            } else door.onLeave(picture)
        }
    ) {
        FirstPicture(pictures, null, Modifier.fillMaxSize(), ContentScale.Crop, alignment, opaque = true) {
            if (menuFor != null) Text(name, color = Color.White, style = strong(12.5f), textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.Center).padding(10.dp))
        }
        content()
        if (!focused) Box(Modifier.fillMaxSize().border(if (chosen != null) 2.5.dp else 1.dp, chosen ?: Color.White.copy(alpha = 0.10f), shape))
    }
}

/* ── Tiles: brands, universes, channels, fears ── */

@Composable
private fun TileRow(feature: ServiceFeature.Tiles, glow: Color, group: String?, onGroup: (String?) -> Unit, door: BandDoor) {
    var spot by rememberSaveable { mutableIntStateOf(0) }
    Row(Modifier.fillMaxWidth().padding(horizontal = Side).sidewaysStaysInside(), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        feature.tiles.forEachIndexed { i, tile ->
            Tile(tile, feature.look, glow, group == tile.id, onGroup, Modifier.weight(1f).height(heightOf(feature.look)).then(if (i == spot) Modifier.focusRequester(door.spot) else Modifier), door) { spot = i }
        }
    }
}

/** [look] is null for a tile among pictures of titles. */
@Composable
private fun Tile(tile: FeatureTile, look: TileLook?, glow: Color, on: Boolean, onGroup: (String?) -> Unit, modifier: Modifier, door: BandDoor, onFocus: () -> Unit) {
    val pictures = remember(tile) { listOf(metahub("background", tile.art)) }
    val tint = Color(0xFF000000 or tile.tint)
    val low = look == TileLook.UNIVERSES || look == TileLook.CHANNELS || look == TileLook.FEARS
    PictureCard(tile.name, pictures, { onGroup(if (on) null else tile.id) }, modifier, door, onFocus, chosen = if (on) glow else null) {
        val pad = if (look == TileLook.CHANNELS || look == TileLook.FEARS) 14.dp else 12.dp
        Column(
            Modifier.fillMaxSize().shade(look, tint, on).padding(start = pad, end = pad, top = 10.dp, bottom = if (look == TileLook.UNIVERSES) 34.dp else if (low) pad else 10.dp),
            horizontalAlignment = if (low) Alignment.Start else Alignment.CenterHorizontally,
            verticalArrangement = if (low) Arrangement.spacedBy(6.dp, Alignment.Bottom) else Arrangement.Center
        ) {
            if (tile.logo) TitleLogo(tile.art, tile.name, Modifier.height(46.dp).widthIn(max = 124.dp), if (low) Alignment.BottomStart else Alignment.Center, white = tile.id == "missionimpossible", nameSize = 18f) else Mark(tile)
        }
        tile.note?.let {
            Text(it, color = Color.White, style = small(12f), fontWeight = FontWeight.Medium, textAlign = if (look == null) TextAlign.Center else TextAlign.Start, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp))
        }
    }
}

private fun Modifier.shade(look: TileLook?, tint: Color, on: Boolean): Modifier = drawBehind {
    when (look) {
        TileLook.UNIVERSES -> {
            drawRect(Brush.linearGradient(0f to tint.copy(alpha = 0.6f), 0.8f to tint.copy(alpha = 0f), start = Offset(0f, size.height * 0.4f), end = Offset(size.width, size.height * 0.6f)))
            drawRect(Brush.verticalGradient(0.2f to tint.copy(alpha = 0f), 1f to tint.copy(alpha = 0.94f)))
        }
        TileLook.CHANNELS -> drawRect(Brush.linearGradient(0.12f to tint, 0.42f to tint.copy(alpha = 0.7f), 0.9f to tint.copy(alpha = 0.1f), start = Offset(0f, size.height * 0.7f), end = Offset(size.width, size.height * 0.3f)))
        TileLook.FEARS -> {
            if (on) drawRect(Color(0x80780000))
            drawRect(Brush.verticalGradient(listOf(Color(0x403C0000), Color(0xEB140000))))
        }
        else -> drawRect(Brush.verticalGradient(listOf(tint.copy(alpha = 0.48f), tint.copy(alpha = 0.78f))))
    }
}

/** A name in letters that look the part. */
@Composable
private fun Mark(tile: FeatureTile) {
    @Composable
    fun name(text: String, size: Float, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Black, spacing: Float = 0f, family: FontFamily? = null, style: FontStyle = FontStyle.Normal, lines: Int = 1) =
        Text(text, color = Color.White, style = TextStyle(fontSize = size.sp, lineHeight = (size * 1.12f).sp, fontWeight = weight, letterSpacing = spacing.em, fontFamily = family ?: MaterialTheme.typography.titleLarge.fontFamily, fontStyle = style), maxLines = lines, softWrap = lines > 1, modifier = modifier)
    when {
        tile.id == "disney" -> name(tile.name, 30f, weight = FontWeight.Bold, family = FontFamily.Serif, style = FontStyle.Italic)
        tile.id == "pixar" -> name("PIXAR", 24f, Modifier.padding(start = 5.dp), FontWeight.Bold, 0.2f, FontFamily.Serif)
        tile.id == "marvel" -> name("MARVEL", 24f, Modifier.background(Color(0xFFD81F26)).padding(horizontal = 8.dp, vertical = 2.dp), spacing = -0.04f)
        tile.id == "natgeo" -> Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(20.dp, 30.dp).border(4.5.dp, Color(0xFFFFCC00)))
            name("NATIONAL\nGEOGRAPHIC", 13f, Modifier.padding(start = 9.dp), FontWeight.ExtraBold, 0.02f, lines = 2)
        }
        tile.id == "dc" -> Box(Modifier.padding(bottom = 10.dp).size(74.dp).border(4.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) { name("DC", 33f, spacing = -0.05f) }
        tile.name.startsWith("BBC ") -> {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                "BBC".forEach { Box(Modifier.size(17.dp).background(Color.White), contentAlignment = Alignment.Center) { Text(it.toString(), color = Color.Black, style = strong(11.5f), fontWeight = FontWeight.Black) } }
            }
            name(tile.name.drop(4).uppercase(), 29f, spacing = -0.02f)
        }
        else -> name(tile.name, 18.5f)
    }
}

/** A title's own logo, or its name when it has none. */
@Composable
private fun TitleLogo(id: String, name: String, modifier: Modifier, alignment: Alignment, white: Boolean = false, nameSize: Float, lines: Int = 2, own: String? = null) {
    val urls = remember(id, own) { listOfNotNull(own, metahub("logo", id)).distinct() }
    var failed by remember(urls) { mutableIntStateOf(0) }
    val url = urls.getOrNull(failed)
    if (url == null) {
        Text(name, color = Color.White, style = strong(nameSize), fontWeight = FontWeight.ExtraBold, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = if (alignment == Alignment.BottomStart) TextAlign.Start else TextAlign.Center)
    } else {
        AsyncImage(url, contentDescription = null, onError = { failed++ }, modifier = modifier, contentScale = ContentScale.Fit, alignment = alignment, colorFilter = if (white) ColorFilter.tint(Color.White) else null)
    }
}

/* ── Titles: HBO's cards, Prime's spotlight, Apple's carousel, Peacock's box sets ── */

private val CardShade = Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color(0xE6050508))

@Composable
private fun Cards(items: List<GroupTitle>, tile: FeatureTile?, glow: Color, group: String?, onGroup: (String?) -> Unit, onOpen: (Content) -> Unit, up: (() -> Unit)?, door: BandDoor) {
    var spot by rememberSaveable { mutableIntStateOf(0) }
    Row(Modifier.fillMaxWidth().padding(horizontal = Side).sidewaysStaysInside().upDown(up = up), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        fun Modifier.at(i: Int) = if (i == spot) focusRequester(door.spot) else this
        items.forEachIndexed { i, (content) ->
            key(content.id) {
                PictureCard(content.title, remember(content) { wide(content, small = true) }, { onOpen(content) }, Modifier.weight(1f).height(CardHeight).at(i), door, { spot = i }, menuFor = content) {
                    Box(Modifier.fillMaxSize().background(CardShade).padding(horizontal = 12.dp, vertical = 11.dp), contentAlignment = Alignment.BottomStart) {
                        TitleLogo(content.id, content.title, Modifier.height(46.dp).widthIn(max = 124.dp), Alignment.BottomStart, nameSize = 16.5f)
                    }
                }
            }
        }
        if (tile != null) Tile(tile, null, glow, group == tile.id, onGroup, Modifier.weight(1f).height(CardHeight).at(items.size), door) { spot = items.size }
    }
}

/** One large picture with a list beside it: the one the remote is on in the list is the one that is shown. It moves on by itself until it is used. */
@Composable
private fun Spotlight(items: List<Content>, onOpen: (Content) -> Unit, onPlay: (Content) -> Unit, up: (() -> Unit)?, door: BandDoor) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    var used by rememberSaveable { mutableStateOf(false) }
    // where the remote was last: Play, More info, or one of the list
    var spot by rememberSaveable { mutableIntStateOf(PLAY) }
    val list = remember(items.size) { List(items.size) { FocusRequester() } }
    val play = remember { FocusRequester() }
    val at = index.coerceIn(items.indices)
    LaunchedEffect(at, used) {
        if (used || items.size < 2) return@LaunchedEffect
        delay(SPOTLIGHT_MS)
        index = (at + 1) % items.size
    }
    // running down the list only the last one's large picture is fetched
    var shown by remember { mutableIntStateOf(at) }
    LaunchedEffect(at) {
        if (used) delay(SETTLED_MS)
        shown = at
    }
    val content = items[shown.coerceIn(items.indices)]
    fun focus(place: Int, picture: String?) {
        used = true
        spot = place
        door.onFocus(picture)
    }
    fun Modifier.at(place: Int) = if (place == spot) focusRequester(door.spot) else this
    // The large picture has the outline the ones in the list have, while the remote is on one of its buttons
    var onButtons by remember { mutableStateOf(false) }
    val outline = animateFloatAsState(if (onButtons) 1f else 0f, tween(140), label = "spotlightOutline")
    Row(Modifier.fillMaxWidth().padding(horizontal = Side).height(SpotlightHeight).sidewaysStaysInside(), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        Box(
            Modifier.weight(3.15f).fillMaxHeight().clip(RoundedCornerShape(Corner)).background(Night).drawWithContent {
                drawContent()
                val line = 3.dp.toPx()
                drawRoundRect(Color.White, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius(Corner.toPx() - line / 2), Stroke(line), alpha = outline.value)
            }
        ) {
            Crossfade(content, animationSpec = tween(450), label = "spotlight") { shownNow ->
                Box(Modifier.fillMaxSize()) {
                    FirstPicture(remember(shownNow) { wide(shownNow) }, shownNow.title, Modifier.fillMaxSize(), ContentScale.Crop, UpperPart, opaque = true)
                    Box(Modifier.fillMaxSize().drawBehind {
                        drawRect(Brush.horizontalGradient(0f to Color(0xDB080C18), 0.55f to Color(0x33080C18), 1f to Color(0x00080C18)))
                        drawRect(Brush.verticalGradient(0.6f to Color(0x00080C18), 1f to Color(0x99080C18)))
                    })
                    Column(Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 76.dp)) {
                        TitleLogo(shownNow.id, shownNow.title, Modifier.height(76.dp).widthIn(max = 220.dp), Alignment.BottomStart, nameSize = 26f)
                        Text(listOfNotNull("TV Show", shownNow.year?.toString(), shownNow.genres.firstOrNull()?.name).joinToString("  ·  "), color = Color.White, style = small(13f), fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 10.dp))
                    }
                }
            }
            Row(Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 22.dp).onHasFocus { onButtons = it }.upDown(up = up), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // the remote's place is told by the row around the buttons, as they are the featured card's own
                val picture = remember(content) { wide(content).firstOrNull { it != null } }
                Box(Modifier.focusRequester(play).at(PLAY).onHasFocus { if (it) focus(PLAY, picture) else door.onLeave(picture) }) { HeroPlayButton(onClick = { onPlay(items[at]) }) }
                Box(Modifier.at(INFO).onHasFocus { if (it) focus(INFO, picture) else door.onLeave(picture) }) {
                    HeroRoundButton(HeroIcons.Info, "More info", onClick = { onOpen(items[at]) }, modifier = Modifier.focusProperties { right = list[at] })
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items.forEachIndexed { i, one ->
                val menu = LocalCardActionsMenu.current
                val place = remember { CardPlace(Corner) }
                val picture = remember(one) { wide(one).firstOrNull { it != null } }
                TvFocusSurface(
                    onClick = { onOpen(one) },
                    onLongClick = { menu.open(one, place) },
                    onLongClickKeyReleased = { menu.armFocus(it) },
                    modifier = Modifier.weight(1f).fillMaxWidth().cardPlace(place).at(FIRST + i)
                        .focusProperties { left = play }
                        .upDown(up = if (i == 0) up else ({ list[i - 1].requestFocus() }), down = if (i == items.lastIndex) null else ({ list[i + 1].requestFocus() }))
                        .semantics { selected = i == at },
                    shape = RoundedCornerShape(Corner), backgroundColor = Color.White.copy(alpha = if (i == at) 0.2f else 0.08f), borderColor = Color.White, borderWidth = 3.dp,
                    focusedScale = 1f, focusedElevation = 0f, focusRequester = list[i], bringIntoViewOnFocus = false,
                    onFocusChanged = {
                        if (it) {
                            index = i
                            focus(FIRST + i, picture)
                        } else door.onLeave(picture)
                    }
                ) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(0.41f)) { FirstPicture(remember(one) { wide(one, small = true) }, null, Modifier.fillMaxSize(), ContentScale.Crop, Alignment.Center, opaque = true) }
                        Text(one.title, color = Color.White, style = strong(12.5f), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 9.dp))
                    }
                }
            }
        }
    }
}

private fun Modifier.onHasFocus(told: (Boolean) -> Unit): Modifier = onFocusChanged { told(it.hasFocus) }

private const val PLAY = 0
private const val INFO = 1
private const val FIRST = 2

/** Very large pictures, one in the middle and the next ones looking in at the sides, around and around. Left and right turn it under the remote's edge, which stays where it is, and it goes on by itself. */
@Composable
private fun Carousel(items: List<Content>, onOpen: (Content) -> Unit, up: (() -> Unit)?, door: BandDoor) {
    val count = items.size
    var turn by rememberSaveable { mutableIntStateOf(0) } // not brought back to 0 after a round, so it always turns the short way
    val moved = animateFloatAsState(turn.toFloat(), tween(480, easing = CubicBezierEasing(0.3f, 0.9f, 0.25f, 1f)), label = "carousel")
    val at = Math.floorMod(turn, count)
    val content = items[at]
    val picture = remember(content) { wide(content).firstOrNull { it != null } }
    val menu = LocalCardActionsMenu.current
    val place = remember { CardPlace(CarouselCorner) }
    var focused by remember { mutableStateOf(false) }
    /** How often a press turned it, and whether the last turn was one. */
    var presses by remember { mutableIntStateOf(0) }
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(turn, focused, menu.target != null) {
        if (count < 2 || menu.target != null) return@LaunchedEffect
        delay(if (pressed) CAROUSEL_USED_MS else CAROUSEL_MS)
        pressed = false
        turn++
    }
    // The page takes the colours of what was chosen, not of each that comes by: that would redraw the whole screen all the time
    val lit = remember(focused, presses) { picture }
    LaunchedEffect(lit, focused) { if (focused) door.onFocus(lit) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth * 0.615f
        val step = width + 14.dp
        val inSight by remember { derivedStateOf { floor(moved.value).toInt().let { (it - 1)..(it + if (moved.value == floor(moved.value)) 1 else 2) } } }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(CarouselHeight), contentAlignment = Alignment.Center) {
                for (slot in inSight) key(slot) { Slide(items[Math.floorMod(slot, count)], Modifier.size(width, CarouselHeight).graphicsLayer { translationX = (slot - moved.value) * step.toPx() }) { abs(slot - moved.value) } }
                TvFocusSurface(
                    // (just as it goes on by itself, the one that is still in the middle)
                    onClick = { onOpen(if (pressed) content else items[Math.floorMod(moved.value.roundToInt(), count)]) },
                    onLongClick = { menu.open(content, place) },
                    onLongClickKeyReleased = { menu.armFocus(it) },
                    modifier = Modifier.size(width, CarouselHeight).cardPlace(place).upDown(up = up).onPreviewKeyEvent { event ->
                        val by = if (event.key == Key.DirectionLeft) -1 else if (event.key == Key.DirectionRight) 1 else return@onPreviewKeyEvent false
                        if (event.type == KeyEventType.KeyDown) {
                            turn += by
                            presses++
                            pressed = true
                        }
                        true
                    }.semantics { contentDescription = content.title },
                    shape = RoundedCornerShape(CarouselCorner), borderColor = Color.White, borderWidth = 3.5.dp, focusedScale = 1f, focusedElevation = 0f, focusRequester = door.spot, bringIntoViewOnFocus = false,
                    onFocusChanged = {
                        focused = it
                        if (!it) door.onLeave(lit)
                    }
                ) {}
            }
            Row(Modifier.height(DotsHeight).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(5.5.dp)) {
                repeat(count) { i ->
                    val wide by animateFloatAsState(if (i == at) 1f else 0f, tween(300), label = "dot")
                    Box(Modifier.size(5.dp + 12.dp * wide, 5.dp).background(Color.White.copy(alpha = 0.36f + 0.64f * wide), CircleShape))
                }
            }
        }
    }
}

private val CarouselCorner = 18.dp

/** [away]: how many places from the middle; those at the sides are dim and without their words. */
@Composable
private fun Slide(content: Content, modifier: Modifier, away: () -> Float) {
    Box(modifier.clip(RoundedCornerShape(CarouselCorner)).background(Night)) {
        FirstPicture(remember(content) { wide(content) }, null, Modifier.fillMaxSize().graphicsLayer { alpha = 1f - 0.55f * away().coerceIn(0f, 1f) }, ContentScale.Crop, UpperPart, opaque = true)
        Column(
            Modifier.fillMaxSize().graphicsLayer { alpha = (1f - 1.6f * away()).coerceIn(0f, 1f) }.background(CardShade).padding(start = 60.dp, end = 60.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.Bottom)
        ) {
            TitleLogo(content.id, content.title, Modifier.height(50.dp).widthIn(max = 210.dp), Alignment.BottomCenter, white = true, nameSize = 25f)
            Text(content.description, color = Color.White, style = small(13f), fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A line that slides so the one with the remote is at its start, as Home's rows do. */
@Composable
private fun Strip(spot: Int, modifier: Modifier = Modifier, gap: Dp = Gap, content: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(spot) {
        if (first[0]) first[0] = false else list.glideToStart(spot)
    }
    LazyRow(state = list, modifier = modifier.fillMaxWidth().sidewaysStaysInside(), contentPadding = PaddingValues(horizontal = Side), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Bottom, content = content)
}

/** Netflix's ten most popular titles today, each with its number tucked behind it; grey while they are on their way. */
@Composable
internal fun TopTenBand(titles: List<Content>?, onOpen: (Content) -> Unit, door: BandDoor) {
    var spot by rememberSaveable { mutableIntStateOf(0) }
    val width = 98.dp
    val line = Color(0xFF85858F)
    Column(Modifier.fillMaxWidth()) {
        WallHeading(TOP_TEN_TITLE, Modifier.padding(horizontal = Side))
        if (titles == null) {
            Row(Modifier.fillMaxWidth().clipToBounds().padding(start = Side), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                repeat(5) { i ->
                    RankNumber(i + 1, width, line)
                    Box(Modifier.size(width, width * 1.5f).background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(Corner)))
                }
            }
        } else Strip(spot, gap = 6.dp) {
            itemsIndexed(titles.take(TOP_TEN_COUNT), key = { _, one -> one.id }) { i, one ->
                Row(verticalAlignment = Alignment.Bottom) {
                    RankNumber(i + 1, width, line)
                    PictureCard(one.title, remember(one) { listOf(one.posterUrl, metahub("poster", one.id), one.backdropUrl) }, { onOpen(one) }, Modifier.size(width, width * 1.5f).then(if (i == spot) Modifier.focusRequester(door.spot) else Modifier), door, { spot = i }, menuFor = one, alignment = Alignment.Center) {}
                }
            }
        }
    }
}

/** Long-running series as box sets: posters behind one another, and how many seasons there are. */
@Composable
private fun BoxSets(items: List<GroupTitle>, onOpen: (Content) -> Unit, door: BandDoor) {
    var spot by rememberSaveable { mutableIntStateOf(0) }
    Strip(spot) { itemsIndexed(items, key = { _, one -> one.content.id }) { i, one -> BoxSet(one, { onOpen(one.content) }, Modifier.width((MangoWidth - Gap * 3) / 4).height(BoxHeight).then(if (i == spot) Modifier.focusRequester(door.spot) else Modifier), door) { spot = i } } }
}

@Composable
private fun BoxSet(title: GroupTitle, onClick: () -> Unit, modifier: Modifier, door: BandDoor, onFocus: () -> Unit) {
    val content = title.content
    val menu = LocalCardActionsMenu.current
    val place = remember { CardPlace(Corner) }
    var focused by remember { mutableStateOf(false) }
    val open = animateFloatAsState(if (focused) 1f else 0f, tween(240), label = "boxSet")
    TvFocusSurface(
        onClick = onClick,
        onLongClick = { menu.open(content, place) },
        onLongClickKeyReleased = { menu.armFocus(it) },
        modifier = modifier.semantics { contentDescription = "${content.title}, ${title.seasons ?: 0} seasons" },
        shape = RoundedCornerShape(0.dp), borderWidth = 0.dp, focusedScale = 1f, focusedElevation = 0f, bringIntoViewOnFocus = false,
        onFocusChanged = {
            focused = it
            if (it) {
                onFocus()
                door.onFocus(content.posterUrl)
            } else door.onLeave(content.posterUrl)
        }
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.cardPlace(place).fillMaxHeight().width(BoxHeight * 2 / 3).drawBehind {
                    fun behind(color: Color, by: Float, scale: Float) = drawRoundRect(color, Offset(by + size.width * (1f - scale) / 2, size.height * (1f - scale) / 2), Size(size.width * scale, size.height * scale), CornerRadius(Corner.toPx()))
                    behind(Color(0xFF4A4A52), (16f + 5f * open.value).dp.toPx(), 0.88f)
                    behind(Color(0xFF77777F), (8.5f + 2.5f * open.value).dp.toPx(), 0.94f)
                }
            ) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(Corner)).background(Night)) { FirstPicture(remember(content) { upright(content) }, null, Modifier.fillMaxSize(), ContentScale.Crop, Alignment.Center, opaque = true) }
                if (focused) Box(Modifier.fillMaxSize().border(3.dp, Color.White, RoundedCornerShape(Corner)))
            }
            Column(Modifier.padding(start = 28.dp)) {
                title.seasons?.let {
                    Text(it.toString(), color = Color.White, style = TextStyle(fontSize = 42.sp, lineHeight = 42.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.04).em), maxLines = 1, softWrap = false)
                    Text(if (it == 1) "season" else "seasons", color = Color.White, style = strong(12.5f))
                }
                Text(content.title, color = Color.White.copy(alpha = 0.82f), style = small(11.5f), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
            }
        }
    }
}

/** The page between its sides on the 960dp every TV has. */
private val MangoWidth = 960.dp - Side * 2

/* ── New episodes: Crunchyroll's week, Hulu's last few days ── */

/** Monday to Sunday with each day's best-known new episode; pressing a day shows all of that day's, and again closes it. */
@Composable
private fun Week(row: ServiceRow.Episodes, glow: Color, onOpen: (Content) -> Unit, door: BandDoor) {
    val days = remember(row) { weekOf(row.episodes, row.now) }
    val today = remember(row) { row.now.toLocalDate() }
    val near = remember(days) { days.indices.filter { days[it].second.isNotEmpty() }.minByOrNull { abs(days[it].first.toEpochDay() - today.toEpochDay()) } ?: 0 }
    var open by rememberSaveable { mutableIntStateOf(-1) }
    var onDay by rememberSaveable { mutableStateOf(true) } // the remote was last on the days, not on what is under them
    var day by rememberSaveable { mutableIntStateOf(near) }
    var card by rememberSaveable { mutableIntStateOf(0) } // of an open day
    val dayFocus = remember { List(7) { FocusRequester() } }
    val under = remember { FocusRequester() }
    fun Modifier.door(here: Boolean) = if (here) focusRequester(door.spot) else this
    Row(Modifier.fillMaxWidth().padding(horizontal = Side).sidewaysStaysInside(), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        days.forEachIndexed { i, (date, list) ->
            DayButton(
                name = if (date == today) "Today" else date.dayOfWeek.getDisplayName(DayStyle.SHORT, Locale.getDefault()), count = list.size, color = if (date == today) glow else null, on = i == open,
                onClick = {
                    card = 0
                    open = if (open == i) -1 else i
                },
                // from above always onto today, or the day that is open
                modifier = Modifier.weight(1f).focusRequester(dayFocus[i]).door(onDay && i == day).then(if (i == (if (open >= 0) open else near)) Modifier.focusRequester(door.first) else Modifier)
                    .upDown(down = { runCatching { under.requestFocus() } }),
                onFocus = {
                    onDay = true
                    day = i
                    door.onFocus(null)
                }
            )
        }
    }
    Spacer(Modifier.height(Gap))
    val shown = days.getOrNull(open)?.second.orEmpty()
    if (shown.isEmpty()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Side).sidewaysStaysInside(), horizontalArrangement = Arrangement.spacedBy(Gap)) {
            days.forEachIndexed { i, (_, list) ->
                val size = Modifier.weight(1f).height(DayCardHeight)
                val best = list.firstOrNull()
                if (best == null) {
                    Box(size.background(Color.White.copy(alpha = 0.04f), RoundedCornerShape(Corner)), contentAlignment = Alignment.Center) { Text("Nothing new", color = Color.White.copy(alpha = 0.66f), style = small(12f)) }
                } else {
                    DayCard(best, row, onOpen, size.door(!onDay && i == day).then(if (i == day) Modifier.focusRequester(under) else Modifier).upDown(up = { runCatching { dayFocus[i].requestFocus() } }), door) {
                        onDay = false
                        day = i
                    }
                }
            }
        }
    } else key(open) {
        Strip(card.coerceIn(shown.indices), Modifier.upDown(up = { runCatching { dayFocus[open].requestFocus() } })) {
            itemsIndexed(shown, key = { _, one -> one.content.id }) { i, one ->
                val here = i == card.coerceIn(shown.indices)
                DayCard(one, row, onOpen, Modifier.width((MangoWidth - Gap * 4) / 5).height(DayCardHeight).door(!onDay && here).then(if (here) Modifier.focusRequester(under) else Modifier), door) {
                    onDay = false
                    card = i
                }
            }
        }
    }
}

@Composable
private fun DayButton(name: String, count: Int, color: Color?, on: Boolean, onClick: () -> Unit, modifier: Modifier, onFocus: () -> Unit) {
    val ink = if (on || color != null) Color.Black else Color.White
    val fill = if (on) Color.White else color ?: Color.White.copy(alpha = 0.1f)
    val words: @Composable BoxScope.() -> Unit = {
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(name, color = ink.copy(alpha = if (count == 0) 0.55f else 1f), style = strong(13f), maxLines = 1)
            if (count > 0) Text(count.toString(), color = ink.copy(alpha = 0.85f), style = small(11f), fontWeight = FontWeight.SemiBold)
        }
    }
    if (count == 0) {
        Box(modifier.height(DayHeight).background(fill.copy(alpha = 0.06f), CircleShape), content = words)
        return
    }
    var focused by remember { mutableStateOf(false) }
    val ring = animateFloatAsState(if (focused) 1f else 0f, tween(140), label = "day")
    TvFocusSurface(
        onClick = onClick, modifier = modifier.focusRing { ring.value }.height(DayHeight).semantics { selected = on }, shape = CircleShape, backgroundColor = if (focused && fill.alpha < 1f) Color.White.copy(alpha = 0.24f) else fill, borderWidth = 0.dp,
        focusedScale = 1f, focusedElevation = 0f, bringIntoViewOnFocus = false,
        onFocusChanged = {
            focused = it
            if (it) onFocus()
        },
        content = words
    )
}

private val EpisodeShade = Brush.verticalGradient(0.4f to Color.Transparent, 0.82f to Color(0xF008080A), 1f to Color(0xF008080A))

@Composable
private fun DayCard(episode: NewEpisode, row: ServiceRow.Episodes, onOpen: (Content) -> Unit, modifier: Modifier, door: BandDoor, onFocus: () -> Unit) {
    val context = LocalContext.current
    val content = episode.content
    val time = remember(episode, row) { if (episode.airs <= row.now.toInstant()) "Out now" else DateFormat.getTimeFormat(context).format(Date(episode.airs.toEpochMilli())) }
    PictureCard(content.title, remember(content) { upright(content) }, { onOpen(content) }, modifier, door, onFocus, menuFor = content, alignment = Alignment.Center) {
        Column(Modifier.fillMaxSize().background(EpisodeShade).padding(horizontal = 9.dp, vertical = 8.dp), verticalArrangement = Arrangement.Bottom) {
            Text(content.title, color = Color.White, style = strong(12.5f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${episode.label} · $time", color = Color.White.copy(alpha = 0.88f), style = small(11f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** The newest episode of each show of the last few days. */
@Composable
private fun Latest(row: ServiceRow.Episodes, glow: Color, onOpen: (Content) -> Unit, door: BandDoor) {
    val list = remember(row) { latestEpisodes(row.episodes, row.now) }
    var spot by rememberSaveable { mutableIntStateOf(0) }
    Strip(spot) {
        itemsIndexed(list, key = { _, one -> one.first.content.id }) { i, (episode, ago) ->
            val content = episode.content
            Column(Modifier.width((MangoWidth - Gap * 3) / 4)) {
                PictureCard(
                    content.title, remember(content) { listOf(metahub("background", content.id)) + upright(content) }, { onOpen(content) },
                    Modifier.fillMaxWidth().height(EpisodeHeight).then(if (i == spot) Modifier.focusRequester(door.spot).focusRequester(door.first) else Modifier), door, { spot = i }, menuFor = content
                ) {
                    val day: LocalDate = row.now.toLocalDate().minusDays(ago.toLong())
                    Text(
                        if (ago == 0) "Today" else if (ago == 1) "Yesterday" else day.dayOfWeek.getDisplayName(DayStyle.FULL, Locale.getDefault()),
                        color = if (ago == 0) Color.Black else Color.White, style = small(11.5f), fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(9.dp).background(if (ago == 0) glow else Color(0xD60A0A0E), RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 2.5.dp)
                    )
                }
                Column(Modifier.height(EpisodeTextHeight).padding(top = 7.dp)) {
                    Text(content.title, color = Color.White, style = strong(13.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(episode.label, color = Color.White.copy(alpha = 0.76f), style = small(11.5f))
                }
            }
        }
    }
}
