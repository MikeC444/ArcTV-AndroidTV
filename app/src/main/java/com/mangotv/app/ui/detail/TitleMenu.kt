package com.mangotv.app.ui.detail

import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mangotv.app.data.model.CastMember
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.recommend.Feedback
import com.mangotv.app.ui.components.FirstPicture
import com.mangotv.app.ui.components.HeroIcons
import com.mangotv.app.ui.components.MenuRow
import com.mangotv.app.ui.components.PlayRow
import com.mangotv.app.ui.components.PlusBadge
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.components.metahub
import com.mangotv.app.ui.components.rememberOpaqueImageRequest
import com.mangotv.app.ui.home.shortRuntime
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.MangoMotion
import com.mangotv.app.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.roundToInt

/** What the remote can be on in the column at the left of a title's page, from the top down. */
internal enum class MenuEntry { PLAY, TRAILER, LIST, WATCHED, MORE, LIKE, DISLIKE, CAST }

/** The lines of the menu; Like and Not for me share one. */
internal fun menuEntries(moreLikeThis: Boolean, rating: Boolean, cast: Boolean): List<List<MenuEntry>> = listOfNotNull(
    listOf(MenuEntry.PLAY), listOf(MenuEntry.TRAILER), listOf(MenuEntry.LIST), listOf(MenuEntry.WATCHED),
    listOf(MenuEntry.MORE).takeIf { moreLikeThis }, listOf(MenuEntry.LIKE, MenuEntry.DISLIKE).takeIf { rating }, listOf(MenuEntry.CAST).takeIf { cast }
)

/** With photos or parts the cast is a row to go along; names alone are a line of text. */
internal val List<CastMember>.isRow: Boolean get() = any { it.photoUrl != null || !it.role.isNullOrBlank() }

/** "Movie • 1h 21m • Nov 22, 1995", or "Show • 5 Seasons • 2008". The date is last: a film's is looked up, and nothing moves when it comes. */
internal fun titleFacts(content: Content, date: ReleaseDateState): String {
    val show = content.type == ContentType.TV_SHOW
    val seasons = content.seasons.count { it.seasonNumber > 0 }
    val released = when (date) {
        is ReleaseDateState.Found -> formatReleaseDate(date.releaseDate) ?: content.year?.toString()
        ReleaseDateState.NotFound -> content.year?.toString()
        ReleaseDateState.Idle, ReleaseDateState.Loading -> null
    }
    val long = if (show) seasons.takeIf { it > 0 }?.let { if (it == 1) "1 Season" else "$it Seasons" } else content.runtimeMinutes?.takeIf { it > 0 }?.let(::shortRuntime)
    return listOfNotNull(if (show) "Show" else "Movie", long, released).joinToString("  •  ")
}

internal val TitleNameHeight = 62.dp

/** The title's logo, or its name when it has none. */
@Composable
internal fun TitleName(content: Content) {
    Box(Modifier.fillMaxWidth().height(TitleNameHeight)) {
        FirstPicture(
            sources = remember(content.id, content.logoUrl) { listOf(content.logoUrl, metahub("logo", content.id)) },
            description = content.title,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            opaque = false,
            modifier = Modifier.fillMaxSize().padding(end = 26.dp)
        ) {
            Text(
                text = content.title,
                color = Color.White,
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 23.sp, lineHeight = 27.sp),
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart)
            )
        }
    }
}

/**
 * The column at the left of a title's page: its logo, what there is to know about it, a menu of what can be done with it, and its cast. It stays where it is while
 * the rest scrolls, and moves up a little for the cast when that does not fit on the screen.
 */
@Composable
internal fun TitleMenu(
    content: Content,
    entries: List<List<MenuEntry>>,
    requesters: Map<MenuEntry, FocusRequester>,
    scroll: ScrollState,
    facts: String,
    playLabel: String,
    trailerReady: Boolean,
    inList: Boolean,
    feedback: Feedback?,
    feedbackLocked: Boolean,
    similarReady: Boolean,
    onPress: (MenuEntry) -> Unit,
    onFocus: (MenuEntry) -> Unit,
    onUp: () -> Unit,
    onRight: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf<MenuEntry?>(null) }
    val bottoms = remember { HashMap<MenuEntry, Int>() }
    val margin = with(LocalDensity.current) { 24.dp.roundToPx() }
    LaunchedEffect(focused, scroll.maxValue) {
        val at = focused ?: return@LaunchedEffect
        if (scroll.maxValue == Int.MAX_VALUE) return@LaunchedEffect
        val last = entries.last()
        // (names alone are under the last line of the menu: they come into sight with it)
        val to = if (at in last) scroll.maxValue else ((bottoms[at] ?: 0) + margin - scroll.viewportSize).coerceIn(0, scroll.maxValue)
        scroll.animateScrollTo(to, tween(260))
    }

    /** What the remote's keys do on [entry]; without [sideways] only up and down. */
    fun arrows(entry: MenuEntry, sideways: Boolean = true): Modifier {
        val line = entries.indexOfFirst { entry in it }
        val own = entries[line]
        val column = own.indexOf(entry)
        fun to(target: MenuEntry): () -> Unit = { runCatching { requesters.getValue(target).requestFocus() } }
        fun over(by: Int): (() -> Unit)? = entries.getOrNull(line + by)?.let { to(it[column.coerceAtMost(it.lastIndex)]) }
        if (!sideways) return Modifier.onArrows(up = over(-1) ?: onUp, down = over(1) ?: {})
        return Modifier.onArrows(up = over(-1) ?: onUp, down = over(1) ?: {}, left = own.getOrNull(column - 1)?.let(::to) ?: {}, right = own.getOrNull(column + 1)?.let(::to) ?: onRight)
    }
    fun told(entry: MenuEntry): (Boolean) -> Unit = {
        if (it) {
            focused = entry
            onFocus(entry)
        } else if (focused == entry) focused = null
    }

    Column(modifier.verticalScroll(scroll).padding(top = MangoDimens.NavBarHeight, bottom = 22.dp)) {
        TitleName(content)
        Text(facts, color = Color.White, style = text(12.5f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            content.ageRating?.takeIf { it.isNotBlank() }?.let {
                Text(it, color = Color.White, style = text(10.5f), fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(3.dp)).padding(horizontal = 5.dp))
            }
            content.rating?.takeIf { it > 0 }?.let { rating ->
                Text("⭐ " + String.format(Locale.US, "%.1f", rating), color = Color.White, style = text(12.5f), fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.semantics { contentDescription = String.format(Locale.US, "IMDb rating %.1f", rating) })
            }
            if (content.genres.isNotEmpty()) Text(content.genres.joinToString(", ") { it.name }, color = TextSecondary, style = text(12f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (content.description.isNotBlank()) {
            Text(content.description, color = Color.White, style = text(12.5f, 17f), fontWeight = FontWeight.Medium, maxLines = if (MenuEntry.MORE in entries.flatten()) 4 else 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        }
        var menuTop by remember { mutableIntStateOf(0) }
        Column(Modifier.padding(top = 10.dp).onPlaced { menuTop = it.positionInParent().y.roundToInt() }) {
            for (line in entries) {
                if (MenuEntry.CAST in line) continue
                Row(
                    Modifier.fillMaxWidth().onPlaced { at -> line.forEach { bottoms[it] = menuTop + at.positionInParent().y.roundToInt() + at.size.height } },
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (entry in line) {
                        val focus = requesters.getValue(entry)
                        val keys = arrows(entry)
                        val press = { onPress(entry) }
                        when (entry) {
                            MenuEntry.PLAY -> PlayRow(playLabel, focus, press, keys, told(entry))
                            MenuEntry.TRAILER -> MenuRow(HeroIcons.Trailer, "Trailer", press, modifier = keys, focusRequester = focus, dimmed = !trailerReady, onFocusChanged = told(entry))
                            MenuEntry.LIST -> MenuRow(if (inList) Icons.Filled.Check else Icons.Filled.Add, if (inList) "Remove from My List" else "Add to My List", press, modifier = keys, focusRequester = focus, onFocusChanged = told(entry))
                            MenuEntry.WATCHED -> MenuRow(if (content.watched) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle, if (content.watched) "Remove from Watched" else "Mark as watched", press, modifier = keys, focusRequester = focus, onFocusChanged = told(entry))
                            MenuEntry.MORE -> MenuRow(MoreIcon, "More like this", press, modifier = keys, focusRequester = focus, dimmed = !similarReady, onFocusChanged = told(entry))
                            MenuEntry.LIKE, MenuEntry.DISLIKE -> Box(Modifier.weight(1f)) {
                                val like = entry == MenuEntry.LIKE
                                val on = !feedbackLocked && feedback == if (like) Feedback.LIKE else Feedback.DISLIKE
                                MenuRow(
                                    icon = if (like) (if (on) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp) else if (on) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                                    label = if (like) "Like" else "Not for me", onClick = press, on = on, modifier = keys, focusRequester = focus, onFocusChanged = told(entry)
                                )
                                if (feedbackLocked) PlusBadge(Modifier.align(Alignment.TopEnd).offset(x = (-3).dp, y = (-1).dp), fontSize = 7.sp)
                            }
                            MenuEntry.CAST -> Unit
                        }
                    }
                }
                if (MenuEntry.PLAY in line) Spacer(Modifier.height(3.dp))
            }
        }
        if (content.cast.isRow) Cast(content.cast, requesters.getValue(MenuEntry.CAST), arrows(MenuEntry.CAST, sideways = false), onRight, told(MenuEntry.CAST))
        else if (content.cast.isNotEmpty()) Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) { append("Cast  ") }
                append(content.cast.joinToString(", ") { it.name })
            },
            color = TextSecondary, style = text(12f, 17f), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 11.dp, end = 11.dp, top = 10.dp)
        )
    }
}

@Composable
private fun text(size: Float, line: Float = size * 1.35f) = MaterialTheme.typography.bodyMedium.copy(fontSize = size.sp, lineHeight = line.sp)

/** Two pictures, one behind the other. */
private val MoreIcon = ImageVector.Builder("More", 24.dp, 24.dp, 24f, 24f).apply {
    addPath(
        addPathNodes("M5.6 8.4h12.8a2.6 2.6 0 0 1 2.6 2.6v6.4a2.6 2.6 0 0 1 -2.6 2.6h-12.8a2.6 2.6 0 0 1 -2.6 -2.6v-6.4a2.6 2.6 0 0 1 2.6 -2.6zM6.4 4.4h11.2"),
        stroke = SolidColor(Color.White), strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
    )
}.build()

private val CastWidth = 66.dp
private val PhotoSize = 48.dp

/** The cast's photos in a row that slides along with the remote; part of the next one shows that there are more. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Cast(cast: List<CastMember>, requester: FocusRequester, keys: Modifier, onRight: () -> Unit, onFocus: (Boolean) -> Unit) {
    var spot by rememberSaveable { mutableIntStateOf(0) }
    val row = rememberLazyListState()
    val spec = with(LocalDensity.current) { remember(density) { MangoMotion.edgeSafeBringIntoViewSpec(8.dp.toPx()) } }
    val at = spot.coerceIn(cast.indices)
    Text("Cast", color = Color.White, style = text(13.5f), fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 11.dp, top = 10.dp, bottom = 7.dp))
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        LazyRow(state = row, horizontalArrangement = Arrangement.spacedBy(5.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
            itemsIndexed(cast) { index, member ->
                var focused by remember { mutableStateOf(false) }
                // left and right go along the row; past its end is the part at the right
                val along = Modifier.onArrows(left = if (index == 0) ({}) else null, right = if (index == cast.lastIndex) onRight else null)
                Column(Modifier.width(CastWidth), horizontalAlignment = Alignment.CenterHorizontally) {
                    TvFocusSurface(
                        onClick = {},
                        modifier = along.then(keys).size(PhotoSize).semantics { contentDescription = listOfNotNull(member.name, member.role?.takeIf { it.isNotBlank() }).joinToString(", ") },
                        shape = CircleShape, backgroundColor = Color.White.copy(alpha = 0.12f), borderColor = Color.White, borderWidth = 2.5.dp, focusedScale = 1.05f, focusedElevation = 0f,
                        focusRequester = if (index == at) requester else null, bringIntoViewOnFocus = false,
                        onFocusChanged = {
                            focused = it
                            if (it) spot = index
                            onFocus(it)
                        }
                    ) {
                        if (member.photoUrl != null) AsyncImage(rememberOpaqueImageRequest(member.photoUrl), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        else Icon(Icons.Filled.Person, contentDescription = null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.Center).size(24.dp))
                    }
                    Text(member.name, color = Color.White.copy(alpha = if (focused) 1f else 0.9f), style = text(11f, 13.5f), fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
                    member.role?.takeIf { it.isNotBlank() }?.let { Text(it, color = TextSecondary, style = text(10.5f, 13f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth()) }
                }
            }
        }
    }
}
