package com.mangotv.app.ui.browse

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mangotv.app.data.provider.ProviderRegistry
import com.mangotv.app.navigation.MangoRoutes
import com.mangotv.app.ui.components.Choices

/** Movies and TV Shows in the modern layout: every genre in one line, the sort at the right, and the wall of posters. */
@Composable
internal fun TypeWall(title: String, onNavigate: (String) -> Unit, viewModel: TypeBrowseViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val fetching by viewModel.fetching.collectAsStateWithLifecycle()
    val genre by viewModel.selectedGenre.collectAsStateWithLifecycle()
    val genres by viewModel.genreOptions.collectAsStateWithLifecycle()
    val providers by ProviderRegistry.providers.collectAsStateWithLifecycle()
    var sort by rememberSaveable { mutableStateOf(CatalogSort.FEATURED) }
    val loaded = (state as? RowsBrowseUiState.Loaded)?.sections
    val items = remember(loaded, sort) { loaded.orEmpty().flatMap { it.items }.sortedFor(sort) }
    val loading = fetching || state is RowsBrowseUiState.Loading
    val noAddons = !loading && providers.isEmpty()
    val message = when {
        noAddons -> WallMessage(Icons.Filled.Extension, "No addons installed", "Install an addon to bring movies and TV shows into Arc TV.", "Browse Addons", Icons.Filled.Extension) { onNavigate(MangoRoutes.SETTINGS) }
        state is RowsBrowseUiState.Error -> WallMessage(Icons.Filled.CloudOff, "Something went wrong", (state as RowsBrowseUiState.Error).message, "Retry", Icons.Filled.Refresh, viewModel::load)
        else -> WallMessage(null, emptyBrowseMessage(title, genre))
    }
    WallPage(
        title = title,
        items = items,
        listKey = "$genre|$sort",
        sort = if (noAddons) null else Choices(CatalogSort.entries.map { it.label }, sort.ordinal) { sort = CatalogSort.entries[it] },
        tabs = if (noAddons || genres.isEmpty()) null else Choices(remember(genres) { listOf("All genres") + genres }, genres.indexOf(genre) + 1) { viewModel.selectGenre(genres.getOrNull(it - 1)) },
        onNavigate = onNavigate,
        loading = loading,
        message = message,
        onLoadMore = viewModel::loadMore
    )
}
