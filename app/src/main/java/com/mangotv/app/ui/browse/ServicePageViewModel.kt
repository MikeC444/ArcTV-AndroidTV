package com.mangotv.app.ui.browse

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.provider.CatalogProvider
import com.mangotv.app.data.provider.ProviderRegistry
import com.mangotv.app.data.provider.blockedGenreSet
import com.mangotv.app.data.provider.isBlockedBy
import com.mangotv.app.data.streaming.GroupTitle
import com.mangotv.app.data.streaming.NewEpisode
import com.mangotv.app.data.streaming.SERVICE_FEATURES
import com.mangotv.app.data.streaming.ServiceFeature
import com.mangotv.app.data.streaming.ServiceGroupsRepository
import com.mangotv.app.data.streaming.firstDay
import com.mangotv.app.data.streaming.latestEpisodes
import com.mangotv.app.data.streaming.weekOf
import java.net.URLDecoder
import java.time.ZonedDateTime
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the row that only one service has shows. */
sealed interface ServiceRow {
    data object Loading : ServiceRow

    /** The service has no such row, or it cannot be had. */
    data object None : ServiceRow
    data object Tiles : ServiceRow
    data class Titles(val items: List<GroupTitle>) : ServiceRow
    data class Episodes(val episodes: List<NewEpisode>, val now: ZonedDateTime) : ServiceRow
}

/** The titles of a chosen group, as far as they have been read. */
data class GroupTitles(val items: List<Content> = emptyList(), val read: Int = 0, val page: Int = 0, val hasMore: Boolean = true, val failed: Boolean = false)

/**
 * What the modern page of a streaming service has beyond its list of titles ([StreamingViewModel]): what it is set to show, the service's own row and the titles
 * of the group that was chosen in it. The choices are kept while a title is open.
 */
class ServicePageViewModel @JvmOverloads constructor(
    application: Application,
    private val saved: SavedStateHandle,
    private val groups: ServiceGroupsRepository = (application as MangoTvApplication).container.serviceGroupsRepository
) : AndroidViewModel(application) {
    val service: String = URLDecoder.decode(saved.get<String>("service").orEmpty(), "UTF-8")
    private val container = (application as MangoTvApplication).container
    private val feature = SERVICE_FEATURES[service]

    val kind: StateFlow<String> = saved.getStateFlow(KIND, "")
    val group: StateFlow<String?> = saved.getStateFlow(GROUP, null)

    private val blocked = container.blockedGenresRepository.effectiveGenres.map(::blockedGenreSet).stateIn(viewModelScope, SharingStarted.Eagerly, blockedGenreSet(container.blockedGenresRepository.effectiveGenres.value))
    private val watched = container.myListRepository.items.map { items -> items.filter { it.watched }.mapTo(HashSet()) { it.id } as Set<String> }.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    private val provider = MutableStateFlow(providerOf(ProviderRegistry.activeProviders()))

    private val found = MutableStateFlow<ServiceRow>(if (feature == null) ServiceRow.None else ServiceRow.Loading)
    val row: StateFlow<ServiceRow> = combine(found, blocked, watched, ::allowed).stateIn(viewModelScope, SharingStarted.Eagerly, allowed(found.value, blocked.value, emptySet()))

    private val lists = HashMap<String, GroupTitles>()
    private val busy = HashSet<String>()
    private val _listed = MutableStateFlow(GroupTitles())
    val listed: StateFlow<GroupTitles> = combine(_listed, blocked, watched) { list, not, seen -> list.copy(items = list.items.filterNot { it.isBlockedBy(not) }.map { it.seen(seen) }) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, GroupTitles())

    init {
        viewModelScope.launch { ProviderRegistry.providers.collect { provider.value = providerOf(it) } }
        viewModelScope.launch {
            provider.collect { id ->
                if (id == null || feature == null) return@collect
                found.value = load(feature, id)
            }
        }
        viewModelScope.launch {
            combine(group, provider) { g, p -> g to p }.distinctUntilChanged().collect { (g, p) ->
                _listed.value = lists["$p|$g"] ?: GroupTitles()
                if (g != null && _listed.value.page == 0) loadMore()
            }
        }
    }

    private fun providerOf(all: List<CatalogProvider>): String? = all.firstOrNull { service in it.streamingServices() }?.id
    private fun Content.seen(ids: Set<String>) = if (id in ids) copy(watched = true) else this

    private suspend fun load(feature: ServiceFeature, provider: String): ServiceRow = when (feature) {
        // the first one's titles are fetched ahead: it opens at once, and a server that cannot list them leaves the row out
        is ServiceFeature.Tiles -> if (groups.page(service, feature.tiles.first().id, feature.kind ?: ContentType.MOVIE, 1, provider) == null) ServiceRow.None else ServiceRow.Tiles
        is ServiceFeature.Titles -> groups.page(service, feature.group, ContentType.TV_SHOW, 1, provider)?.let { ServiceRow.Titles(it.items) } ?: ServiceRow.None
        is ServiceFeature.Episodes -> {
            val now = ZonedDateTime.now()
            groups.episodes(service, firstDay(feature.week, now.toLocalDate()).toString(), provider)?.let { ServiceRow.Episodes(it, now) } ?: ServiceRow.None
        }
    }

    /** The row without the blocked genres; too little left of it is no row at all. */
    private fun allowed(row: ServiceRow, blocked: Set<String>, watched: Set<String>): ServiceRow = when (row) {
        is ServiceRow.Titles -> {
            val items = row.items.filterNot { it.content.isBlockedBy(blocked) }.take((feature as ServiceFeature.Titles).look.count).map { it.copy(content = it.content.seen(watched)) }
            if (items.size < 3) ServiceRow.None else ServiceRow.Titles(items)
        }
        is ServiceRow.Episodes -> {
            val left = row.episodes.filterNot { it.content.isBlockedBy(blocked) }
            val any = if ((feature as ServiceFeature.Episodes).week) weekOf(left, row.now).any { it.second.isNotEmpty() } else latestEpisodes(left, row.now).isNotEmpty()
            if (any) row.copy(episodes = left) else ServiceRow.None
        }
        else -> row
    }

    fun show(kind: String) {
        saved[KIND] = kind
    }

    /** Lists the titles of a group under the row, or every title again with null. */
    fun choose(group: String?) {
        saved[GROUP] = group
    }

    /** The next page of films and of series of the chosen group. */
    fun loadMore() {
        val group = group.value ?: return
        val provider = provider.value ?: return
        val key = "$provider|$group"
        val at = lists[key] ?: GroupTitles()
        if (!at.hasMore || !busy.add(key)) return
        viewModelScope.launch {
            val page = at.page + 1
            val both = coroutineScope { listOf(ContentType.MOVIE, ContentType.TV_SHOW).map { type -> async { groups.page(service, group, type, page, provider) } }.map { it.await() } }
            val next = if (both.all { it == null }) {
                if (at.page == 0) GroupTitles(failed = true) else at.copy(hasMore = false)
            } else {
                val items = (at.items + interleaveTwo(both[0]?.items.orEmpty(), both[1]?.items.orEmpty()).map { it.content }).distinctBy { it.id }
                GroupTitles(items, items.size, page, hasMore = both.any { it != null && page < it.totalPages })
            }
            busy.remove(key)
            if (next.failed) lists.remove(key) else lists[key] = next
            if (this@ServicePageViewModel.group.value == group && this@ServicePageViewModel.provider.value == provider) _listed.value = next
        }
    }

    fun retry() {
        _listed.value = GroupTitles()
        loadMore()
    }

    private companion object {
        const val KIND = "kind"
        const val GROUP = "group"
    }
}
