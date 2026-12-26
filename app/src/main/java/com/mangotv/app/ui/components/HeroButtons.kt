package com.mangotv.app.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangotv.app.ui.theme.MangoBackground
import kotlin.math.roundToInt

/** The icons of the featured card's buttons: rounded, with the same line for all of them (the web app's `HeroIcons.tsx`). */
object HeroIcons {
    private fun icon(name: String, line: String? = null, fill: String? = null) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        val ink = SolidColor(Color.White)
        fill?.let { addPath(addPathNodes(it), fill = ink) }
        line?.let { addPath(addPathNodes(it), stroke = ink, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }
    }.build()

    val Play = icon("Play", fill = "M7 4.6v14.8c0 1 1.1 1.6 2 1.1l12-7.4c.8-.5.8-1.7 0-2.2L9 3.5c-.9-.5-2 .1-2 1.1z")
    val Info = icon("Info", line = "M2.8 12a9.2 9.2 0 1 0 18.4 0a9.2 9.2 0 1 0 -18.4 0M12 11v5.4M12 7.6v.01")
    val Trailer = icon(
        "Trailer",
        line = "M6.4 4.6h11.2a3.6 3.6 0 0 1 3.6 3.6v7.6a3.6 3.6 0 0 1 -3.6 3.6h-11.2a3.6 3.6 0 0 1 -3.6 -3.6v-7.6a3.6 3.6 0 0 1 3.6 -3.6zM10.2 9.2v5.6l4.8-2.8z",
        fill = "M10.2 9.2v5.6l4.8-2.8z"
    )
    val Add = icon("Add", line = "M12 5v14M5 12h14")
    val Added = icon("Added", line = "M5 12.6l4.6 4.6L19 7.4")
}

/** How wide a round button is when it is open, in its own heights: the same for all of them, so what one gives up the next takes. */
private const val OPEN_WIDTH = 2.8f
private val ButtonHeight = 40.dp
private val Glass = Color(0x991C1C22)
private val OpenSpec = tween<Float>(durationMillis = 280, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f))
private val RingSpec = tween<Float>(durationMillis = 140)

/** Where the remote is: a white ring around a white button, with a dark line between the two so it stands out on any picture. */
internal fun Modifier.focusRing(corner: Dp? = null, shown: () -> Float) = drawBehind {
    val alpha = shown()
    if (alpha <= 0.01f) return@drawBehind
    fun ring(out: Dp, width: Dp, color: Color) {
        val o = out.toPx() - width.toPx() / 2f
        drawRoundRect(color, Offset(-o, -o), Size(size.width + 2 * o, size.height + 2 * o), CornerRadius((corner?.toPx() ?: (size.height / 2f)) + o), Stroke(width.toPx()), alpha = alpha)
    }
    ring(2.5.dp, 3.dp, MangoBackground)
    ring(5.dp, 2.5.dp, Color.White)
}

/** The white Play button of the featured card (and, with another [label] and [icon], the one button of a page that has nothing to show). */
@Composable
fun HeroPlayButton(onClick: () -> Unit, modifier: Modifier = Modifier, focusRequester: FocusRequester? = null, focusUp: FocusRequester? = null, label: String = "Play", icon: ImageVector = HeroIcons.Play) {
    var focused by remember { mutableStateOf(false) }
    val ring by animateFloatAsState(if (focused) 1f else 0f, RingSpec, label = "heroPlayRing")
    TvFocusSurface(
        onClick = onClick,
        modifier = modifier.focusRing { ring }.height(ButtonHeight),
        shape = RoundedCornerShape(50),
        backgroundColor = Color.White,
        borderWidth = 0.dp,
        focusedScale = 1f,
        focusedElevation = 0f,
        focusRequester = focusRequester,
        focusUp = focusUp,
        bringIntoViewOnFocus = false, // the card is always fully in view while the remote is on it (Home sees to that)
        onFocusChanged = { focused = it }
    ) {
        Row(Modifier.fillMaxHeight().padding(start = 19.dp, end = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = Color.Black, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(7.dp))
            Text(label, color = Color.Black, style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp), fontWeight = FontWeight.ExtraBold)
        }
    }
}

/**
 * A round button of the featured card: only its icon at rest; the one the remote is on turns white and opens to show its name.
 * [name] is what a screen reader says when it is more than the [label] (the My List button says whether it adds or removes). [dimmed] looks switched off, but
 * the remote can still land on it, so nothing is skipped over without a reason.
 */
@Composable
fun HeroRoundButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    name: String? = null,
    dimmed: Boolean = false,
    focusUp: FocusRequester? = null
) {
    var focused by remember { mutableStateOf(false) }
    val open = animateFloatAsState(if (focused) 1f else 0f, OpenSpec, label = "heroRoundOpen")
    val lit = animateFloatAsState(if (focused) 1f else 0f, RingSpec, label = "heroRoundLit")
    val ink = (if (focused) Color.Black else Color.White).copy(alpha = if (dimmed) 0.45f else 1f)
    TvFocusSurface(
        onClick = onClick,
        modifier = modifier
            .focusRing { lit.value }
            // the width is only read while laying out, so nothing is recomposed on the way
            .layout { measurable, constraints ->
                val height = ButtonHeight.roundToPx()
                val width = (height * (1f + (OPEN_WIDTH - 1f) * open.value)).roundToInt()
                val child = measurable.measure(constraints.copy(minWidth = width, maxWidth = width, minHeight = height, maxHeight = height))
                layout(width, height) { child.place(0, 0) }
            },
        shape = RoundedCornerShape(50),
        borderWidth = 0.dp,
        focusedScale = 1f,
        focusedElevation = 0f,
        focusUp = focusUp,
        bringIntoViewOnFocus = false,
        onFocusChanged = { focused = it }
    ) {
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(lerp(Glass, Color.White.copy(alpha = if (dimmed) 0.7f else 1f), lit.value))
                val line = 1.dp.toPx()
                drawRoundRect(Color.White, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius(size.height / 2), Stroke(line), alpha = 0.2f * (1f - lit.value))
            },
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = name, tint = ink, modifier = Modifier.size(19.dp))
                Text(
                    text = label,
                    color = ink,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .graphicsLayer {
                            alpha = open.value * open.value
                            clip = true
                        }
                        .layout { measurable, constraints ->
                            val child = measurable.measure(constraints.copy(minWidth = 0, maxWidth = (ButtonHeight * OPEN_WIDTH).roundToPx()))
                            val gap = 7.dp.roundToPx()
                            layout(((child.width + gap) * open.value).roundToInt(), child.height) { child.place(gap, 0) }
                        }
                )
            }
        }
    }
}
