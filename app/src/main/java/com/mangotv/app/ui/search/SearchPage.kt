package com.mangotv.app.ui.search

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.provider.StreamingService
import com.mangotv.app.data.search.SearchSection
import com.mangotv.app.data.search.inOneList
import com.mangotv.app.navigation.MangoRoutes
import com.mangotv.app.navigation.routeForNavLabel
import com.mangotv.app.ui.browse.WallHeading
import com.mangotv.app.ui.components.FilterPill
import com.mangotv.app.ui.components.LocalCardActionsMenu
import com.mangotv.app.ui.components.WideTile
import com.mangotv.app.ui.components.WideTileCorner
import com.mangotv.app.ui.components.limitVerticalKeyRepeat
import com.mangotv.app.ui.detail.PendingDetailCache
import com.mangotv.app.ui.detail.onArrows
import com.mangotv.app.ui.home.TopNavBar
import com.mangotv.app.ui.home.glideToStart
import com.mangotv.app.ui.theme.ErrorCoral
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.MangoMotion
import com.mangotv.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch

private val SideWidth = 236.dp
private val SideGap = 28.dp
private const val ACROSS = 3
private val TileGap = 11.dp

/** How many names of the results are listed, and how many of the last searches. */
private const val NAMES = 10
private const val RECENTS = 5

/** What scrolls disappears under the top bar from here up. */
private val BandHeight = 61.dp
private val BandFade = 6.dp

/** One line of the part at the right. The remote only goes to pictures and buttons. */
private sealed interface PaneRow {
    val key: String

    class Heading(override val key: String, val text: String, val aside: String? = null) : PaneRow
    class Tiles(override val key: String, val titles: List<Content>) : PaneRow
    class Button(override val key: String, val label: String, val onClick: () -> Unit) : PaneRow
    class Line(override val key: String, val text: String, val alarm: Boolean = false) : PaneRow
    class Nothing(val query: String) : PaneRow { override val key = "nothing" }
    class Grey(override val key: String) : PaneRow
}

private val PaneRow.spots: List<String>
    get() = when (this) {
        is PaneRow.Tiles -> titles.map { it.id }
        is PaneRow.Button -> listOf(key)
        else -> emptyList()
    }

private enum class Part { BAR, SIDE, PANE }

@Composable
internal fun SearchPage(viewModel: SearchViewModel, onNavigate: (String) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val recents by viewModel.recents.collectAsStateWithLifecycle()
    val services by viewModel.services.collectAsStateWithLifecycle()
    val ideas by viewModel.ideas.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.loadIdeas() }
    SearchPageContent(
        state, recents, services, ideas, onNavigate,
        onType = viewModel::onQueryChanged, onSubmit = viewModel::submit, onRemember = viewModel::rememberSearch, onRemoveRecent = viewModel::removeRecent, onClearRecents = viewModel::clearRecents
    )
}

/**
 * Search in the modern layout (the web app's `Search.tsx` on a wide screen): at the left the field with a list under it, at the right a wall of landscape
 * pictures. Before anything is typed the list has the last searches and the streaming services, and the wall what is popular; then the names of the first
 * results, and all of them. A name and its picture light up together.
 *
 * With the remote: OK on the field opens the keyboard; down goes to the list, right to the pictures (from a name, to its own), left back to where it came from.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SearchPageContent(
    state: SearchUiState,
    recents: List<String>,
    services: List<StreamingService>,
    /** Null while they are fetched. */
    ideas: SearchIdeas?,
    onNavigate: (String) -> Unit,
    onType: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onRemember: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecents: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val cardMenu = LocalCardActionsMenu.current
    val nav = remember { FocusRequester() }
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }

    val results = state as? SearchUiState.Results
    val sections = remember(results) {
        if (results == null) emptyList()
        else results.service?.sections ?: listOf(SearchSection("Movies & TV Shows", inOneList(results.query, listOf(results.anime, results.movies, results.tvShows))))
    }
    val found = remember(sections) { sections.flatMap { it.items } }
    val names = remember(found) { found.take(NAMES) }
    val starting = state !is SearchUiState.Results && state !is SearchUiState.Searching

    fun open(title: Content) {
        val provider = title.providerId ?: return
        // opening a result makes this a search worth remembering
        if (found.isNotEmpty()) onRemember(text.text)
        PendingDetailCache.stash(title)
        onNavigate(MangoRoutes.detail(provider, title.type, title.id))
    }

    // ── what is at the right ──
    val rows = remember(state, sections, ideas) {
        buildList {
            fun wall(name: String, title: String, titles: List<Content>, aside: String? = null) {
                add(PaneRow.Heading("${name}_heading", title, aside))
                titles.chunked(ACROSS).forEachIndexed { index, line -> add(PaneRow.Tiles("${name}_$index", line)) }
            }
            when (state) {
                is SearchUiState.Results -> {
                    val still = "Still checking other addons\u2026".takeIf { state.loading }
                    state.service?.note?.let { add(PaneRow.Line("note", it)) }
                    sections.forEachIndexed { index, section -> wall("found$index", section.title, section.items, still.takeIf { index == 0 }) }
                    state.service?.let { service ->
                        if (service.hasPage) add(PaneRow.Button("service_page", "See everything on ${service.name}") { onNavigate(MangoRoutes.streaming(service.id)) })
                        service.credit?.let { add(PaneRow.Line("credit", it)) }
                    }
                    if (state.service == null && state.anime.isEmpty() && state.animeAsked > 0 && state.animeDone) {
                        add(PaneRow.Heading("anime_heading", "Anime"))
                        add(PaneRow.Line("anime", if (state.animeFailed >= state.animeAsked) "Your anime addons didn't answer. Try again in a moment." else "No anime matched \"${state.query}\" in your anime addons."))
                    }
                }
                SearchUiState.Searching -> {
                    add(PaneRow.Heading("searching", "Searching\u2026"))
                    repeat(3) { add(PaneRow.Grey("grey_$it")) }
                }
                is SearchUiState.Error -> add(PaneRow.Line("error", state.message, alarm = true))
                is SearchUiState.NoResults -> add(PaneRow.Nothing(state.query))
                SearchUiState.Idle -> Unit
            }
            if (state is SearchUiState.Idle || state is SearchUiState.NoResults) {
                if (ideas == null) {
                    add(PaneRow.Heading("ideas_heading", "Popular right now"))
                    repeat(3) { add(PaneRow.Grey("grey_$it")) }
                } else if (ideas.items.isNotEmpty()) wall("ideas", ideas.title, ideas.items)
            }
        }
    }
    val rowsNow by rememberUpdatedState(rows)
    fun rowOf(spot: String) = rowsNow.indexOfFirst { spot in it.spots }
    fun nextRow(from: Int, step: Int): Int? = generateSequence(from + step) { it + step }.takeWhile { it in rowsNow.indices }.firstOrNull { rowsNow[it].spots.isNotEmpty() }

    // ── where the remote is ──
    var part by remember { mutableStateOf(Part.SIDE) }
    /** The page was left from a picture at the right. */
    var atRight by rememberSaveable { mutableStateOf(false) }
    var spot by rememberSaveable { mutableStateOf<String?>(null) }
    var sideSpot by rememberSaveable { mutableStateOf(FIELD) }
    /** The picture the remote is really on now; null between two of them. */
    val onSpot = remember { mutableStateOf<String?>(null) }
    /** The title pointed at, by its picture or its name. */
    val pointed = remember { mutableStateOf<String?>(null) }
    var asked by remember { mutableStateOf<String?>(null) }
    val paneFocus = remember { FocusRequester() }
    /** The line at the right that is to be in sight. */
    var row by remember { mutableStateOf<Int?>(null) }
    val side = remember { SideFocus() }

    suspend fun toSpot(id: String) {
        val at = rowOf(id)
        if (at < 0) return
        asked = id
        if (list.layoutInfo.visibleItemsInfo.none { it.index == at }) list.scrollToItem((at - 1).coerceAtLeast(0))
        repeat(6) {
            withFrameNanos { }
            if (runCatching { paneFocus.requestFocus() }.isSuccess) return
        }
    }
    fun go(id: String?) {
        if (id != null) scope.launch { toSpot(id) }
    }
    fun goInto(at: Int?, column: Int = 0) = go(at?.let { rowsNow[it].spots.run { getOrNull(column.coerceAtMost(lastIndex)) } })
    fun toPane(from: String?) {
        val named = from?.removePrefix(NAME)?.takeIf { from.startsWith(NAME) }
        go(listOfNotNull(named, spot).firstOrNull { rowOf(it) >= 0 } ?: nextRow(-1, 1)?.let { rowsNow[it].spots.first() })
    }
    fun toSide(entry: String) {
        scope.launch { side.go(entry) }
    }

    // ── the list at the left ──
    val entries = remember(names, starting, recents, services) {
        if (!starting) names.map { title ->
            val twice = names.any { it !== title && it.title.equals(title.title, ignoreCase = true) }
            SideEntry(NAME + title.id, title.title, SideKind.NAME, aside = title.year?.toString()?.takeIf { twice }, titleId = title.id) { open(title) }
        } else buildList {
            recents.take(RECENTS).forEach { term ->
                add(SideEntry("recent:$term", term, SideKind.RECENT, onHold = { onRemoveRecent(term) }) {
                    // the list is about to be another one
                    toSide(FIELD)
                    text = TextFieldValue(term, TextRange(term.length))
                    onSubmit(term)
                })
            }
            if (recents.isNotEmpty()) add(SideEntry("forget", "Clear recent searches", SideKind.FORGET) { onClearRecents() })
            services.forEach { add(SideEntry("service:${it.id}", it.name, SideKind.SERVICE) { onNavigate(MangoRoutes.streaming(it.id)) }) }
        }
    }
    val entriesNow by rememberUpdatedState(entries)

    LaunchedEffect(Unit) {
        val before = spot
        if (atRight && before != null && rowOf(before) >= 0) toSpot(before) else side.go(if (entriesNow.any { it.key == sideSpot }) sideSpot else FIELD)
    }
    // What the remote was on went away, or moved to another line: it goes along, or to what is in its place. (Compose has by then put it on the top bar, so what
    // counts is where it was when this was composed.)
    val partThen = Snapshot.withoutReadObservation { part }
    LaunchedEffect(rows) {
        if (partThen != Part.PANE || cardMenu.target != null) return@LaunchedEffect
        withFrameNanos { }
        val at = spot
        if (at != null && onSpot.value == at && rowOf(at) >= 0) {
            row = rowOf(at)
            return@LaunchedEffect
        }
        if (at != null && rowOf(at) >= 0) toSpot(at) else nextRow(-1, 1)?.let { toSpot(rowsNow[it].spots.first()) } ?: side.go(FIELD)
    }
    LaunchedEffect(entries) {
        val at = sideSpot
        if (partThen != Part.SIDE || at == FIELD || at == CLEAR || entries.any { it.key == at }) return@LaunchedEffect
        withFrameNanos { }
        side.go(entries.getOrNull(side.index.coerceAtMost(entries.lastIndex))?.key ?: FIELD)
    }
    // Another search: its results from the top, and right goes to the first of them
    LaunchedEffect(results?.query, state is SearchUiState.Idle) {
        if (partThen == Part.PANE || atRight) return@LaunchedEffect
        row = null
        spot = null
        list.scrollToItem(0)
    }
    // The line over the one with the remote stays in sight, so it is clear that there is more that way
    LaunchedEffect(row) {
        val at = row ?: return@LaunchedEffect
        if (at <= (nextRow(-1, 1) ?: 0)) list.animateScrollToItem(0) else list.glideToStart(at - 1)
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(MangoBackground).limitVerticalKeyRepeat()) {
        val paneWidth = maxWidth - MangoDimens.ScreenPaddingHorizontal * 2 - SideWidth - SideGap
        val tileHeight = (paneWidth - TileGap * (ACROSS - 1)) / ACROSS * 9 / 16
        // Everything is moved by the page alone
        CompositionLocalProvider(LocalBringIntoViewSpec provides MangoMotion.DisabledBringIntoViewSpec) {
            LazyColumn(
                state = list,
                contentPadding = PaddingValues(top = MangoDimens.NavBarHeight, bottom = 26.dp),
                modifier = Modifier.align(Alignment.TopEnd).padding(end = MangoDimens.ScreenPaddingHorizontal - 8.dp).width(paneWidth + 16.dp).fillMaxHeight()
            ) {
                val inside = Modifier.padding(horizontal = 8.dp).fillMaxWidth() // (room for the one that grows)
                itemsIndexed(rows, key = { _, line -> line.key }) { index, line ->
                    when (line) {
                        is PaneRow.Heading -> Row(inside, verticalAlignment = Alignment.Bottom) {
                            WallHeading(line.text, above = if (index == 0) 10.dp else 16.dp)
                            line.aside?.let { Text(it, color = TextSecondary, style = small(), maxLines = 1, modifier = Modifier.padding(start = 12.dp, bottom = 10.dp)) }
                        }
                        is PaneRow.Line -> Text(line.text, color = if (line.alarm) ErrorCoral else TextSecondary, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp), modifier = inside.padding(top = if (index == 0) 12.dp else 4.dp, bottom = 8.dp))
                        is PaneRow.Nothing -> Row(inside.padding(top = 12.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Icon(Icons.Filled.SearchOff, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(38.dp))
                            Column {
                                Text("No results", color = Color.White, style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp), fontWeight = FontWeight.ExtraBold)
                                Text("Nothing found for \"${line.query}\". Try a different search.", color = TextSecondary, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp))
                            }
                        }
                        // still ones: many shimmering boxes at once stalled a Fire TV
                        is PaneRow.Grey -> Row(inside.padding(bottom = TileGap), horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                            repeat(ACROSS) { Box(Modifier.weight(1f).height(tileHeight).background(Color.White.copy(alpha = 0.09f), RoundedCornerShape(WideTileCorner))) }
                        }
                        is PaneRow.Button -> Box(inside.padding(vertical = 8.dp)) {
                            FilterPill(
                                label = line.label, selected = false, onClick = line.onClick,
                                modifier = Modifier.then(if (asked == line.key) Modifier.focusRequester(paneFocus) else Modifier)
                                    .onFocusChanged {
                                        if (it.hasFocus) {
                                            part = Part.PANE
                                            atRight = true
                                            spot = line.key
                                            row = index
                                        }
                                        onSpot.value = if (it.hasFocus) line.key else onSpot.value.takeIf { key -> key != line.key }
                                    }
                                    .onArrows(up = { goInto(nextRow(index, -1)) }, down = { goInto(nextRow(index, 1)) }, left = { toSide(side.last(entriesNow)) }, right = {})
                            )
                        }
                        is PaneRow.Tiles -> Row(inside.padding(bottom = TileGap), horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                            val above = nextRow(index, -1)
                            val below = nextRow(index, 1)
                            // the picture right over or under it can be found by its place alone
                            fun near(at: Int?, column: Int) = at != null && kotlin.math.abs(at - index) == 1 && column < rows[at].spots.size && rows[at] is PaneRow.Tiles
                            line.titles.forEachIndexed { column, title ->
                                key(title.id) {
                                    val lit by remember { derivedStateOf { pointed.value == title.id } }
                                    WideTile(
                                        content = title,
                                        onClick = { open(title) },
                                        lit = lit,
                                        onFocusChanged = {
                                            if (it) {
                                                part = Part.PANE
                                                atRight = true
                                                spot = title.id
                                                onSpot.value = title.id
                                                pointed.value = title.id
                                                row = index
                                            } else {
                                                if (onSpot.value == title.id) onSpot.value = null
                                                if (pointed.value == title.id) pointed.value = null
                                            }
                                        },
                                        modifier = Modifier.weight(1f).height(tileHeight).then(if (asked == title.id) Modifier.focusRequester(paneFocus) else Modifier).onArrows(
                                            up = if (near(above, column)) null else ({ if (above == null) runCatching { nav.requestFocus() } else goInto(above, column) }),
                                            down = if (near(below, column)) null else ({ goInto(below, column) }),
                                            left = if (column > 0) null else ({ toSide(entriesNow.find { it.titleId == title.id }?.key ?: side.last(entriesNow)) }),
                                            right = if (column == line.titles.lastIndex) ({}) else null
                                        )
                                    )
                                }
                            }
                            repeat(ACROSS - line.titles.size) { Box(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            SearchSide(
                text = text,
                onText = {
                    val typed = it.text != text.text
                    text = it
                    if (typed) onType(it.text)
                },
                onSubmit = { onSubmit(text.text) },
                entries = entries,
                focus = side,
                pointed = pointed,
                onFocus = { key, titleId ->
                    part = Part.SIDE
                    atRight = false
                    sideSpot = key
                    pointed.value = titleId
                    row = titleId?.let { rowOf(it) }?.takeIf { it >= 0 } ?: nextRow(-1, 1) ?: 0
                },
                onUp = { runCatching { nav.requestFocus() } },
                onRight = { toPane(sideSpot) },
                modifier = Modifier.padding(start = MangoDimens.ScreenPaddingHorizontal, top = MangoDimens.NavBarHeight).width(SideWidth).fillMaxHeight()
            )
        }
        // what scrolls goes under the top bar
        Box(
            Modifier.align(Alignment.TopEnd).width(paneWidth + MangoDimens.ScreenPaddingHorizontal + 8.dp).height(BandHeight + BandFade).drawBehind {
                if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) return@drawBehind
                drawRect(Brush.verticalGradient(BandHeight / (BandHeight + BandFade) to MangoBackground, 1f to MangoBackground.copy(alpha = 0f)))
            }
        )
        TopNavBar(
            transparentBackground = true,
            modifier = Modifier.align(Alignment.TopCenter).onFocusChanged {
                if (it.hasFocus) {
                    part = Part.BAR
                    pointed.value = null
                }
            },
            selectedLabel = "Search",
            selectedItemFocusRequester = nav,
            contentFocusRequester = side.of(FIELD),
            onItemClick = { label -> routeForNavLabel(label)?.let(onNavigate) },
            onNavigateDown = { toSide(FIELD) }
        )
    }
}

@Composable
internal fun small() = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp, lineHeight = 15.sp)
