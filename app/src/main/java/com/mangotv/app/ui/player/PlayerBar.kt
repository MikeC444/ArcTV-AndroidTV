package com.mangotv.app.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.Episode
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.components.focusRing
import com.mangotv.app.ui.detail.onArrows
import com.mangotv.app.ui.theme.MangoDimens
import kotlin.math.roundToInt

/** Where playback is. Only the timeline and its times read it, so a tick redraws just those. */
@Stable
internal class BarTimes {
    var position by mutableLongStateOf(0L)
    var length by mutableLongStateOf(0L)
    var buffered by mutableLongStateOf(0L)
    val played: Float get() = if (length > 0) (position.toFloat() / length).coerceIn(0f, 1f) else 0f
    val ready: Float get() = if (length > 0) (buffered.toFloat() / length).coerceIn(0f, 1f) else 0f
}

/** The things in the bar the remote can be on. */
internal enum class BarSpot { TIMELINE, BACK, PLAY, FORWARD, NEXT, EPISODES, SUBTITLES, AUDIO, SETTINGS }

/** How far the bar (with what is free under it) comes up from the bottom of the screen: what is over the picture stays above this. */
internal val BarTop = 122.dp
private val BarBottom = 26.dp
private val ButtonSize = 38.dp
internal val PlayerGlass = Color(0xDB1A1A20)
internal val GlassLine = Color.White.copy(alpha = 0.13f)
private val Ink = Color(0xFF08080A)

/** The button a menu belongs to. */
internal val PlayerOverlay.barSpot: BarSpot get() = when (this) {
    PlayerOverlay.EPISODES -> BarSpot.EPISODES
    PlayerOverlay.SUBTITLES -> BarSpot.SUBTITLES
    PlayerOverlay.AUDIO -> BarSpot.AUDIO
    else -> BarSpot.SETTINGS
}

/** The Next episode button and the "Up next" card, moved from where the original controls have them to over the bar. */
internal val AboveBar = Modifier.padding(end = 16.dp, bottom = 14.dp)
internal val CardAboveBar = Modifier.padding(end = 16.dp, bottom = 76.dp)

@Composable
internal fun barText(size: Float, line: Float = size * 1.3f): TextStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = size.sp, lineHeight = line.sp)

/**
 * The built-in player's controls in the modern layout (VLC's player keeps its own in both layouts): what is playing at the top left, and one floating bar with the timeline over its buttons. The
 * picture stays bright. The bar's left end, where the web app has the volume, says what the button the remote is on does.
 *
 * With the remote: left and right move along the buttons; up goes to the timeline, where left and right move through the video (hold to go on) and OK is Play or
 * Pause. While a menu is [opened] the remote is in that, and its button is white.
 */
@Composable
internal fun PlayerBar(
    content: Content,
    episode: Episode?,
    playing: Boolean,
    times: BarTimes,
    showRemaining: Boolean,
    /** The buttons at the right end. */
    extras: List<BarSpot>,
    /** The button whose menu is open. */
    opened: BarSpot?,
    menuOpen: Boolean,
    focus: Map<BarSpot, FocusRequester>,
    onPress: (BarSpot) -> Unit,
    onSeek: (Long) -> Unit,
    onFocused: (BarSpot) -> Unit,
    /** What is above the bar (the Next episode button), when there is something. */
    above: FocusRequester? = null
) {
    var on by remember { mutableStateOf<BarSpot?>(null) }
    val order = listOf(BarSpot.BACK, BarSpot.PLAY, BarSpot.FORWARD) + extras
    /** Down from the timeline is the button the remote came from. */
    var last by remember { mutableStateOf(BarSpot.PLAY) }
    fun to(spot: BarSpot?) {
        if (spot != null) runCatching { focus.getValue(spot).requestFocus() }
    }
    fun focused(spot: BarSpot, has: Boolean) {
        if (has) {
            on = spot
            if (spot != BarSpot.TIMELINE) last = spot
            onFocused(spot)
        } else if (on == spot) on = null
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.2f to Color.Transparent))
            drawRect(Brush.verticalGradient(0.72f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.5f)))
        })
        PlayingTitle(content, episode, Modifier.align(Alignment.TopStart).padding(start = MangoDimens.ScreenPaddingHorizontal, top = 30.dp))
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(start = MangoDimens.ScreenPaddingHorizontal, end = MangoDimens.ScreenPaddingHorizontal, bottom = BarBottom)
                .fillMaxWidth()
                .background(PlayerGlass, RoundedCornerShape(20.dp))
                .border(1.dp, GlassLine, RoundedCornerShape(20.dp))
                .padding(start = 18.dp, end = 18.dp, top = 9.dp, bottom = 9.dp)
                .focusProperties { canFocus = !menuOpen }
        ) {
            Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                BarTime { formatTimestamp(times.position) }
                Timeline(
                    times = times,
                    focused = on == BarSpot.TIMELINE,
                    canFocus = !menuOpen,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focus.getValue(BarSpot.TIMELINE))
                        .onFocusChanged { focused(BarSpot.TIMELINE, it.isFocused) }
                        .onPreviewKeyEvent { event ->
                            val ok = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                            if (ok && event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) onPress(BarSpot.PLAY)
                            ok
                        }
                        .onArrows(up = { above?.let { runCatching { it.requestFocus() } } }, down = { to(last.takeIf { it in order } ?: BarSpot.PLAY) }, left = { onSeek(-SEEK_STEP_MS) }, right = { onSeek(SEEK_STEP_MS) })
                )
                BarTime { formatRightTime(times.position, times.length, showRemaining) }
            }
            Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(46.dp)) {
                @Composable
                fun button(spot: BarSpot) {
                    val index = order.indexOf(spot)
                    BarButton(
                        spot = spot,
                        playing = playing,
                        opened = opened == spot,
                        canFocus = !menuOpen,
                        requester = focus.getValue(spot),
                        onClick = { onPress(spot) },
                        onFocusChanged = { focused(spot, it) },
                        modifier = Modifier.onArrows(up = { to(BarSpot.TIMELINE) }, down = {}, left = { to(order.getOrNull(index - 1)) }, right = { to(order.getOrNull(index + 1)) })
                    )
                }
                val says = when (val spot = opened ?: on) {
                    null -> ""
                    BarSpot.TIMELINE -> "Left or right to move, hold to keep going"
                    else -> spot.label(playing)
                }
                Text(says, color = Color.White.copy(alpha = 0.8f), style = barText(13f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.CenterStart).widthIn(max = 280.dp))
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    button(BarSpot.BACK)
                    button(BarSpot.PLAY)
                    button(BarSpot.FORWARD)
                }
                Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) { extras.forEach { button(it) } }
            }
        }
    }
}

private fun BarSpot.label(playing: Boolean) = when (this) {
    BarSpot.TIMELINE -> "Timeline"
    BarSpot.BACK -> "Back 10 seconds"
    BarSpot.PLAY -> if (playing) "Pause" else "Play"
    BarSpot.FORWARD -> "Forward 10 seconds"
    BarSpot.NEXT -> "Next episode"
    BarSpot.EPISODES -> "Episodes"
    BarSpot.SUBTITLES -> "Subtitles"
    BarSpot.AUDIO -> "Audio"
    BarSpot.SETTINGS -> "Settings"
}

private fun BarSpot.icon(playing: Boolean): ImageVector = when (this) {
    BarSpot.BACK -> Icons.Filled.Replay10
    BarSpot.FORWARD -> Icons.Filled.Forward10
    BarSpot.NEXT -> Icons.Filled.SkipNext
    BarSpot.EPISODES -> Icons.Filled.VideoLibrary
    BarSpot.SUBTITLES -> Icons.Filled.Subtitles
    BarSpot.AUDIO -> Icons.Filled.GraphicEq
    BarSpot.SETTINGS -> Icons.Filled.Settings
    else -> if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow
}

/** "S1 E2 • name" under a show's title; the year, rating and length of a film under its own. */
@Composable
private fun PlayingTitle(content: Content, episode: Episode?, modifier: Modifier) {
    val shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 1f), 7f)
    val about = if (episode != null) "S${episode.seasonNumber} E${episode.episodeNumber} \u2022 ${episode.title}"
    else listOfNotNull(content.year?.toString(), content.ageRating, content.runtimeMinutes?.let { if (it >= 60) "${it / 60}h ${it % 60}m" else "${it}m" }).joinToString(" \u2022 ")
    Column(modifier.widthIn(max = 620.dp)) {
        Text(content.title, color = Color.White, style = barText(20f).copy(shadow = shadow), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (about.isNotEmpty()) Text(about, color = Color.White.copy(alpha = 0.9f), style = barText(14f).copy(shadow = shadow), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
    }
}

@Composable
private fun BarTime(time: () -> String) = Text(time(), color = Color.White.copy(alpha = 0.85f), style = barText(12.5f).copy(fontFeatureSettings = "tnum"), maxLines = 1)

@Composable
private fun Timeline(times: BarTimes, focused: Boolean, canFocus: Boolean, modifier: Modifier) {
    val grown by animateFloatAsState(if (focused) 1f else 0f, tween(140), label = "timeline")
    Box(
        modifier
            .height(24.dp)
            .focusProperties { this.canFocus = canFocus }
            .focusable()
            .semantics { contentDescription = "Timeline" }
            .drawBehind {
                val high = (4.dp + 2.dp * grown).toPx()
                fun DrawScope.part(to: Float, color: Color) {
                    if (to > 0f) drawRoundRect(color, Offset(0f, (size.height - high) / 2), Size((size.width * to).coerceAtLeast(high), high), CornerRadius(high / 2))
                }
                part(1f, Color.White.copy(alpha = 0.24f))
                part(times.ready, Color.White.copy(alpha = 0.26f))
                part(times.played, Color.White)
                val x = (size.width * times.played).coerceIn(high / 2, size.width - high / 2)
                if (grown > 0f) drawCircle(Color.White.copy(alpha = 0.3f * grown), 11.dp.toPx() * grown, Offset(x, size.height / 2))
                drawCircle(Color.White, (5.dp + 2.dp * grown).toPx(), Offset(x, size.height / 2))
            }
    ) {
        if (focused) Text(
            formatTimestamp(times.position),
            color = Ink, style = barText(13f, 16f).copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier
                .layout { measurable, constraints ->
                    val it = measurable.measure(constraints.copy(minWidth = 0))
                    val wide = constraints.maxWidth
                    layout(wide, it.height) { it.place((wide * times.played - it.width / 2f).roundToInt().coerceIn(0, (wide - it.width).coerceAtLeast(0)), -it.height - 1.dp.roundToPx()) }
                }
                .background(Color.White, RoundedCornerShape(50))
                .padding(horizontal = 9.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun BarButton(spot: BarSpot, playing: Boolean, opened: Boolean, canFocus: Boolean, requester: FocusRequester, onClick: () -> Unit, onFocusChanged: (Boolean) -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val play = spot == BarSpot.PLAY
    val white = play || opened
    TvFocusSurface(
        onClick = onClick,
        modifier = modifier
            .focusRing { if (focused) 1f else 0f }
            .size(if (play) 44.dp else ButtonSize)
            .focusProperties { this.canFocus = canFocus }
            .semantics { contentDescription = spot.label(playing) },
        shape = CircleShape,
        backgroundColor = if (white) Color.White else Color.White.copy(alpha = if (focused) 0.24f else 0f),
        borderWidth = 0.dp, focusedScale = 1f, focusedElevation = 0f, focusRequester = requester, bringIntoViewOnFocus = false,
        onFocusChanged = {
            focused = it
            onFocusChanged(it)
        }
    ) { Icon(spot.icon(playing), contentDescription = null, tint = if (white) Ink else Color.White, modifier = Modifier.align(Alignment.Center).size(if (play) 28.dp else if (spot == BarSpot.BACK || spot == BarSpot.FORWARD) 27.dp else 23.dp)) }
}
