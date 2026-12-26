package com.mangotv.app.ui.browse

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.streaming.SERVICE_FEATURES
import com.mangotv.app.data.streaming.TopTenState
import com.mangotv.app.data.streaming.groupHeading
import com.mangotv.app.navigation.MangoRoutes
import com.mangotv.app.ui.components.Choices
import com.mangotv.app.ui.components.ServiceLogo
import com.mangotv.app.ui.components.serviceGlow
import com.mangotv.app.ui.detail.PendingDetailCache

private class Kind(val id: String, val label: String, val everything: String, val some: String)

private val KINDS = listOf(Kind("", "All", "Everything", "titles"), Kind(ContentType.MOVIE.name, "Movies", "Movies", "movies"), Kind(ContentType.TV_SHOW.name, "TV Shows", "TV shows", "TV shows"))

/**
 * A streaming service's page in the modern layout (the web app's `ServiceWall`): its logo in its own light, All / Movies / TV Shows and the sort, the row only it
 * has (Netflix's Top 10, Disney+'s brands ...), and the wall of posters, of everything it has or of the group that was chosen in that row.
 */
@Composable
internal fun ServicePage(name: String, onNavigate: (String) -> Unit, playRoute: (Content) -> String, titles: StreamingViewModel, page: ServicePageViewModel) {
    val service = page.service
    val state by titles.uiState.collectAsStateWithLifecycle()
    val everything by titles.titles.collectAsStateWithLifecycle()
    val moreOfAll by titles.moreComing.collectAsStateWithLifecycle()
    val topTen by titles.topTen.collectAsStateWithLifecycle()
    val row by page.row.collectAsStateWithLifecycle()
    val listed by page.listed.collectAsStateWithLifecycle()
    val kindId by page.kind.collectAsStateWithLifecycle()
    val group by page.group.collectAsStateWithLifecycle()
    var sort by rememberSaveable { mutableStateOf(CatalogSort.FEATURED) }

    val kind = KINDS.firstOrNull { it.id == kindId } ?: KINDS.first()
    val chosen = groupHeading(service, name, group)
    val ranked = titles.hasTopTen && kind.id.isEmpty() // the Top 10 mixes both kinds
    val inTopTen = remember(topTen, ranked) { if (ranked) (topTen as? TopTenState.Ready)?.items.orEmpty().mapTo(HashSet()) { it.id } else emptySet() }
    val source = if (chosen != null) listed.items else everything.items
    val items = remember(source, sort, kind, inTopTen) { source.filter { (kind.id.isEmpty() || it.type.name == kind.id) && it.id !in inTopTen }.sortedFor(sort) }

    val read = if (chosen != null) listed.read else everything.read
    val failed = if (chosen != null) listed.failed else state is RowsBrowseUiState.Error
    val fetching = if (chosen != null) listed.page == 0 && !failed else state is RowsBrowseUiState.Loading
    val more = !failed && (if (chosen != null) listed.hasMore else moreOfAll && read > 0)
    val loadMore: () -> Unit = if (chosen != null) page::loadMore else titles::loadMore
    // what has been read may hold none of the chosen kind: the next lot is asked for until there is one, or no more
    val none = !fetching && items.isEmpty() && more
    LaunchedEffect(none, read, chosen, kind) { if (none) loadMore() }

    val feature = SERVICE_FEATURES[service]?.takeIf { it.kind == null || kind.id.isEmpty() || it.kind?.name == kind.id }
    fun open(content: Content) {
        val provider = content.providerId ?: return
        PendingDetailCache.stash(content)
        onNavigate(MangoRoutes.detail(provider, content.type, content.id))
    }
    val band = when {
        ranked && topTen !is TopTenState.None -> WallBand(ready = topTen is TopTenState.Ready) { door -> TopTenBand((topTen as? TopTenState.Ready)?.items, ::open, door) }
        feature != null && row !is ServiceRow.None -> WallBand(ready = row !is ServiceRow.Loading, twoDoors = row is ServiceRow.Episodes) { door ->
            FeatureBand(feature, row, serviceGlow(service), group.takeIf { chosen != null }, page::choose, ::open, onPlay = { onNavigate(playRoute(it)) }, door)
        }
        else -> null
    }
    WallPage(
        title = name,
        items = items,
        listKey = "$chosen|${kind.id}|$sort",
        sort = Choices(CatalogSort.entries.map { it.label }, sort.ordinal) { sort = CatalogSort.entries[it] },
        tabs = Choices(remember { KINDS.map { it.label } }, KINDS.indexOf(kind)) { page.show(KINDS[it].id) },
        onNavigate = onNavigate,
        loading = fetching || none,
        message = when {
            failed && chosen != null -> WallMessage(null, "Couldn't load these titles", "Check your connection and try again.", "Retry", Icons.Filled.Refresh, page::retry)
            failed -> WallMessage(null, "Something went wrong", (state as RowsBrowseUiState.Error).message, "Retry", Icons.Filled.Refresh, titles::load)
            chosen != null -> WallMessage(null, "No ${kind.some} here right now.")
            else -> WallMessage(null, "Your addons didn't return any $name ${kind.some} right now.")
        },
        onLoadMore = { if (more) loadMore() },
        top = WallTop(
            navLabel = "Home",
            glow = serviceGlow(service),
            logo = { ServiceLogo(service, name, Modifier.size(width = 210.dp, height = 56.dp)) },
            heading = chosen ?: "${kind.everything} on $name",
            band = band,
            credit = if (chosen != null) "Where to watch: JustWatch, through TMDB." else null
        ),
        more = more,
        read = read
    )
}
