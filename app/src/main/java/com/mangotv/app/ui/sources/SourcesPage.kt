package com.mangotv.app.ui.sources

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ResolutionTier
import com.mangotv.app.data.model.Stream
import com.mangotv.app.data.model.StreamLookup
import com.mangotv.app.ui.components.Choices
import com.mangotv.app.ui.components.DropdownPicker
import com.mangotv.app.ui.components.FirstPicture
import com.mangotv.app.ui.components.SlideTabs
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.components.focusRing
import com.mangotv.app.ui.components.limitVerticalKeyRepeat
import com.mangotv.app.ui.components.metahub
import com.mangotv.app.ui.detail.onArrows
import com.mangotv.app.ui.detail.rememberSoftBackdrop
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.MangoMotion
import kotlinx.coroutines.launch

/** Everything there is in one picture quality, and the one of them to play. */
internal class QualityGroup(val tier: ResolutionTier, val best: Stream, val streams: List<Stream>)

/** The qualities there are sources in, sharpest first. The best of each is the recommended source, or else the first in the Quality order. */
internal fun groupByQuality(streams: List<Stream>, recommendedId: String?): List<QualityGroup> = ResolutionTier.entries.mapNotNull { tier ->
    val own = streams.filter { it.resolutionTier == tier }
    val best = own.find { it.id == recommendedId } ?: sortSources(own, SourceSort.QUALITY).firstOrNull()
    best?.let { QualityGroup(tier, it, own) }
}

/** The list under a tile: its best one, and then the others as they are sorted. */
internal fun versionsOf(group: QualityGroup, sort: SourceSort): List<Stream> = listOf(group.best) + sortSources(group.streams, sort).filter { it.id != group.best.id }

private val ResolutionTier.title get() = when (this) {
    ResolutionTier.UHD_4K -> "4K"
    ResolutionTier.FHD_1080P -> "1080p"
    ResolutionTier.HD_720P -> "720p"
    ResolutionTier.OTHER -> "Other"
}
private val ResolutionTier.about get() = when (this) {
    ResolutionTier.UHD_4K -> "Sharpest picture"
    ResolutionTier.FHD_1080P -> "Full HD picture"
    ResolutionTier.HD_720P -> "Lighter on your internet"
    ResolutionTier.OTHER -> "Lower or unknown quality"
}

private val SORTS = listOf(SourceSort.SIZE to "Biggest", SourceSort.QUALITY to "Best first", SourceSort.SEEDERS to "Most seeders")

/** How soon a source starts, as far as it is known. */
internal enum class Tone { GOOD, WARN, PLAIN }
internal class StartNote(val text: String, val tone: Tone)

internal fun startNote(stream: Stream): StartNote? = when {
    stream.debrid?.cached == true -> StartNote("Starts straight away", Tone.GOOD)
    stream.debrid != null -> StartNote("May take minutes to start", Tone.WARN)
    stream.seedersLabel != null -> StartNote("${stream.seedersLabel} seeders", if (stream.seeders == 0) Tone.WARN else Tone.PLAIN)
    else -> null
}

private object Place {
    const val AUDIO = "audio"
    const val SORT = "sort"
    const val TORRENT = "torrent"
    const val ADDONS = "addons"
    const val HELP = "help"
    const val RETRY = "retry"
    const val MANAGE = "manage"
    const val GUIDE = "guide"
    fun tile(tier: ResolutionTier) = "tile:${tier.name}"
    fun source(id: String) = "source:$id"
}

private val TileHeight = 142.dp
private val TileGap = 12.dp
private val White78 = Color.White.copy(alpha = 0.78f)

@Composable
private fun text(size: Float, line: Float = size * 1.3f) = MaterialTheme.typography.bodyMedium.copy(fontSize = size.sp, lineHeight = line.sp)

/**
 * "How do you want to watch?": the sources of a title in the modern layout (the web app's `SourcesWide`). A tile for each picture quality there is, and under them
 * every version in the chosen one.
 *
 * With the remote: moving to a tile chooses it, so the list under it always belongs to the tile that is white, and OK plays its best version. Down goes to the
 * list, where OK plays that one. The remote starts on the recommended source's tile, and goes along when a better one arrives, until a key is pressed.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SourcesPage(
    state: SourcesUiState.Loaded,
    onSelectSource: (Stream) -> Unit,
    onAddTorrent: () -> Unit,
    onManageAddons: () -> Unit,
    onShowGuide: () -> Unit,
    onRetry: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val focus = remember { HashMap<String, FocusRequester>() }
    fun at(place: String) = focus.getOrPut(place) { FocusRequester() }

    // ── what there is ──
    var pickedAudio by remember { mutableStateOf<AudioChoice?>(null) }
    val audios = remember(state.streams, state.audioMode) { audioChoices(state.streams, state.audioMode) }
    val audio = (pickedAudio ?: defaultAudioChoice(state.audioMode)).takeIf { it in audios } ?: AudioChoice.All
    val listed = remember(state.streams, state.audioMode, audio, audios) { if (audios.isEmpty()) state.streams else applyAudioChoice(state.streams, state.audioMode, audio) }
    val recommendedId = remember(listed) { recommendedStreamId(listed) }
    val groups = remember(listed, recommendedId) { groupByQuality(listed, recommendedId) }
    var picked by rememberSaveable { mutableStateOf<ResolutionTier?>(null) }
    var sort by rememberSaveable { mutableStateOf(SourceSort.SIZE) }
    val recommended = groups.find { it.best.id == recommendedId } ?: groups.firstOrNull()
    // until the remote has been used, the chosen quality is the recommended source's, also when a better one arrives
    val group = groups.find { it.tier == picked } ?: recommended
    val rows = remember(group, sort) { group?.let { versionsOf(it, sort) }.orEmpty() }
    val failed = !state.isSearchingMore && anyAddonFailed(state.addons)
    var dialog by remember { mutableStateOf<String?>(null) }

    // ── where the remote can go, line by line ──
    val bar = listOfNotNull(Place.AUDIO.takeIf { group != null && audios.isNotEmpty() }, Place.SORT.takeIf { rows.size > 1 }, Place.TORRENT.takeIf { group != null })
    val foot = when {
        group != null -> listOfNotNull(Place.ADDONS.takeIf { state.addons.isNotEmpty() }, Place.HELP, Place.RETRY.takeIf { failed })
        state.isSearchingMore -> emptyList()
        else -> listOfNotNull(Place.RETRY.takeIf { failed }, Place.TORRENT, Place.MANAGE, Place.GUIDE)
    }
    val lines = remember(groups, bar, rows, foot) {
        listOf(groups.map { Place.tile(it.tier) }, bar) + rows.map { listOf(Place.source(it.id)) } + listOf(foot)
    }
    val linesNow by rememberUpdatedState(lines)
    val chosenTile by rememberUpdatedState(group?.let { Place.tile(it.tier) })

    var spot by rememberSaveable { mutableStateOf<String?>(null) }
    var used by rememberSaveable { mutableStateOf(false) }
    var line by remember { mutableStateOf<Int?>(null) }

    suspend fun toSpot(place: String) {
        val item = linesNow.indexOfFirst { place in it }
        if (item < 0) return
        if (list.layoutInfo.visibleItemsInfo.none { it.index == item }) list.scrollToItem((item - 1).coerceAtLeast(0))
        repeat(6) {
            withFrameNanos { }
            if (runCatching { at(place).requestFocus() }.isSuccess) return
        }
    }
    fun go(place: String?) {
        if (place != null) scope.launch { toSpot(place) }
    }
    /** Up or down from a line, to the first of the next one that has something; to the tile that is chosen, and to the sort of the list. */
    fun next(from: Int, step: Int) = go(
        generateSequence(from + step) { it + step }.takeWhile { it in linesNow.indices }.map { linesNow[it] }.firstOrNull { it.isNotEmpty() }?.let { places ->
            chosenTile?.takeIf { it in places } ?: Place.SORT.takeIf { it in places } ?: places.first()
        }
    )
    fun arrived(place: String, item: Int) {
        spot = place
        line = item
        // the list stays on this quality from now on
        if (used && !place.startsWith("tile:") && picked == null) picked = group?.tier
    }

    val spotThen = Snapshot.withoutReadObservation { spot }
    LaunchedEffect(lines) {
        val all = lines.flatten()
        when {
            all.isEmpty() -> Unit
            spotThen == null || spotThen !in all -> toSpot(chosenTile ?: all.first())
            !used && chosenTile != null -> if (spotThen != chosenTile || line == null) toSpot(chosenTile!!)
            line == null -> toSpot(spotThen) // back on this page
        }
    }
    // The tiles stay in sight as long as the remote is over the list; in it, the versions before and after the one it is on do
    val peek = with(LocalDensity.current) { 58.dp.toPx() }
    val edge = with(LocalDensity.current) { 22.dp.toPx() }
    LaunchedEffect(line, rows) {
        val item = line ?: return@LaunchedEffect
        if (item <= 2) return@LaunchedEffect list.animateScrollToItem(0)
        withFrameNanos { }
        val info = list.layoutInfo
        val me = info.visibleItemsInfo.find { it.index == item } ?: return@LaunchedEffect list.scrollToItem((item - 1).coerceAtLeast(0))
        val under = me.offset + me.size + (if (item == linesNow.lastIndex) edge else peek) - info.viewportEndOffset
        val over = info.viewportStartOffset + peek + edge - me.offset
        if (under > 0) list.animateScrollBy(under) else if (over > 0) list.animateScrollBy(-over)
    }

    SourcesFrame(state.content, Modifier.onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) used = true; false }) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides MangoMotion.DisabledBringIntoViewSpec) {
            LazyColumn(state = list, contentPadding = PaddingValues(start = MangoDimens.ScreenPaddingHorizontal, end = MangoDimens.ScreenPaddingHorizontal, top = 24.dp, bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
                item(key = "top") {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        SourcesHeading(state.content, state.season, state.episode, if (group != null || state.isSearchingMore) "How do you want to watch?" else "No sources found")
                        if (state.smartMissed) Status("Smart source picking couldn't find a source that surely plays here, so the choice is yours.", busy = false)
                        if (state.isSearchingMore) Status(if (group != null) "Looking for more sources\u2026" else "Asking your addons for this title\u2026", busy = true)
                        if (group != null) Row(Modifier.padding(top = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TileGap, Alignment.CenterHorizontally)) {
                            groups.forEachIndexed { index, one ->
                                key(one.tier) {
                                    val place = Place.tile(one.tier)
                                    QualityTile(
                                        group = one,
                                        chosen = one.tier == group.tier,
                                        recommended = one.best.id == recommendedId,
                                        requester = at(place),
                                        onPlay = { onSelectSource(one.best) },
                                        onFocus = {
                                            if (used) picked = one.tier
                                            arrived(place, 0)
                                        },
                                        modifier = Modifier.weight(1f, fill = false).widthIn(max = 286.dp).fillMaxWidth().onArrows(
                                            up = {}, down = { next(0, 1) },
                                            left = { go(groups.getOrNull(index - 1)?.let { Place.tile(it.tier) }) },
                                            right = { go(groups.getOrNull(index + 1)?.let { Place.tile(it.tier) }) }
                                        )
                                    )
                                }
                            }
                        } else if (state.isSearchingMore) GreyTiles()
                    }
                }
                item(key = "bar") {
                    if (group != null) Row(Modifier.padding(top = 18.dp, bottom = 9.dp).fillMaxWidth().height(38.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("All ${if (group.tier == ResolutionTier.OTHER) "other" else group.tier.title} versions", color = Color.White, style = text(16f), fontWeight = FontWeight.ExtraBold, maxLines = 1, modifier = Modifier.weight(1f))
                        fun side(place: String, by: Int): (() -> Unit) = { bar.getOrNull(bar.indexOf(place) + by)?.let { go(it) } }
                        fun keys(place: String) = Modifier.onFocusChanged { if (it.hasFocus) arrived(place, 1) }
                        if (Place.AUDIO in bar) DropdownPicker(
                            buttonLabel = audioButtonLabel(audio, state.streams, state.audioMode),
                            options = audios.map { audioChoiceLabel(it, state.streams, state.audioMode) },
                            selectedIndex = audios.indexOf(audio).coerceAtLeast(0),
                            onSelect = { index -> pickedAudio = audios.getOrNull(index) },
                            focusRequester = at(Place.AUDIO),
                            modifier = keys(Place.AUDIO).onArrows(up = { next(1, -1) }, down = { next(1, 1) }, left = {}, right = side(Place.AUDIO, 1))
                        )
                        if (Place.SORT in bar) SlideTabs(
                            choices = Choices(SORTS.map { it.second }, SORTS.indexOfFirst { it.first == sort }) { sort = SORTS[it].first },
                            requester = at(Place.SORT),
                            before = if (Place.AUDIO in bar) at(Place.AUDIO) else null,
                            after = at(Place.TORRENT),
                            modifier = keys(Place.SORT).onArrows(up = { next(1, -1) }, down = { next(1, 1) })
                        )
                        PageButton("Add a torrent", at(Place.TORRENT), onAddTorrent, keys(Place.TORRENT).onArrows(up = { next(1, -1) }, down = { next(1, 1) }, left = side(Place.TORRENT, -1), right = {}))
                    }
                }
                itemsIndexed(rows, key = { _, stream -> "row:${stream.id}" }) { index, stream ->
                    val place = Place.source(stream.id)
                    Version(
                        stream = stream,
                        recommended = stream.id == recommendedId,
                        first = index == 0,
                        last = index == rows.lastIndex,
                        requester = at(place),
                        onPlay = { onSelectSource(stream) },
                        onFocus = { arrived(place, index + 2) },
                        modifier = Modifier.onArrows(up = { next(index + 2, -1) }, down = { next(index + 2, 1) }, left = {}, right = {})
                    )
                }
                item(key = "foot") {
                    val at = rows.size + 2
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (group == null) Alignment.CenterHorizontally else Alignment.Start) {
                        if (group == null && !state.isSearchingMore) {
                            Icon(Icons.Filled.SearchOff, contentDescription = null, tint = White78, modifier = Modifier.padding(top = 22.dp).size(38.dp))
                            Text(noSourcesHint(state.addons), color = White78, style = text(14f, 20f), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp, bottom = 10.dp).widthIn(max = 540.dp))
                            AddonAnswers(state.addons, 5)
                        } else if (failed) Text(
                            "Some addons didn't answer, so this list may be incomplete: " + failedAddonLines(state.addons).joinToString("; "),
                            color = Warn, style = text(12f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp, start = 4.dp)
                        )
                        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            foot.forEachIndexed { index, place ->
                                val (label, press) = when (place) {
                                    Place.ADDONS -> "What each addon answered" to { dialog = Place.ADDONS }
                                    Place.HELP -> "How sources work" to { dialog = Place.HELP }
                                    Place.RETRY -> "Try again" to onRetry
                                    Place.TORRENT -> "Add a torrent" to onAddTorrent
                                    Place.MANAGE -> "Manage addons" to onManageAddons
                                    else -> "Step-by-step guide" to onShowGuide
                                }
                                PageButton(
                                    label, at(place), press,
                                    Modifier.onFocusChanged { if (it.hasFocus) arrived(place, at) }.onArrows(
                                        up = { next(at, -1) }, down = {}, left = { foot.getOrNull(index - 1)?.let { go(it) } }, right = { foot.getOrNull(index + 1)?.let { go(it) } }
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    when (dialog) {
        Place.ADDONS -> SourcesDialog("What each addon answered", { dialog = null }) { AddonAnswers(state.addons, 12) }
        Place.HELP -> SourcesHelpDialog { dialog = null }
    }
}

/** While the title itself is looked up. */
@Composable
internal fun SourcesPageSkeleton() = SourcesFrame(null, Modifier) {
    Column(Modifier.fillMaxSize().padding(horizontal = MangoDimens.ScreenPaddingHorizontal, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SourcesHeading(null, null, null, "How do you want to watch?")
        Status("Asking your addons for this title\u2026", busy = true)
        GreyTiles()
    }
}

/** The title's picture, soft and dark, behind the page: the same as on the title's own page, where this one is opened from. */
@Composable
private fun SourcesFrame(content: Content?, modifier: Modifier, page: @Composable () -> Unit) {
    val backdrop = rememberSoftBackdrop(remember(content?.id, content?.backdropUrl) { if (content == null) emptyList() else listOf(content.backdropUrl.takeIf { it != content.posterUrl }, metahub("background", content.id), content.posterUrl) })
    Box(modifier.fillMaxSize().background(MangoBackground).drawBehind { with(backdrop) { draw(size) } }.limitVerticalKeyRepeat()) { page() }
}

@Composable
private fun SourcesHeading(content: Content?, season: Int?, episode: Int?, text: String) {
    Box(Modifier.fillMaxWidth().height(46.dp), contentAlignment = Alignment.Center) {
        if (content != null) FirstPicture(
            sources = remember(content.id, content.logoUrl) { listOf(content.logoUrl, metahub("logo", content.id)) },
            description = content.title,
            contentScale = ContentScale.Fit,
            alignment = Alignment.Center,
            opaque = false,
            modifier = Modifier.width(190.dp).height(46.dp)
        ) { Text(content.title, color = Color.White, style = text(20f, 23f), fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.Center)) }
    }
    Text(text, color = Color.White, style = text(24f, 28f), fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 9.dp))
    val name = content?.seasons?.find { it.seasonNumber == season }?.episodes?.find { it.episodeNumber == episode }?.title
    val about = if (season != null && episode != null) listOfNotNull("S$season E$episode", name) else listOfNotNull(content?.year?.toString(), content?.runtimeMinutes?.let { if (it >= 60) "${it / 60}h ${it % 60}m" else "${it}m" })
    Text(about.joinToString("  \u00B7  "), color = Color.White.copy(alpha = 0.82f), style = text(13f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
}

@Composable
private fun Status(text: String, busy: Boolean) = Row(Modifier.padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    if (busy) CircularProgressIndicator(Modifier.size(12.dp), color = Color.White, strokeWidth = 2.dp) else Icon(Icons.Filled.Bolt, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
    Text(text, color = Color.White.copy(alpha = 0.82f), style = text(12.5f), maxLines = 1)
}

/** Still ones: many shimmering boxes at once stalled a Fire TV. */
@Composable
private fun GreyTiles() = Row(Modifier.padding(top = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TileGap)) {
    repeat(3) { Box(Modifier.weight(1f).height(TileHeight).background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(18.dp))) }
}

private val Good = Color(0xFF63E3A4)
private val Warn = Color(0xFFFFC670)
private val GoodOnWhite = Color(0xFF0A6E42)
private val WarnOnWhite = Color(0xFF7A4800)
private val Ink = Color(0xFF08080A)

@Composable
private fun Note(note: StartNote, onWhite: Boolean, modifier: Modifier = Modifier) {
    val color = when (note.tone) {
        Tone.GOOD -> if (onWhite) GoodOnWhite else Good
        Tone.WARN -> if (onWhite) WarnOnWhite else Warn
        Tone.PLAIN -> if (onWhite) Ink.copy(alpha = 0.8f) else White78
    }
    val icon: ImageVector = when (note.tone) {
        Tone.GOOD -> Icons.Filled.Bolt
        Tone.WARN -> Icons.Filled.HourglassTop
        Tone.PLAIN -> Icons.Filled.Person
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
        Text(note.text, color = color, style = text(12f, 15f), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun QualityTile(group: QualityGroup, chosen: Boolean, recommended: Boolean, requester: FocusRequester, onPlay: () -> Unit, onFocus: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val ink = if (chosen) Ink else Color.White
    val count = group.streams.size
    TvFocusSurface(
        onClick = onPlay,
        modifier = modifier.focusRing(18.dp) { if (focused) 1f else 0f }.height(TileHeight).semantics { contentDescription = "Play the best ${group.tier.title} version" },
        shape = RoundedCornerShape(18.dp),
        backgroundColor = if (chosen) Color.White else Color.White.copy(alpha = 0.1f),
        borderWidth = 0.dp, focusedScale = 1f, focusedElevation = 0f, focusRequester = requester, bringIntoViewOnFocus = false,
        onFocusChanged = {
            focused = it
            if (it) onFocus()
        }
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 15.dp)) {
            Text(group.tier.title, color = ink, style = text(33f, 34f), fontWeight = FontWeight.Black, maxLines = 1)
            Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (recommended) Icon(Icons.Filled.Star, contentDescription = null, tint = ink, modifier = Modifier.size(14.dp))
                Text(if (recommended) "Recommended" else group.tier.about, color = ink, style = text(13f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("$count ${if (count == 1) "version" else "versions"}", color = ink.copy(alpha = 0.8f), style = text(12f), maxLines = 1, modifier = Modifier.padding(top = 1.dp))
        }
        startNote(group.best)?.let { Note(it, chosen, Modifier.align(Alignment.BottomStart).padding(start = 17.dp, end = 58.dp).height(47.dp)) }
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 13.dp).size(32.dp).background(if (chosen) Ink else Color.White.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun Version(stream: Stream, recommended: Boolean, first: Boolean, last: Boolean, requester: FocusRequester, onPlay: () -> Unit, onFocus: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    // one rounded panel behind all of them, a piece with each
    val top = if (first) 15.dp else 0.dp
    val bottom = if (last) 15.dp else 0.dp
    Box(Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.075f), RoundedCornerShape(top, top, bottom, bottom)).padding(start = 5.dp, end = 5.dp, top = if (first) 5.dp else 1.dp, bottom = if (last) 5.dp else 1.dp)) {
        TvFocusSurface(
            onClick = onPlay,
            modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(11.dp),
            backgroundColor = Color.White.copy(alpha = if (focused) 0.2f else if (recommended) 0.1f else 0f),
            borderColor = Color.White, borderWidth = 2.5.dp, focusedScale = 1f, focusedElevation = 0f, focusRequester = requester, bringIntoViewOnFocus = false,
            onFocusChanged = {
                focused = it
                if (it) onFocus()
            }
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.weight(25f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (recommended) Icon(Icons.Filled.Star, contentDescription = "Recommended", tint = Color.White, modifier = Modifier.size(14.dp))
                            Text(listOfNotNull(stream.sourceTag ?: stream.qualityBadge, stream.sizeLabel).joinToString("  \u00B7  "), color = Color.White, style = text(13.5f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(listOfNotNull(stream.codec, stream.audioTag).joinToString("  \u00B7  "), color = Color.White.copy(alpha = 0.84f), style = text(12.5f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(25f))
                        Box(Modifier.weight(25f)) { startNote(stream)?.let { Note(it, onWhite = false) } }
                        Text(stream.providerLabel, color = Color.White.copy(alpha = 0.74f), style = text(12f), textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(17f))
                    }
                    Text(
                        listOfNotNull(stream.releaseTitle.lineSequence().joinToString(" ").trim().ifEmpty { null }, stream.seedersLabel?.takeIf { stream.debrid != null }?.let { "$it seeders" }).joinToString("  \u00B7  "),
                        color = Color.White.copy(alpha = 0.66f), style = text(11f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp)
                    )
                }
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.padding(start = 12.dp).size(19.dp))
            }
        }
    }
}

/** A quiet round button: white while the remote is on it. */
@Composable
private fun PageButton(label: String, requester: FocusRequester, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    TvFocusSurface(
        onClick = onClick,
        modifier = modifier.height(34.dp),
        shape = RoundedCornerShape(50),
        backgroundColor = if (focused) Color.White else Color.White.copy(alpha = 0.11f),
        borderWidth = 0.dp, focusedScale = 1f, focusedElevation = 0f, focusRequester = requester, bringIntoViewOnFocus = false,
        onFocusChanged = { focused = it }
    ) { Text(label, color = if (focused) Ink else Color.White, style = text(13f), fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.align(Alignment.Center).padding(horizontal = 16.dp)) }
}

@Composable
private fun AddonAnswers(addons: List<AddonLookupRow>, most: Int) = Column(Modifier.widthIn(max = 480.dp)) {
    addons.take(most).forEach { row ->
        val color = when (row.lookup) {
            is StreamLookup.Failed -> Warn
            is StreamLookup.Ok -> Color.White
            else -> White78
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(row.name, color = Color.White, style = text(13f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(lookupText(row.lookup), color = color, style = text(13f), textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.4f))
        }
    }
    if (addons.size > most) Text("and ${addons.size - most} more", color = White78, style = text(12f), modifier = Modifier.padding(top = 4.dp))
}

/** What "How it works" (the original page) and "How sources work" say. */
@Composable
internal fun SourcesHelpDialog(onClose: () -> Unit) = SourcesDialog("How sources work", onClose) {
    listOf(
        "Each of your addons can offer its own versions of a title. The recommended one is the sharpest that should start straight away.",
        "\u201CStarts straight away\u201D means your debrid service already has the file. \u201CMay take minutes to start\u201D means it has to fetch it first.",
        "A torrent plays inside Arc TV. More seeders usually means it starts sooner and stops less."
    ).forEach { Text(it, color = Color.White.copy(alpha = 0.84f), style = text(14f, 20f), modifier = Modifier.padding(bottom = 9.dp)) }
}

@Composable
private fun SourcesDialog(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    val close = remember { FocusRequester() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        LaunchedEffect(Unit) {
            repeat(6) {
                if (runCatching { close.requestFocus() }.isSuccess) return@LaunchedEffect
                withFrameNanos { }
            }
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)), contentAlignment = Alignment.Center) {
            Column(Modifier.width(500.dp).background(Color(0xFF17171C), RoundedCornerShape(18.dp)).padding(horizontal = 26.dp, vertical = 22.dp)) {
                Text(title, color = Color.White, style = text(19f), fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(bottom = 10.dp))
                content()
                PageButton("Got it", close, onClose, Modifier.padding(top = 10.dp).align(Alignment.End))
            }
        }
    }
}
