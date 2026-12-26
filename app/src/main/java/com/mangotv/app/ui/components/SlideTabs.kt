package com.mangotv.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangotv.app.ui.theme.MangoMotion
import kotlinx.coroutines.launch

/** One choice out of several: their [names], which one is [chosen], and what choosing another does. */
class Choices(val names: List<String>, val chosen: Int, val onChoose: (Int) -> Unit)

private val TabHeight = 30.dp
private val SlideSpec = tween<Float>(durationMillis = 420, easing = CubicBezierEasing(0.3f, 0.9f, 0.25f, 1f))

/**
 * One choice out of a line of names (the web app's `SlideTabs`): the white pill on the chosen one slides to the next. The one the remote is on has a white ring;
 * OK chooses it. As one rounded bar, or with [separate] as a line of buttons of their own, which scrolls sideways to keep the one with the remote in the middle.
 * [edge] is what is free before the first of them and [endEdge] after the last. [requester] is the chosen one's. Left and right end at the first and the last, or go on to [before] and [after].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SlideTabs(choices: Choices, requester: FocusRequester, modifier: Modifier = Modifier, separate: Boolean = false, edge: Dp = 0.dp, endEdge: Dp = edge, before: FocusRequester? = null, after: FocusRequester? = null) {
    val names = choices.names
    var focused by remember { mutableIntStateOf(-1) }
    // where each is in the line (left and right edge), known once it is laid out
    val places = remember(names) { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val left = remember { Animatable(Float.NaN) }
    val right = remember { Animatable(Float.NaN) }
    val place = places[choices.chosen]
    val slid = remember { mutableIntStateOf(-1) }
    LaunchedEffect(choices.chosen, place) {
        if (place == null) return@LaunchedEffect
        // it slides when another one is chosen, and is simply there at first and when the line itself changes
        val slides = !left.value.isNaN() && (slid.intValue != choices.chosen || left.isRunning)
        slid.intValue = choices.chosen
        if (!slides) {
            left.snapTo(place.first)
            right.snapTo(place.second)
            return@LaunchedEffect
        }
        launch { left.animateTo(place.first, SlideSpec) }
        right.animateTo(place.second, SlideSpec)
    }
    val scroll = rememberScrollState()
    val room = with(LocalDensity.current) { (if (separate) edge else BarPadding).toPx() } // what is left free before the first one
    if (separate) KeepInMiddle(scroll, if (focused >= 0) focused else choices.chosen, places)

    CompositionLocalProvider(LocalBringIntoViewSpec provides MangoMotion.DisabledBringIntoViewSpec) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(if (separate) 7.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                .then(if (separate) Modifier.horizontalScroll(scroll) else Modifier)
                .sidewaysStaysInside(before, after)
                .drawWithContent {
                    val corner = CornerRadius(size.height / 2f)
                    // the bar behind all of them, or a button behind each
                    val rest = Color.White.copy(alpha = 0.11f)
                    val pad = BarPadding.toPx()
                    val up = if (separate) 0f else pad
                    val high = size.height - 2 * up
                    val round = CornerRadius(high / 2f)
                    if (!separate) drawRoundRect(rest, cornerRadius = corner)
                    places.forEach { (i, at) ->
                        if (separate || i == focused) drawRoundRect(if (i == focused) Color.White.copy(alpha = 0.22f) else rest, Offset(at.first, up), Size(at.second - at.first, high), round)
                    }
                    if (left.value.isNaN()) return@drawWithContent drawContent()
                    val pill = Rect(left.value, up, right.value, up + high)
                    drawRoundRect(Color.White, pill.topLeft, pill.size, round)
                    val line = 2.5.dp.toPx()
                    // in a bar the ring is inside the button's own edge: around it, it would lie over the white pill beside it and over the bar's edge
                    if (!separate) places[focused]?.let { (l, r) ->
                        fun ring(color: Color, inset: Float, width: Float) {
                            val at = inset + width / 2
                            drawRoundRect(color, Offset(l + at, up + at), Size(r - l - 2 * at, high - 2 * at), CornerRadius(high / 2 - at), Stroke(width))
                        }
                        ring(Color.White, 0f, line)
                        // a dark line shows it on a white pill
                        if (focused == choices.chosen) ring(Color.Black.copy(alpha = 0.85f), line, 1.8.dp.toPx())
                    }
                    if (separate) places[focused]?.let { (l, r) ->
                        val gap = 1.5.dp.toPx()
                        val out = gap + line / 2
                        // a dark line keeps the ring apart from a white pill under it
                        if (focused == choices.chosen) drawRoundRect(Color.Black.copy(alpha = 0.75f), Offset(l - gap / 2, up - gap / 2), Size(r - l + gap, high + gap), CornerRadius((high + gap) / 2), Stroke(gap * 1.2f))
                        drawRoundRect(Color.White, Offset(l - out, up - out), Size(r - l + 2 * out, high + 2 * out), CornerRadius(high / 2 + out), Stroke(line))
                    }
                    // white names outside the pill, and the same names in black inside it
                    val path = Path().apply { addRoundRect(RoundRect(pill, round)) }
                    clipPath(path, ClipOp.Difference) { this@drawWithContent.drawContent() }
                    clipPath(path) {
                        drawContext.canvas.saveLayer(pill, BlackInk)
                        this@drawWithContent.drawContent()
                        drawContext.canvas.restore()
                    }
                }
                .padding(start = if (separate) edge else BarPadding, end = if (separate) endEdge else BarPadding, top = if (separate) 0.dp else BarPadding, bottom = if (separate) 0.dp else BarPadding)
        ) {
            names.forEachIndexed { index, name ->
                TvFocusSurface(
                    onClick = { choices.onChoose(index) },
                    modifier = Modifier
                        .semantics { selected = index == choices.chosen }
                        .onPlaced { at ->
                            val x = at.positionInParent().x + room
                            val edges = x to x + at.size.width
                            if (places[index] != edges) places[index] = edges
                        }
                        .height(TabHeight),
                    shape = RoundedCornerShape(50),
                    borderWidth = 0.dp,
                    focusedScale = 1f,
                    focusedElevation = 0f,
                    focusRequester = if (index == choices.chosen) requester else null,
                    onFocusChanged = { has -> if (has) focused = index else if (focused == index) focused = -1 },
                    bringIntoViewOnFocus = false
                ) {
                    Text(
                        text = name,
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 15.dp)
                    )
                }
            }
        }
    }
}

private val BarPadding = 4.dp
private val BlackInk = Paint().apply { colorFilter = ColorFilter.tint(Color.Black) }

@Composable
private fun KeepInMiddle(scroll: ScrollState, index: Int, places: Map<Int, Pair<Float, Float>>) {
    val at = places[index]
    val first = remember { mutableIntStateOf(1) }
    LaunchedEffect(index, at, scroll.maxValue) {
        if (at == null || scroll.maxValue == Int.MAX_VALUE) return@LaunchedEffect
        val to = ((at.first + at.second) / 2 - scroll.viewportSize / 2f).toInt().coerceIn(0, scroll.maxValue)
        if (first.intValue == 1) scroll.scrollTo(to) else scroll.animateScrollTo(to, tween(300))
        first.intValue = 0
    }
}
