package com.mangotv.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.ui.detail.smallBackdrop
import com.mangotv.app.ui.home.PanelDetails
import com.mangotv.app.ui.home.rememberPanelDetails
import com.mangotv.app.ui.theme.WatchedGreen
import java.util.Locale
import kotlinx.coroutines.delay

internal val WideTileCorner = 9.dp
private val Night = Color(0xFF15151A)
private val FactsHeight = 17.dp

/** How long the remote rests on one before its line of facts shows, and before what is not known of it is looked up. */
private const val FACTS_MS = 90L
private const val LOOKUP_MS = 260L

/** "Movie • 1995 • ★ 8.3", leaving out what is not known. */
internal fun wideTileFacts(content: Content, details: PanelDetails?): String = listOfNotNull(
    if (content.type == ContentType.TV_SHOW) "TV Show" else "Movie",
    (content.year ?: details?.year)?.toString(),
    (content.rating ?: details?.rating)?.takeIf { it > 0 }?.let { String.format(Locale.US, "★ %.1f", it) }
).joinToString("  •  ")

/**
 * A landscape picture with its title's logo (the web app's `WideTile`): "More like this" on a title's page, and Search. The one the remote is on has the white edge, grows a
 * little and shows a line of facts under its logo. Holding OK opens its menu. The place it is put in says how large it is. A [lit] one is pointed at from somewhere
 * else (its name in Search's list): it shows the same, with a thinner edge and without growing.
 */
@Composable
fun WideTile(content: Content, onClick: () -> Unit, modifier: Modifier = Modifier, lit: Boolean = false, onFocusChanged: (Boolean) -> Unit = {}) {
    val menu = LocalCardActionsMenu.current
    val place = remember { CardPlace(WideTileCorner) }
    var focused by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    var rested by remember { mutableStateOf(false) }
    LaunchedEffect(focused || lit) {
        if (!focused && !lit) {
            open = false
            return@LaunchedEffect
        }
        delay(FACTS_MS)
        open = true
        delay(LOOKUP_MS - FACTS_MS)
        rested = true
    }
    val details by rememberPanelDetails(content, enabled = rested)
    val facts = animateFloatAsState(if (open) 1f else 0f, tween(200), label = "wideTileFacts")
    // (an addon without a landscape picture sends the poster in its place: anything wide is better than that)
    var posterOnly by remember(content.id) { mutableStateOf(false) }
    TvFocusSurface(
        onClick = onClick,
        onLongClick = { menu.open(content, place) },
        onLongClickKeyReleased = { menu.armFocus(it) },
        modifier = modifier.cardPlace(place).semantics { contentDescription = content.title + if (content.watched) ", watched" else "" },
        shape = RoundedCornerShape(WideTileCorner),
        backgroundColor = Night,
        borderColor = Color.White,
        borderWidth = 2.5.dp,
        focusedScale = 1.03f,
        focusedElevation = 0f,
        bringIntoViewOnFocus = false,
        onFocusChanged = {
            focused = it
            onFocusChanged(it)
        }
    ) {
        FirstPicture(
            sources = remember(content) { listOf(smallBackdrop(content.backdropUrl.takeIf { it != content.posterUrl }), metahub("background", content.id)) },
            description = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alignment = BiasAlignment(0f, -0.5f),
            opaque = true
        ) {
            if (content.posterUrl != null) {
                SideEffect { posterOnly = true }
                FirstPicture(remember(content) { listOf(content.posterUrl) }, null, Modifier.fillMaxSize(), ContentScale.Crop, BiasAlignment(0f, -0.5f), opaque = true) { SideEffect { posterOnly = false } }
            }
        }
        Box(Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.radialGradient(listOf(Color(0xC708080A), Color(0x0008080A)), center = Offset(0f, size.height), radius = size.width * 0.62f))
            drawRect(Brush.verticalGradient(0.55f to Color(0x0008080A), 1f to Color(0x9908080A)))
        })
        if (!posterOnly) FirstPicture(
            sources = remember(content, details?.logoUrl) { listOf(content.logoUrl, metahub("logo", content.id), details?.logoUrl) },
            description = null,
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomStart,
            opaque = false,
            modifier = Modifier.align(Alignment.BottomStart).graphicsLayer { translationY = -FactsHeight.toPx() * facts.value }.padding(start = 11.dp, bottom = 9.dp).size(width = 104.dp, height = 36.dp)
        ) {
            Text(
                text = content.title,
                color = Color.White,
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp, lineHeight = 16.5.sp, shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 2f), 6f)),
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).graphicsLayer { translationY = -FactsHeight.toPx() * facts.value }.fillMaxWidth(0.88f).padding(start = 11.dp, bottom = 9.dp)
            )
        }
        if (open) Text(
            text = wideTileFacts(content, details),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp, lineHeight = 14.sp, shadow = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 1f), 4f)),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.align(Alignment.BottomStart).graphicsLayer { alpha = facts.value }.padding(start = 11.dp, bottom = 7.dp).height(14.dp)
        )
        if (lit && !focused) Box(Modifier.fillMaxSize().border(1.5.dp, Color.White.copy(alpha = 0.75f), RoundedCornerShape(WideTileCorner)))
        if (content.watched) {
            Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(20.dp).background(WatchedGreen, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(13.dp))
            }
        }
    }
}
