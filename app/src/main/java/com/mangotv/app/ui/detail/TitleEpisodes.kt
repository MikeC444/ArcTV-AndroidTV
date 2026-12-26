package com.mangotv.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.CheckCircle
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangotv.app.data.history.EpisodeStatus
import com.mangotv.app.data.history.episodeKey
import com.mangotv.app.data.model.Episode
import com.mangotv.app.data.model.Season
import com.mangotv.app.ui.components.Choices
import com.mangotv.app.ui.components.FirstPicture
import com.mangotv.app.ui.components.HeroIcons
import com.mangotv.app.ui.components.SlideTabs
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.ProgressFill
import com.mangotv.app.ui.theme.ProgressTrack
import com.mangotv.app.ui.theme.TextSecondary
import com.mangotv.app.ui.theme.WatchedGreen

private val RowHeight = 94.dp
private val RowCorner = 12.dp
private val ThumbWidth = 138.dp

internal fun Map<String, EpisodeStatus>.of(episode: Episode): EpisodeStatus? = this[episodeKey(episode.seasonNumber, episode.episodeNumber)]
internal fun Map<String, EpisodeStatus>.watched(episode: Episode): Boolean = of(episode)?.watched == true
internal fun Map<String, EpisodeStatus>.allWatched(episodes: List<Episode>): Boolean = episodes.isNotEmpty() && episodes.all { watched(it) }

@Composable
private fun text(size: Float, line: Float = size * 1.3f) = MaterialTheme.typography.bodyMedium.copy(fontSize = size.sp, lineHeight = line.sp)

/** The seasons in one line (when there are several), and under it the chosen one's name, its number of episodes and "Mark season watched". */
@Composable
internal fun SeasonHead(
    seasons: List<Season>,
    season: Season,
    watched: Boolean,
    onChoose: (Season) -> Unit,
    onMark: () -> Unit,
    seasonsFocus: FocusRequester,
    /** Where left from the first season goes. */
    menuFocus: FocusRequester,
    seasonsModifier: Modifier,
    markModifier: Modifier,
    onFocus: (mark: Boolean) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        if (seasons.size > 1) SlideTabs(
            choices = Choices(remember(seasons) { seasons.map { it.name } }, seasons.indexOf(season)) { onChoose(seasons[it]) },
            requester = seasonsFocus,
            separate = true,
            edge = 5.dp, // room for the ring of the first one
            endEdge = MangoDimens.ScreenPaddingHorizontal,
            before = menuFocus,
            modifier = Modifier.padding(vertical = 5.dp).fillMaxWidth().onFocusChanged { if (it.hasFocus) onFocus(false) }.then(seasonsModifier)
        )
        Row(Modifier.fillMaxWidth().padding(end = MangoDimens.ScreenPaddingHorizontal).heightIn(min = 40.dp).padding(start = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(season.name, color = Color.White, style = text(15f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Text(if (season.episodes.size == 1) "1 Episode" else "${season.episodes.size} Episodes", color = TextSecondary, style = text(12f), fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(start = 9.dp))
            }
            var focused by remember { mutableStateOf(false) }
            TvFocusSurface(
                onClick = onMark,
                modifier = markModifier.height(28.dp),
                shape = RoundedCornerShape(50),
                backgroundColor = if (focused) Color.White else Color.Transparent,
                borderWidth = 0.dp, focusedScale = 1f, focusedElevation = 0f, bringIntoViewOnFocus = false,
                onFocusChanged = {
                    focused = it
                    if (it) onFocus(true)
                }
            ) {
                Row(Modifier.fillMaxHeight().padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(if (watched) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle, contentDescription = null, tint = if (focused) Color.Black else if (watched) WatchedGreen else Color.White.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
                    Text(if (watched) "Season watched" else "Mark season watched", color = if (focused) Color.Black else Color.White.copy(alpha = 0.85f), style = text(12f), fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

/**
 * One episode: its picture, number and name, length and what it is about; OK plays it and holding OK opens its menu. At its end a button ticks it off. The one Play
 * would start is on a lighter ground with a play sign, and one that was begun has its bar.
 */
@Composable
internal fun EpisodeRow(
    episode: Episode,
    status: EpisodeStatus?,
    next: Boolean,
    onPlay: () -> Unit,
    onMenu: () -> Unit,
    onToggleWatched: () -> Unit,
    playModifier: Modifier,
    tickModifier: Modifier,
    onFocus: (tick: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var onRow by remember { mutableStateOf(false) }
    var onTick by remember { mutableStateOf(false) }
    val watched = status?.watched == true
    val fraction = if (watched) 0f else status?.fraction ?: 0f
    val shape = RoundedCornerShape(RowCorner)
    Row(
        modifier.padding(bottom = 3.dp).fillMaxWidth().height(RowHeight).background(Color.White.copy(alpha = if (onRow || onTick) 0.15f else if (next) 0.09f else 0f), shape),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TvFocusSurface(
            onClick = onPlay,
            onLongClick = onMenu,
            modifier = playModifier.weight(1f).fillMaxHeight().semantics {
                contentDescription = "Play episode ${episode.episodeNumber}: ${episode.title}" + if (watched) ", watched" else if (fraction > 0f) ", ${(fraction * 100).toInt()}% watched" else ""
            },
            shape = shape, borderColor = Color.White, borderWidth = 2.5.dp, focusedScale = 1f, focusedElevation = 0f, bringIntoViewOnFocus = false,
            onFocusChanged = {
                onRow = it
                if (it) onFocus(false)
            }
        ) {
            Row(Modifier.fillMaxSize().padding(start = 8.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(ThumbWidth, ThumbWidth * 9 / 16).clip(RoundedCornerShape(7.dp)).background(Color.White.copy(alpha = 0.08f))) {
                    FirstPicture(remember(episode.thumbnailUrl) { listOf(episode.thumbnailUrl) }, null, Modifier.fillMaxSize(), ContentScale.Crop, Alignment.Center, opaque = true)
                    if (next || onRow) Box(Modifier.align(Alignment.Center).size(30.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(HeroIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                    if (watched) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(18.dp).background(WatchedGreen, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(12.dp))
                    }
                    if (fraction > 0f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(ProgressTrack)) {
                        Box(Modifier.fillMaxWidth(fraction).height(4.dp).background(ProgressFill))
                    }
                }
                Column(Modifier.padding(start = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${episode.episodeNumber}. ${episode.title}", color = Color.White, style = text(14f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        episode.runtimeMinutes?.takeIf { it > 0 }?.let { Text("${it}m", color = TextSecondary, style = text(11f), maxLines = 1, modifier = Modifier.padding(start = 8.dp)) }
                    }
                    if (episode.description.isNotBlank()) Text(episode.description, color = Color.White.copy(alpha = 0.78f), style = text(12f, 16f), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
        TvFocusSurface(
            onClick = onToggleWatched,
            modifier = tickModifier.padding(horizontal = 8.dp).size(36.dp).semantics { contentDescription = "Mark episode ${episode.episodeNumber} as ${if (watched) "not watched" else "watched"}" },
            shape = CircleShape, backgroundColor = if (onTick) Color.White else Color.Transparent, borderWidth = 0.dp, focusedScale = 1f, focusedElevation = 0f, bringIntoViewOnFocus = false,
            onFocusChanged = {
                onTick = it
                if (it) onFocus(true)
            }
        ) {
            Icon(
                if (watched) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle, contentDescription = null,
                tint = if (onTick) Color.Black else if (watched) WatchedGreen else Color.White.copy(alpha = 0.8f), modifier = Modifier.align(Alignment.Center).size(20.dp)
            )
        }
    }
}
