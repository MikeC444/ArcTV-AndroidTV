package com.mangotv.app.ui.home.original

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.HomeSection
import com.mangotv.app.data.model.RowStyle
import com.mangotv.app.ui.components.ShimmerBox
import com.mangotv.app.ui.components.StreamingTile
import com.mangotv.app.ui.home.upLeaves
import com.mangotv.app.ui.theme.EdgeSafeBringIntoView
import com.mangotv.app.ui.theme.FocusBorder
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.TextPrimary
import com.mangotv.app.ui.theme.TextSecondary
import kotlin.math.exp

/** The rows in the original layout's order: Continue Watching first, then the streaming tiles (the modern Home has the tiles right under the featured card). */
fun originalOrder(sections: List<HomeSection>): List<HomeSection> = sections.sortedBy { section ->
    when (section.style) {
        RowStyle.CONTINUE_WATCHING -> 0
        RowStyle.STREAMING_SERVICES -> 1
        else -> 2
    }
}

/** The soft light of the picture's own colour under the featured title, fading between titles; none while the picture has no colour to take. */
@Composable
fun OriginalHeroLight(color: Color?, content: @Composable () -> Unit) {
    var last by remember { mutableStateOf(Color.Transparent) }
    LaunchedEffect(color) { color?.let { last = it } }
    val shown by animateColorAsState(last, animationSpec = tween(900), label = "heroWashColor")
    val alpha by animateFloatAsState(if (color != null) 0.3f else 0f, animationSpec = tween(900), label = "heroWashAlpha")
    val screenHeightPx = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    // The hero is drawn first and the rows after it, so a light cast from its lower edge lies behind the rows' pictures and text
    Box(Modifier.drawWithContent {
        drawContent()
        drawHeroWash(shown, alpha, screenHeightPx)
    }) { content() }
}

/** How many tiles are across the screen, whatever its size. */
private const val TILES_ACROSS = 5

/** The streaming services: tiles in Continue Watching's shape, five across, with their names under them. */
@Composable
fun OriginalTilesRow(
    section: HomeSection,
    rowWidth: Dp,
    onItemClick: (Content) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateUpPastRow: (() -> Unit)? = null,
    onFocusChanged: (Boolean) -> Unit = {},
    targetFocusRequester: FocusRequester? = null,
    targetItemIndex: Int = 0,
    onItemFocusChanged: (Int) -> Unit = {},
    listState: LazyListState = rememberLazyListState()
) {
    val gap = MangoDimens.CardSpacing * ORIGINAL_POSTER_SCALE
    val width = ((rowWidth - MangoDimens.ScreenPaddingHorizontal * 2 - gap * (TILES_ACROSS - 1)) / TILES_ACROSS).coerceAtLeast(1.dp)
    val height = width * (MangoDimens.ContinueWatchingHeight / MangoDimens.ContinueWatchingWidth)
    EdgeSafeBringIntoView {
        LazyRow(
            state = listState,
            modifier = modifier.padding(top = 12.dp).onFocusChanged { onFocusChanged(it.hasFocus) }.upLeaves(onNavigateUpPastRow),
            contentPadding = PaddingValues(horizontal = MangoDimens.ScreenPaddingHorizontal),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            itemsIndexed(section.items, key = { _, tile -> tile.id }) { index, tile ->
                var focused by remember { mutableStateOf(false) }
                Column(Modifier.width(width)) {
                    StreamingTile(
                        content = tile,
                        onClick = { onItemClick(tile) },
                        width = width,
                        height = height,
                        corner = 14.dp,
                        borderColor = FocusBorder,
                        borderWidth = 2.dp,
                        modifier = if (index == targetItemIndex && targetFocusRequester != null) Modifier.focusRequester(targetFocusRequester) else Modifier,
                        onFocusChanged = { has ->
                            focused = has
                            if (has) onItemFocusChanged(index)
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = tile.title,
                        color = if (focused) TextPrimary else TextSecondary,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** The posters of the original Home are this much smaller than those of the other pages. */
const val ORIGINAL_POSTER_SCALE = 0.75f

/** The original Home before anything has arrived. */
@Composable
fun OriginalHomeSkeleton(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MangoBackground)
    ) {
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth()
                .height(520.dp),
            shape = RoundedCornerShape(0.dp)
        )
        Spacer(Modifier.height(32.dp))
        repeat(3) {
            Column(modifier = Modifier.padding(bottom = 32.dp)) {
                ShimmerBox(
                    modifier = Modifier
                        .padding(horizontal = MangoDimens.ScreenPaddingHorizontal)
                        .width(180.dp)
                        .height(20.dp)
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.padding(horizontal = MangoDimens.ScreenPaddingHorizontal),
                    horizontalArrangement = Arrangement.spacedBy(MangoDimens.CardSpacing)
                ) {
                    repeat(6) {
                        ShimmerBox(
                            modifier = Modifier
                                .width(MangoDimens.PosterWidth)
                                .height(MangoDimens.PosterHeight)
                        )
                    }
                }
            }
        }
    }
}

/**
 * The hero's colour wash (the web app's `.home__wash`): one wide ellipse of [color] centred a little under the hero's lower edge, strongest in the middle and
 * fading smoothly to nothing at its rim (many eased stops, so there is no visible edge), drawn over the hero's bottom and the first rows' background. The rows
 * are drawn after it.
 */
private fun DrawScope.drawHeroWash(color: Color, alpha: Float, screenHeightPx: Float) {
    if (alpha <= 0.001f || color.alpha == 0f) return
    val top = size.height - screenHeightPx * 0.34f
    val height = screenHeightPx * 0.78f
    val centre = Offset(size.width / 2f, top + height / 2f)
    val radiusX = size.width * 0.8f
    val radiusY = height / 2f
    val stops = Array(9) { i ->
        val t = i / 8f
        t to color.copy(alpha = if (i == 8) 0f else alpha * exp(-3f * t * t))
    }
    scale(scaleX = 1f, scaleY = radiusY / radiusX, pivot = centre) {
        drawCircle(brush = Brush.radialGradient(colorStops = stops, center = centre, radius = radiusX), radius = radiusX, center = centre)
    }
}
