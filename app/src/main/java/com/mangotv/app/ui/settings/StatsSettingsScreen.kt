package com.mangotv.app.ui.settings

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import com.mangotv.app.data.stats.TopTitle
import com.mangotv.app.data.stats.recapOf
import com.mangotv.app.data.stats.streakNote
import com.mangotv.app.data.stats.weekdayLine
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AvTimer
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingFlat
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mangotv.app.data.stats.HEAT_DAYS
import com.mangotv.app.data.stats.WEEKDAYS
import com.mangotv.app.data.stats.WatchStats
import com.mangotv.app.data.stats.WeekDirection
import com.mangotv.app.data.stats.formatDuration
import com.mangotv.app.data.stats.formatShort
import com.mangotv.app.data.stats.heatCells
import com.mangotv.app.data.stats.weekChange
import com.mangotv.app.ui.components.MangoButton
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.theme.ArcBlue
import com.mangotv.app.ui.theme.ArcCyan
import com.mangotv.app.ui.theme.ArcViolet
import com.mangotv.app.ui.theme.ArcWarn
import com.mangotv.app.ui.theme.MangoSurfaceHigh
import com.mangotv.app.ui.theme.TextPrimary
import java.text.DateFormat
import java.util.Date

/** How big the Your stats page is drawn compared with the rest of Settings: everything in it (text and shapes) is multiplied by this. */
private const val StatsScale = 0.8f

/**
 * Settings > Your stats (Arc TV Plus): how much you watch, from the watch history of the profile in use. Plain text isn't focusable, so each
 * block of numbers is a focus stop, which is what lets the remote scroll down the whole page.
 */
@Composable
fun ColumnScope.StatsSettingsContent(
    contentFocusRequester: FocusRequester,
    sidebarFocusRequester: FocusRequester,
    onSeePlus: () -> Unit = {},
    viewModel: StatsViewModel = viewModel()
) {
    val plus by viewModel.plus.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val resetAtMs by viewModel.resetAtMs.collectAsStateWithLifecycle()
    var asking by remember { mutableStateOf(false) }
    when {
        // Without Plus: a taste of the person's own stats (the numbers blurred behind "See Arc TV Plus"), or the plain invitation when there is nothing to show yet.
        !plus.active -> {
            val shown = state as? StatsUiState.Ready
            val density = LocalDensity.current
            val compact = remember(density) { Density(density.density * StatsScale, density.fontScale) }
            CompositionLocalProvider(LocalDensity provides compact) {
                if (shown != null && !shown.stats.empty) {
                    StatsPreview(shown.stats, shown.truncated, contentFocusRequester, sidebarFocusRequester, onSeePlus, Modifier.weight(1f))
                } else {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = SettingsLook.text3)
                        Text("Your stats are only for Arc TV Plus.", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "See how much you watch, how this week compares, your streak, a map of your last 13 weeks and your busiest day.",
                            color = SettingsLook.text2, style = MaterialTheme.typography.bodyMedium
                        )
                        MangoButton(text = "See Arc TV Plus", icon = Icons.Filled.WorkspacePremium, onClick = onSeePlus, focusRequester = contentFocusRequester, focusLeft = sidebarFocusRequester, compact = true)
                    }
                }
            }
        }
        state is StatsUiState.Loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = SettingsLook.accent) }
        state is StatsUiState.Error -> Column(Modifier.weight(1f)) {
            Text("Couldn't read your watch history right now.", color = SettingsLook.text2, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            MangoButton(text = "Try again", icon = Icons.Filled.TrendingFlat, onClick = viewModel::load, focusRequester = contentFocusRequester, focusLeft = sidebarFocusRequester, compact = true)
        }
        else -> {
            val ready = state as StatsUiState.Ready
            // Everything on this page (text, tiles, charts, spacing) drawn at 80% of the Settings size, so far more of it fits at once.
            val density = LocalDensity.current
            val compact = remember(density) { Density(density.density * StatsScale, density.fontScale) }
            CompositionLocalProvider(LocalDensity provides compact) {
                StatsPanel(ready.stats, ready.truncated, contentFocusRequester, sidebarFocusRequester, Modifier.weight(1f), resetSinceMs = resetAtMs, onReset = { asking = true })
            }
        }
    }
    if (asking) {
        ResetStatsDialog(
            onConfirm = {
                asking = false
                viewModel.reset()
            },
            onCancel = { asking = false }
        )
    }
}

/** The stats themselves, as a scrolling page; separate from the view model so it can be rendered on its own. [onReset] null hides the Reset stats button. */
@Composable
fun StatsPanel(
    stats: WatchStats,
    truncated: Boolean,
    contentFocusRequester: FocusRequester,
    sidebarFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    resetSinceMs: Long? = null,
    onReset: (() -> Unit)? = null
) {
    if (stats.empty) {
        Column(modifier) {
            Text("Nothing here yet. Watch something and your stats will appear.", color = SettingsLook.text2, style = MaterialTheme.typography.bodyMedium)
            if (resetSinceMs != null) {
                Spacer(Modifier.height(6.dp))
                Text("Your stats count from ${resetDate(resetSinceMs)}.", color = SettingsLook.text3, style = MaterialTheme.typography.labelSmall)
            }
        }
        return
    }
    LazyColumn(
        modifier = modifier,
        // Room for a focused block's scale-up, same as the other tabs.
        contentPadding = SettingsListPadding,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "hero") { StatBlock(contentFocusRequester, sidebarFocusRequester) { HeroBlock(stats) } }
        item(key = "tiles") { StatBlock(null, sidebarFocusRequester) { TilesBlock(stats) } }
        if (stats.movieMs + stats.showMs > 0) item(key = "split") { StatBlock(null, sidebarFocusRequester) { SplitBlock(stats) } }
        item(key = "heat") { StatBlock(null, sidebarFocusRequester) { HeatBlock(stats) } }
        item(key = "bars") { StatBlock(null, sidebarFocusRequester) { WeekdayBlock(stats) } }
        if (stats.topShow != null || stats.topMovie != null) item(key = "top") { StatBlock(null, sidebarFocusRequester) { TopBlock(stats) } }
        if (recapOf(stats) != null) item(key = "recap") { StatBlock(null, sidebarFocusRequester) { RecapBlock(stats) } }
        if (onReset != null) {
            item(key = "reset") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
                    if (resetSinceMs != null) {
                        Text("Counting from ${resetDate(resetSinceMs)}.", color = SettingsLook.text3, style = MaterialTheme.typography.labelSmall)
                    }
                    MangoButton(text = "Reset stats", icon = Icons.Filled.RestartAlt, onClick = onReset, focusLeft = sidebarFocusRequester, compact = true)
                }
            }
        }
        item(key = "note") {
            Text(
                text = "Counted from your watch history${if (truncated) " (the most recent part of it)" else ""}. A title you watch again counts once, on the day you last watched it.",
                color = SettingsLook.text3,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

/** What someone without Plus sees: their streak in plain text, and the rest of their stats blurred (and not focusable) behind a "See Arc TV Plus" button. */
@Composable
private fun StatsPreview(
    stats: WatchStats,
    truncated: Boolean,
    contentFocusRequester: FocusRequester,
    sidebarFocusRequester: FocusRequester,
    onSeePlus: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(modifier = modifier, contentPadding = SettingsListPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "lead") {
            StaticBlock {
                Column {
                    Text("In the last 30 days you've watched", color = SettingsLook.text3, style = MaterialTheme.typography.labelMedium)
                    // A stand-in bar, not the real total: the number itself is part of Plus.
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.width(220.dp).height(26.dp).background(Brush.horizontalGradient(listOf(ArcCyan, ArcBlue, ArcViolet)), RoundedCornerShape(8.dp)))
                    if (stats.streakDays >= 2) {
                        Spacer(Modifier.height(6.dp))
                        Text("${stats.streakDays}-day streak going", color = SettingsLook.text2, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        item(key = "blurred") {
            Box(Modifier.fillMaxWidth().heightIn(min = 260.dp)) {
                // The blur is decoration; on a TV too old to blur, the dark cover below still hides the numbers.
                Column(Modifier.fillMaxWidth().blur(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StaticBlock { TilesBlock(stats) }
                    StaticBlock { HeatBlock(stats) }
                }
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(14.dp)))
                Column(
                    Modifier.align(Alignment.TopCenter).padding(top = 28.dp).background(SettingsLook.surfaceHigh, RoundedCornerShape(16.dp)).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = SettingsLook.text3)
                    Text("There's more to your stats.", color = TextPrimary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Arc TV Plus unlocks how this week compares, your busiest day and a map of your last 13 weeks.",
                        color = SettingsLook.text2, style = MaterialTheme.typography.bodyMedium
                    )
                    MangoButton(text = "See Arc TV Plus", icon = Icons.Filled.WorkspacePremium, onClick = onSeePlus, focusRequester = contentFocusRequester, focusLeft = sidebarFocusRequester, compact = true)
                }
            }
        }
    }
}

/** A block of the page that isn't a focus stop (used under the blur). */
@Composable
private fun StaticBlock(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().background(SettingsLook.surface, RoundedCornerShape(14.dp)).padding(14.dp)) { content() }
}

private fun resetDate(ms: Long): String = DateFormat.getDateInstance(DateFormat.LONG).format(Date(ms))

/** "Reset your stats?": final, so it says so; Cancel is focused first so a stray press never resets. */
@Composable
internal fun ResetStatsDialog(onConfirm: () -> Unit, onCancel: () -> Unit) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { cancelFocus.requestFocus() } }
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .background(SettingsLook.window(MangoSurfaceHigh), RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Reset your stats?", color = TextPrimary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Your stats start counting again from today. This can't be undone. Continue Watching and your watched ticks are not affected.",
                color = SettingsLook.text2,
                style = MaterialTheme.typography.bodyMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MangoButton(text = "Cancel", icon = Icons.Filled.Close, onClick = onCancel, focusRequester = cancelFocus, compact = true)
                MangoButton(text = "Yes, reset", icon = Icons.Filled.RestartAlt, onClick = onConfirm, compact = true)
            }
        }
    }
}

/** One block of stats as a focus stop (it does nothing when pressed): Left goes back to the sidebar, Up / Down move along the page. */
@Composable
private fun StatBlock(focusRequester: FocusRequester?, sidebarFocusRequester: FocusRequester, content: @Composable () -> Unit) {
    TvFocusSurface(
        onClick = {},
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        focusedScale = 1.01f,
        backgroundColor = SettingsLook.surface,
        borderColor = TextPrimary,
        focusRequester = focusRequester,
        focusLeft = sidebarFocusRequester
    ) {
        Box(Modifier.fillMaxWidth().padding(14.dp)) { content() }
    }
}

@Composable
private fun HeroBlock(stats: WatchStats) {
    val change = weekChange(stats.last7DaysMs, stats.prev7DaysMs)
    val since = stats.firstWatchedAtMs?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) }
    Box(
        Modifier.fillMaxWidth().background(
            Brush.horizontalGradient(listOf(ArcBlue.copy(alpha = 0.22f), ArcViolet.copy(alpha = 0.20f))),
            RoundedCornerShape(12.dp)
        ).padding(16.dp)
    ) {
        Column {
            Text("You've watched", color = SettingsLook.text3, style = MaterialTheme.typography.labelMedium)
            Text(
                text = formatDuration(stats.totalMs),
                style = MaterialTheme.typography.displaySmall.copy(brush = Brush.horizontalGradient(listOf(ArcCyan, ArcBlue, ArcViolet)), fontWeight = FontWeight.ExtraBold)
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (since != null) Text("since $since", color = SettingsLook.text2, style = MaterialTheme.typography.labelMedium)
                if (change != null) {
                    val (icon, color, text) = when (change.direction) {
                        WeekDirection.UP -> Triple(Icons.Filled.TrendingUp, ArcCyan, "${change.percent}% more than last week")
                        WeekDirection.DOWN -> Triple(Icons.Filled.TrendingDown, ArcWarn, "${change.percent}% less than last week")
                        WeekDirection.SAME -> Triple(Icons.Filled.TrendingFlat, SettingsLook.text2, "Same as last week")
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(percent = 50)).padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(text, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun TilesBlock(stats: WatchStats) {
    val streakNote = streakNote(stats.streakDays, stats.longestStreakDays)
    val monthNote = weekChange(stats.last30DaysMs, stats.prev30DaysMs)?.let {
        when (it.direction) {
            WeekDirection.SAME -> "same as the 30 days before"
            WeekDirection.UP -> "${it.percent}% more than the 30 days before"
            WeekDirection.DOWN -> "${it.percent}% less than the 30 days before"
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(Icons.Filled.DateRange, "Last 7 days", formatDuration(stats.last7DaysMs), null, Modifier.weight(1f))
            Tile(Icons.Filled.CalendarMonth, "Last 30 days", formatDuration(stats.last30DaysMs), monthNote, Modifier.weight(1f))
            Tile(
                Icons.Filled.LocalFireDepartment, "Day streak", if (stats.streakDays == 1) "1 day" else "${stats.streakDays} days", streakNote, Modifier.weight(1f),
                hot = stats.streakDays >= 3
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(Icons.Filled.AvTimer, "On days you watch", formatDuration(stats.avgPerActiveDayMs), "${stats.activeDays} ${if (stats.activeDays == 1) "day" else "days"} watched", Modifier.weight(1f))
            Tile(Icons.Filled.Movie, "Movies finished", stats.moviesFinished.toString(), null, Modifier.weight(1f))
            Tile(
                Icons.Filled.Tv, "Episodes watched", stats.episodesWatched.toString(),
                if (stats.showsWatched > 0) "across ${stats.showsWatched} ${if (stats.showsWatched == 1) "show" else "shows"}" else null, Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun Tile(icon: ImageVector, label: String, value: String, note: String?, modifier: Modifier, hot: Boolean = false) {
    val accent = if (hot) Color(0xFFFF9F43) else SettingsLook.accent
    Column(modifier.background(SettingsLook.surfaceHigh, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(label, color = SettingsLook.text3, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        Spacer(Modifier.height(3.dp))
        Text(value, color = TextPrimary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (note != null) Text(note, color = SettingsLook.text3, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun SplitBlock(stats: WatchStats) {
    val total = (stats.movieMs + stats.showMs).toFloat()
    val moviePct = Math.round(stats.movieMs / total * 100)
    Column {
        Text("Movies or shows", color = TextPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(10.dp).background(ArcViolet, RoundedCornerShape(percent = 50))) {
            if (moviePct > 0) Box(Modifier.weight(moviePct.toFloat()).height(10.dp).background(ArcCyan, RoundedCornerShape(percent = 50)))
            if (moviePct < 100) Spacer(Modifier.weight((100 - moviePct).toFloat()))
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Movies ${formatDuration(stats.movieMs)} · $moviePct%", color = ArcCyan, style = MaterialTheme.typography.labelMedium)
            Text("Shows ${formatDuration(stats.showMs)} · ${100 - moviePct}%", color = ArcViolet, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun HeatBlock(stats: WatchStats) {
    val cells = heatCells(stats.dailyMs)
    val columns = cells.chunked(7)
    Column {
        Text("Last ${HEAT_DAYS / 7} weeks", color = TextPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            columns.forEach { week ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    week.forEach { cell -> HeatSquare(cell.ms != null, cell.level) }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Text("Less ", color = SettingsLook.text3, style = MaterialTheme.typography.labelSmall)
            (0..4).forEach { HeatSquare(true, it, size = 10); Spacer(Modifier.width(3.dp)) }
            Text(" More", color = SettingsLook.text3, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun HeatSquare(real: Boolean, level: Int, size: Int = 16) {
    val color = when {
        !real -> Color.Transparent
        level == 0 -> SettingsLook.surfaceHigh
        level == 1 -> ArcCyan.copy(alpha = 0.28f)
        level == 2 -> ArcCyan.copy(alpha = 0.52f)
        else -> ArcCyan
    }
    Box(Modifier.size(size.dp).background(color, RoundedCornerShape(4.dp)))
}

@Composable
private fun TopBlock(stats: WatchStats) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Most watched", color = TextPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        listOfNotNull(stats.topShow, stats.topMovie).forEach { TopRow(it) }
    }
}

@Composable
private fun TopRow(t: TopTitle) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.width(44.dp).aspectRatio(2f / 3f).background(SettingsLook.surfaceHigh, RoundedCornerShape(6.dp))) {
            if (t.posterUrl != null) AsyncImage(model = t.posterUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f)) {
            Text(if (t.isMovie) "Movie" else "Show", color = SettingsLook.text3, style = MaterialTheme.typography.labelSmall)
            Text(t.title, color = TextPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                formatDuration(t.watchedMs) + if (t.isMovie) "" else " · ${t.parts} ${if (t.parts == 1) "episode" else "episodes"}",
                color = SettingsLook.text2, style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

@Composable
private fun RecapBlock(stats: WatchStats) {
    val recap = recapOf(stats) ?: return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Your recap", color = TextPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(recap.heading, color = SettingsLook.text2, style = MaterialTheme.typography.labelMedium)
        Text(
            recap.hours,
            style = MaterialTheme.typography.headlineSmall.copy(brush = Brush.horizontalGradient(listOf(ArcCyan, ArcBlue, ArcViolet)), fontWeight = FontWeight.ExtraBold)
        )
        recap.lines.forEach { Text(it, color = SettingsLook.text2, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun WeekdayBlock(stats: WatchStats) {
    val peak = (stats.byWeekdayMs.maxOrNull() ?: 1L).coerceAtLeast(1L)
    // Monday is 0, as in WEEKDAYS (Calendar counts Sunday as 1)
    val today = (java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7
    Column {
        Text(
            text = "Busiest day" + (stats.busiestWeekday?.let { ": ${WEEKDAYS[it]}" } ?: ""),
            color = TextPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WEEKDAYS.forEachIndexed { i, day ->
                val isPeak = i == stats.busiestWeekday
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        formatShort(stats.byWeekdayMs[i]).ifEmpty { " " }, color = ArcCyan, fontWeight = if (isPeak) FontWeight.Bold else FontWeight.Normal,
                        style = MaterialTheme.typography.labelSmall.copy(shadow = Shadow(ArcCyan.copy(alpha = 0.6f), blurRadius = 12f))
                    )
                    Box(Modifier.height(72.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        val fraction = (stats.byWeekdayMs[i].toFloat() / peak).coerceIn(0.05f, 1f)
                        Box(
                            Modifier.width(26.dp).height((72 * fraction).dp).shadow(
                                elevation = if (isPeak) 14.dp else 8.dp, shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 3.dp, bottomEnd = 3.dp),
                                ambientColor = ArcCyan, spotColor = ArcCyan
                            ).background(
                                Brush.verticalGradient(listOf(ArcCyan.copy(alpha = if (isPeak) 1f else 0.8f), ArcBlue.copy(alpha = if (isPeak) 1f else 0.8f), ArcViolet.copy(alpha = if (isPeak) 1f else 0.8f))),
                                RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 3.dp, bottomEnd = 3.dp)
                            )
                        )
                    }
                    // today's name is bold and bright, with a small dot (the web's marker)
                    val isToday = i == today
                    Text(
                        day.take(3) + if (isToday) " •" else "",
                        color = if (isToday) TextPrimary else SettingsLook.text2,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                        style = MaterialTheme.typography.labelSmall.copy(shadow = Shadow(ArcCyan.copy(alpha = 0.4f), blurRadius = 12f))
                    )
                }
            }
        }
        weekdayLine(stats.busiestWeekday)?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = SettingsLook.text2, style = MaterialTheme.typography.bodySmall)
        }
    }
}
