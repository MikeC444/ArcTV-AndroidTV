package com.mangotv.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.recommend.Feedback
import com.mangotv.app.ui.home.PanelDetails
import com.mangotv.app.ui.home.panelFacts
import com.mangotv.app.ui.home.rememberPanelDetails
import com.mangotv.app.ui.theme.ErrorCoral
import java.util.Locale
import kotlin.math.roundToInt

private val MenuWidth = 272.dp
// (all of it, with every entry there can be, is just as high as the screen allows)
private val RowHeight = 33.dp
private val PictureHeight = 138.dp
private val MenuColor = Color(0xFF17171C)
private val MenuShape = RoundedCornerShape(16.dp)
private val Dimmed = Color(0xFF040406).copy(alpha = 0.62f)

/** From the poster to the menu, and the least there is between the menu and the edge of the screen. */
private val Gap = 14.dp
private val Edge = 14.dp

/** Where the menu's left and top edge come: beside the poster, at its right, or at its left when there is no room there; halfway its height, and all of it on the screen. */
internal fun menuPosition(poster: Rect?, menu: Size, screen: Size, gap: Float, edge: Float): Offset {
    fun within(value: Float, size: Float, whole: Float) = value.coerceAtMost(whole - edge - size).coerceAtLeast(edge)
    if (poster == null) return Offset((screen.width - menu.width) / 2, within((screen.height - menu.height) / 2, menu.height, screen.height))
    val right = poster.right + gap
    val left = poster.left - gap - menu.width
    val fits = right + menu.width <= screen.width - edge
    val atLeft = !fits && (left >= edge || poster.left > screen.width - poster.right)
    return Offset(within(if (atLeft) left else right, menu.width, screen.width), within(poster.center.y - menu.height / 2, menu.height, screen.height))
}

/** The menu's line of facts: Show or Movie, year, seasons or length, and rating. */
internal fun menuFacts(content: Content, details: PanelDetails?): String {
    val genre = content.genres.firstOrNull()?.name ?: details?.genre
    val age = content.ageRating ?: details?.ageRating
    val rating = (content.rating ?: details?.rating)?.takeIf { it > 0 }?.let { String.format(Locale.US, "⭐ %.1f", it) }
    return (panelFacts(content, details).filter { it != genre && it != age } + listOfNotNull(rating)).joinToString("  •  ")
}

/**
 * What holding OK on a poster (or the remote's Menu button) opens in the modern layout: a small menu beside the poster, with the title's picture at its top. The
 * poster stays lit and the rest of the page goes dark. [armed]: the button that opened it has been let go of, so the menu has the remote.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PosterMenu(
    content: Content,
    actions: CardActions,
    firstFocusRequester: FocusRequester,
    place: CardPlace?,
    armed: Boolean,
    modifier: Modifier = Modifier
) = with(actions) {
    val details by rememberPanelDetails(content, enabled = true) // a card often says no more than the name
    // The poster can still be moving when the menu opens (an open one of Home's closes), and an entry can take it off the page (a title taken out of My List): its
    // light then goes out, and the menu stays where it is.
    var lit by remember(content.id) { mutableStateOf(place?.bounds()) }
    var beside by remember(content.id) { mutableStateOf(lit) }
    LaunchedEffect(content.id, armed, isInMyList, isWatched, feedback) {
        repeat(45) {
            withFrameNanos { }
            lit = place?.bounds()
            lit?.let { beside = it }
        }
    }
    val opening = remember(content.id) { Animatable(0f) }
    LaunchedEffect(content.id) { opening.animateTo(1f, tween(180, easing = FastOutSlowInEasing)) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val poster = lit
                if (poster == null || place == null) return@drawBehind drawRect(Dimmed, alpha = opening.value)
                val corner = place.corner.toPx()
                val shape = if (armed && place.restWidth != null) poster.copy(right = minOf(poster.right, poster.left + place.restWidth.toPx())) else poster
                clipPath(Path().apply { addRoundRect(RoundRect(shape, CornerRadius(corner))) }, ClipOp.Difference) { drawRect(Dimmed, alpha = opening.value) }
                // (until then the poster has the remote, and a white outline of its own)
                val line = 3.dp.toPx()
                if (armed) drawRoundRect(Color.White, shape.topLeft - Offset(line / 2, line / 2), Size(shape.width + line, shape.height + line), CornerRadius(corner + line / 2), Stroke(line))
            }
            // The remote stays inside the menu: up from Play (or any edge) stops there.
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup()
    ) {
        Column(
            Modifier
                .layout { measurable, constraints ->
                    val edge = Edge.roundToPx()
                    val child = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxHeight = constraints.maxHeight - 2 * edge))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        val poster = beside?.let { at -> place?.restWidth?.let { at.copy(right = minOf(at.right, at.left + it.toPx())) } ?: at }
                        val to = menuPosition(poster, Size(child.width.toFloat(), child.height.toFloat()), Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()), Gap.toPx(), edge.toFloat())
                        child.placeWithLayer(to.x.roundToInt(), to.y.roundToInt()) {
                            val t = opening.value
                            alpha = t
                            scaleX = 0.94f + 0.06f * t
                            scaleY = scaleX
                            transformOrigin = TransformOrigin(if (poster != null && to.x < poster.left) 1f else 0f, 0.5f) // it grows out of the poster
                        }
                    }
                }
                .width(MenuWidth)
                .clip(MenuShape)
                .background(MenuColor)
                .verticalScroll(rememberScrollState())
        ) {
            MenuPicture(content, details)
            Text(
                text = menuFacts(content, details),
                color = Color.White.copy(alpha = 0.82f),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 5.dp, bottom = 9.dp)
            )
            Column(Modifier.padding(start = 9.dp, end = 9.dp, bottom = 9.dp)) {
                PlayRow(content.watchProgress?.let { "Resume from ${formatElapsed(it.positionMs)}" } ?: "Play", firstFocusRequester, onPlay)
                Spacer(Modifier.height(5.dp))
                MenuRow(if (isInMyList) Icons.Filled.Check else Icons.Filled.Add, if (isInMyList) "In My List" else "Add to My List", onToggleMyList, on = isInMyList)
                MenuRow(if (isWatched) Icons.Filled.Check else Icons.Outlined.CheckCircle, if (isWatched) "Watched" else "Mark as watched", onToggleWatched, on = isWatched)
                if (plusActive || plusLocked) {
                    val liked = feedback == Feedback.LIKE
                    val disliked = feedback == Feedback.DISLIKE
                    MenuRow(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, "Like", onLike, on = liked, plus = plusLocked)
                    MenuRow(if (disliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, "Not for me", onDislike, on = disliked, plus = plusLocked)
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 4.dp).height(1.dp).background(Color.White.copy(alpha = 0.12f)))
                MenuRow(Icons.Filled.Info, "View details", onViewDetails)
                if (onRemoveFromContinueWatching != null) MenuRow(Icons.Filled.Delete, "Remove from Continue Watching", onRemoveFromContinueWatching, ink = ErrorCoral)
                if (onChooseSource != null) MenuRow(Icons.Filled.List, "Choose source", onChooseSource)
                if (plusActive && content.pickedForYou) MenuRow(Icons.Filled.VisibilityOff, "Remove from Picked for you", onRemoveFromPicked)
            }
        }
    }
}

/** The title's landscape picture, fading out at the bottom, with its logo (or name). There is always a picture: without a landscape one the poster is cropped into its place. */
@Composable
private fun MenuPicture(content: Content, details: PanelDetails?) {
    Box(Modifier.fillMaxWidth().height(PictureHeight)) {
        FirstPicture(
            sources = listOf(content.backdropUrl.takeIf { it != content.posterUrl }, metahub("background", content.id), details?.backdropUrl, content.posterUrl),
            description = null,
            contentScale = ContentScale.Crop,
            alignment = BiasAlignment(0f, -0.5f),
            opaque = true,
            modifier = Modifier.fillMaxSize()
        )
        Box(Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.verticalGradient(0.42f to MenuColor.copy(alpha = 0f), 0.8f to MenuColor.copy(alpha = 0.6f), 1f to MenuColor))
        })
        FirstPicture(
            sources = listOf(content.logoUrl, metahub("logo", content.id), details?.logoUrl),
            description = content.title,
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomStart,
            opaque = false,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 6.dp).size(width = 164.dp, height = 56.dp)
        ) {
            Text(
                text = content.title,
                color = Color.White,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 22.sp, shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 2f), 8f)),
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }
    }
}

/** Play, or Resume: the white one. */
@Composable
internal fun PlayRow(label: String, focusRequester: FocusRequester, onClick: () -> Unit, modifier: Modifier = Modifier, onFocusChanged: (Boolean) -> Unit = {}) {
    var focused by remember { mutableStateOf(false) }
    TvFocusSurface(
        onClick = onClick,
        modifier = modifier.padding(3.dp).focusRing(corner = 9.dp) { if (focused) 1f else 0f }.fillMaxWidth().height(RowHeight),
        shape = RoundedCornerShape(9.dp),
        backgroundColor = Color.White,
        borderWidth = 0.dp,
        focusedScale = 1f,
        focusedElevation = 0f,
        focusRequester = focusRequester,
        onFocusChanged = { focused = it; onFocusChanged(it) },
        bringIntoViewOnFocus = false
    ) { RowContent(HeroIcons.Play, label, Color.Black, FontWeight.Bold, start = 8) }
}

/** [dimmed] looks switched off, but the remote can still land on it, and pressing it says why. */
@Composable
internal fun MenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    on: Boolean = false,
    plus: Boolean = false,
    ink: Color = Color.White,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    dimmed: Boolean = false,
    onFocusChanged: (Boolean) -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    TvFocusSurface(
        onClick = onClick,
        modifier = modifier.padding(vertical = 1.dp).fillMaxWidth().height(RowHeight),
        shape = RoundedCornerShape(9.dp),
        backgroundColor = Color.White.copy(alpha = if (focused) 0.18f else if (on) 0.1f else 0f),
        borderColor = Color.White,
        borderWidth = 2.5.dp,
        focusedScale = 1f,
        focusedElevation = 0f,
        focusRequester = focusRequester,
        onFocusChanged = { focused = it; onFocusChanged(it) }
    ) { RowContent(icon, label, if (dimmed) ink.copy(alpha = 0.45f) else ink, if (on || focused) FontWeight.Bold else FontWeight.SemiBold, plus) }
}

@Composable
private fun RowContent(icon: ImageVector, label: String, ink: Color, weight: FontWeight, plus: Boolean = false, start: Int = 11) {
    Row(Modifier.fillMaxWidth().fillMaxHeight().padding(start = start.dp, end = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        Text(label, color = ink, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp), fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (plus) PlusBadge()
    }
}
