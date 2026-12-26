package com.mangotv.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mangotv.app.data.model.Season
import com.mangotv.app.data.model.Stream
import com.mangotv.app.ui.components.Choices
import com.mangotv.app.ui.components.SlideTabs
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.components.rememberOpaqueImageRequest
import com.mangotv.app.ui.detail.onArrows
import com.mangotv.app.ui.player.overlay.PLAYBACK_SPEEDS
import com.mangotv.app.ui.player.overlay.PlayerChoiceOption
import com.mangotv.app.ui.player.overlay.formatSpeed
import com.mangotv.app.ui.theme.MangoDimens

/** One of a menu's choices (a language, a quality, a player). */
internal class MenuChoice(val name: String, val chosen: Boolean, val note: String? = null, val onChoose: () -> Unit)

/** What the menus over the bar show and do; each player fills it in for itself. A list that is empty is left out of Settings. */
internal class PlayerMenus(
    val quality: List<MenuChoice> = emptyList(),
    val subtitles: List<MenuChoice> = emptyList(),
    val audio: List<MenuChoice> = emptyList(),
    val speed: Float,
    val onSpeed: (Float) -> Unit,
    /** Null for a film: there is no next episode. */
    val autoplayNext: Boolean?,
    val onAutoplayNext: (Boolean) -> Unit,
    val skipIntro: Boolean,
    val onSkipIntro: (Boolean) -> Unit,
    /** Null when this player takes it from the app's own settings only. */
    val passthrough: Boolean? = null,
    val onPassthrough: (Boolean) -> Unit = {},
    val showRemaining: Boolean,
    val onShowRemaining: (Boolean) -> Unit,
    val info: List<Pair<String, String>>,
    /** Empty when this source can only be played by one. */
    val players: List<MenuChoice> = emptyList(),
    val onChangeSource: () -> Unit,
    val seasons: List<Season> = emptyList(),
    val season: Int? = null,
    val episode: Int? = null,
    val onEpisode: (season: Int, episode: Int) -> Unit = { _, _ -> },
    /** Opens another menu over this one; Back comes back to it. */
    val onOpen: (PlayerOverlay) -> Unit
)

/** What is known about the source that plays, for "Source info". */
internal fun sourceInfo(stream: Stream, player: String, audioTracks: Int, subtitles: Int): List<Pair<String, String>> = buildList {
    add("Quality" to stream.qualityBadge)
    stream.sourceTag?.let { add("Kind" to it) }
    stream.codec?.let { add("Picture format" to it) }
    stream.audioTag?.let { add("Sound" to it) }
    if (audioTracks > 0) add("Audio tracks" to audioTracks.toString())
    add("Subtitles" to if (subtitles > 0) "$subtitles available" else "None")
    stream.sizeLabel?.let { add("Size" to it) }
    add("Addon" to stream.providerLabel)
    add("Player" to player)
}

/** The ways to play a source; choosing another one goes there at once. */
internal fun playerChoices(now: PlayerChoiceOption, vlc: Boolean, other: Boolean, play: (PlayerChoiceOption) -> Unit): List<MenuChoice> = listOfNotNull(
    MenuChoice("Built-in", now == PlayerChoiceOption.BUILT_IN, "Arc TV's own player") { play(PlayerChoiceOption.BUILT_IN) },
    if (vlc) MenuChoice("VLC", now == PlayerChoiceOption.VLC, "Plays formats the built-in one can't") { play(PlayerChoiceOption.VLC) } else null,
    if (other) MenuChoice("Another app", false, "Leaves Arc TV") { play(PlayerChoiceOption.EXTERNAL) } else null
)

private class Line(
    val name: String,
    val icon: ImageVector? = null,
    val value: String? = null,
    val note: String? = null,
    val chosen: Boolean = false,
    /** Not null for a switch. */
    val on: Boolean? = null,
    /** The menu this one opens. */
    val opens: PlayerOverlay? = null,
    val onPress: () -> Unit
)

private val PanelShape = RoundedCornerShape(16.dp)
private val PanelColor = Color(0xF016161C)
private val Ink = Color(0xFF08080A)
private val PanelMost = 374.dp

/**
 * The menu that is open, as a small panel over the right end of the bar, with the picture still bright around it. The remote starts on what is chosen; Back goes
 * one menu back (the player does that), to the line it was opened from.
 */
@Composable
internal fun PlayerPanel(view: PlayerOverlay, menus: PlayerMenus) {
    var from by remember { mutableStateOf<PlayerOverlay?>(null) }
    Box(Modifier.fillMaxSize().padding(end = MangoDimens.ScreenPaddingHorizontal, bottom = BarTop + 6.dp), contentAlignment = Alignment.BottomEnd) {
        // a new one for each menu, so each starts at its own top
        key(view) {
            when (view) {
                PlayerOverlay.EPISODES -> EpisodesPanel(menus)
                PlayerOverlay.SOURCE_INFO -> InfoPanel(menus.info)
                PlayerOverlay.AUDIO_INFO -> NotePanel("Audio", "This source has one audio track, so there is nothing to switch between. For another language or mix, pick another source.")
                else -> {
                    val lines = lines(view, menus)
                    val start = when {
                        view == PlayerOverlay.SETTINGS -> lines.indexOfFirst { it.opens != null && it.opens == from }
                        else -> lines.indexOfFirst { it.chosen }
                    }.coerceAtLeast(0)
                    LinesPanel(title(view), lines, start) { line ->
                        if (view == PlayerOverlay.SETTINGS && line.opens != null) from = line.opens
                        line.onPress()
                    }
                }
            }
        }
    }
}

private fun title(view: PlayerOverlay) = when (view) {
    PlayerOverlay.QUALITY -> "Quality"
    PlayerOverlay.SUBTITLES -> "Subtitles"
    PlayerOverlay.AUDIO -> "Audio"
    PlayerOverlay.PLAYBACK_SPEED -> "Playback speed"
    PlayerOverlay.PLAYER_CHOICE -> "Choose player"
    else -> "Settings"
}

private fun List<MenuChoice>.now(otherwise: String) = find { it.chosen }?.name ?: otherwise

private fun lines(view: PlayerOverlay, m: PlayerMenus): List<Line> {
    fun of(choices: List<MenuChoice>) = choices.map { Line(it.name, note = it.note, chosen = it.chosen, onPress = it.onChoose) }
    fun opens(icon: ImageVector, name: String, value: String?, menu: PlayerOverlay) = Line(name, icon, value, opens = menu, onPress = { m.onOpen(menu) })
    fun switch(icon: ImageVector, name: String, on: Boolean, set: (Boolean) -> Unit) = Line(name, icon, on = on, onPress = { set(!on) })
    return when (view) {
        PlayerOverlay.QUALITY -> of(m.quality)
        PlayerOverlay.SUBTITLES -> of(m.subtitles)
        PlayerOverlay.AUDIO -> of(m.audio)
        PlayerOverlay.PLAYER_CHOICE -> of(m.players)
        PlayerOverlay.PLAYBACK_SPEED -> PLAYBACK_SPEEDS.map { Line(if (it == 1f) "Normal" else formatSpeed(it), chosen = it == m.speed, onPress = { m.onSpeed(it) }) }
        else -> listOfNotNull(
            if (m.quality.size > 1) opens(Icons.Filled.HighQuality, "Quality", m.quality.now("Auto"), PlayerOverlay.QUALITY) else null,
            if (m.subtitles.size > 1) opens(Icons.Filled.Subtitles, "Subtitles", m.subtitles.now("Off"), PlayerOverlay.SUBTITLES) else null,
            if (m.audio.size > 1) opens(Icons.Filled.GraphicEq, "Audio", m.audio.now("Auto"), PlayerOverlay.AUDIO)
            else opens(Icons.Filled.GraphicEq, "Audio", m.audio.firstOrNull()?.name ?: "One track", PlayerOverlay.AUDIO_INFO),
            opens(Icons.Filled.Speed, "Playback speed", if (m.speed == 1f) "Normal" else formatSpeed(m.speed), PlayerOverlay.PLAYBACK_SPEED),
            m.autoplayNext?.let { switch(Icons.Filled.PlayCircle, "Autoplay next episode", it, m.onAutoplayNext) },
            switch(Icons.Filled.FastForward, "Skip intro", m.skipIntro, m.onSkipIntro),
            m.passthrough?.let { switch(Icons.Filled.Speaker, "Audio passthrough", it, m.onPassthrough) },
            switch(Icons.Filled.Schedule, "Show time left", m.showRemaining, m.onShowRemaining),
            opens(Icons.Filled.Info, "Source info", null, PlayerOverlay.SOURCE_INFO),
            if (m.players.isNotEmpty()) opens(Icons.Filled.SmartDisplay, "Choose player", m.players.now(""), PlayerOverlay.PLAYER_CHOICE) else null,
            Line("Change source", Icons.Filled.SwapHoriz, onPress = m.onChangeSource)
        )
    }
}

@Composable
private fun Panel(title: String, wide: Dp = 262.dp, content: @Composable () -> Unit) = Column(
    Modifier.width(wide).heightIn(max = PanelMost).background(PanelColor, PanelShape).border(1.dp, GlassLine, PanelShape).padding(6.dp)
) {
    Text(title, color = Color.White, style = barText(15f), fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(start = 11.dp, end = 11.dp, top = 6.dp, bottom = 6.dp))
    content()
}

/** Puts the remote on a panel once it is there. */
@Composable
private fun StartOn(requester: FocusRequester, before: suspend () -> Unit = {}) = LaunchedEffect(Unit) {
    before()
    repeat(6) {
        if (runCatching { requester.requestFocus() }.isSuccess) return@LaunchedEffect
        withFrameNanos { }
    }
}

@Composable
private fun LinesPanel(title: String, lines: List<Line>, start: Int, onPress: (Line) -> Unit) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (start - 4).coerceAtLeast(0))
    val first = remember { FocusRequester() }
    val startAt = remember { start }
    StartOn(first)
    Panel(title) {
        LazyColumn(state = list) {
            itemsIndexed(lines, key = { index, _ -> index }) { index, line ->
                PanelLine(
                    line = line,
                    onPress = { onPress(line) },
                    requester = if (index == startAt) first else null,
                    modifier = Modifier.onArrows(up = if (index == 0) ({}) else null, down = if (index == lines.lastIndex) ({}) else null, left = {}, right = {})
                )
            }
        }
    }
}

@Composable
private fun PanelLine(line: Line, onPress: () -> Unit, requester: FocusRequester?, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    // the one the remote is on is white; the chosen one has a tick
    val ink = if (focused) Ink else Color.White
    TvFocusSurface(
        onClick = onPress,
        modifier = modifier.fillMaxWidth().heightIn(min = 33.dp).semantics { selected = line.chosen || line.on == true },
        shape = RoundedCornerShape(10.dp),
        backgroundColor = if (focused) Color.White else if (line.chosen) Color.White.copy(alpha = 0.12f) else Color.Transparent,
        borderWidth = 0.dp, focusedScale = 1f, focusedElevation = 0f, focusRequester = requester,
        onFocusChanged = { focused = it }
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 33.dp).padding(horizontal = 11.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (line.icon != null) Icon(line.icon, contentDescription = null, tint = ink, modifier = Modifier.size(17.dp))
            Column(Modifier.weight(1f)) {
                Text(line.name, color = ink, style = barText(13.5f, 17f), fontWeight = if (focused || line.chosen) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (line.note != null) Text(line.note, color = ink.copy(alpha = 0.72f), style = barText(11.5f, 14f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (!line.value.isNullOrEmpty()) Text(line.value, color = ink.copy(alpha = 0.72f), style = barText(12.5f), textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 104.dp))
            when {
                line.on != null -> Switch(line.on, focused)
                line.chosen -> Icon(Icons.Filled.Check, contentDescription = null, tint = ink, modifier = Modifier.size(17.dp))
                line.opens != null -> Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = ink.copy(alpha = 0.72f), modifier = Modifier.size(17.dp))
            }
        }
    }
}

@Composable
private fun Switch(on: Boolean, onWhite: Boolean) {
    val ink = if (onWhite) Ink else Color.White
    Box(Modifier.size(width = 32.dp, height = 18.dp).background(ink.copy(alpha = if (on) 1f else 0.28f), RoundedCornerShape(50)).padding(3.dp), contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.size(12.dp).background(if (on && !onWhite) Ink else Color.White, CircleShape))
    }
}

/** Nothing to choose in these: the panel itself has the remote, so Back closes it. */
@Composable
private fun InfoPanel(info: List<Pair<String, String>>) {
    val here = remember { FocusRequester() }
    StartOn(here)
    Panel("Source info") {
        Column(Modifier.focusRequester(here).onArrows({}, {}, {}, {}).focusable().padding(start = 11.dp, end = 11.dp, bottom = 7.dp)) {
            info.forEach { (name, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(name, color = Color.White.copy(alpha = 0.7f), style = barText(13f), maxLines = 1)
                    Text(value, color = Color.White, style = barText(13f), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun NotePanel(title: String, note: String) {
    val here = remember { FocusRequester() }
    StartOn(here)
    Panel(title) { Text(note, color = Color.White.copy(alpha = 0.84f), style = barText(13f, 18f), modifier = Modifier.focusRequester(here).onArrows({}, {}, {}, {}).focusable().padding(start = 11.dp, end = 11.dp, bottom = 9.dp)) }
}

/** The seasons, and the episodes of the chosen one with their pictures; the remote starts on the one that plays. */
@Composable
private fun EpisodesPanel(m: PlayerMenus) {
    val seasons = remember(m.seasons) { m.seasons.filter { it.episodes.isNotEmpty() } }
    var chosen by remember { mutableIntStateOf(seasons.indexOfFirst { it.seasonNumber == m.season }.coerceAtLeast(0)) }
    val season = seasons.getOrNull(chosen) ?: return
    val playing = if (season.seasonNumber == m.season) season.episodes.indexOfFirst { it.episodeNumber == m.episode } else -1
    val startAt = playing.coerceAtLeast(0)
    val tabs = remember { FocusRequester() }
    val start = remember { FocusRequester() }
    Panel("Episodes", 372.dp) {
        if (seasons.size > 1) SlideTabs(
            Choices(seasons.map { if (it.seasonNumber == 0) "Specials" else "Season ${it.seasonNumber}" }, chosen) { chosen = it },
            tabs, Modifier.padding(top = 3.dp, bottom = 9.dp).onArrows(up = {}, down = { runCatching { start.requestFocus() } }), separate = true, edge = 9.dp
        )
        key(season.seasonNumber) {
            val list = rememberLazyListState(initialFirstVisibleItemIndex = (startAt - 1).coerceAtLeast(0))
            LazyColumn(state = list) {
                itemsIndexed(season.episodes, key = { index, _ -> index }) { index, episode ->
                    var focused by remember { mutableStateOf(false) }
                    val ink = if (focused) Ink else Color.White
                    TvFocusSurface(
                        onClick = { m.onEpisode(episode.seasonNumber, episode.episodeNumber) },
                        modifier = Modifier.fillMaxWidth().onArrows(
                            up = if (index == 0) ({ if (seasons.size > 1) runCatching { tabs.requestFocus() } }) else null,
                            down = if (index == season.episodes.lastIndex) ({}) else null, left = {}, right = {}
                        ),
                        shape = RoundedCornerShape(10.dp),
                        backgroundColor = if (focused) Color.White else if (index == playing) Color.White.copy(alpha = 0.12f) else Color.Transparent,
                        borderWidth = 0.dp, focusedScale = 1f, focusedElevation = 0f, focusRequester = if (index == startAt) start else null,
                        onFocusChanged = { focused = it }
                    ) {
                        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(width = 86.dp, height = 48.dp).clip(RoundedCornerShape(7.dp)).background(Color.White.copy(alpha = 0.1f))) {
                                if (episode.thumbnailUrl != null) AsyncImage(rememberOpaqueImageRequest(episode.thumbnailUrl), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                            Column(Modifier.weight(1f)) {
                                Text("${episode.episodeNumber}. ${episode.title}", color = ink, style = barText(13.5f, 17f), fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val about = listOfNotNull(if (index == playing) "Playing now" else null, episode.runtimeMinutes?.let { "$it min" }).joinToString("  \u00B7  ")
                                if (about.isNotEmpty()) Text(about, color = ink.copy(alpha = 0.72f), style = barText(12f, 15f), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
    StartOn(start)
}
