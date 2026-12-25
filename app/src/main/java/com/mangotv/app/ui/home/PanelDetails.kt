package com.mangotv.app.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.WatchProgress
import com.mangotv.app.data.provider.ProviderRegistry
import com.mangotv.app.data.provider.loadDetails
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The part of a title's details an open panel shows (a series' full details can be hundreds of episodes, so those are not kept). */
data class PanelDetails(
    val logoUrl: String?,
    val backdropUrl: String?,
    val description: String?,
    val genre: String?,
    val year: Int?,
    val ageRating: String?,
    val runtimeMinutes: Int?,
    val rating: Double?,
    val seasons: Int,
    val trailerIds: List<String>
)

fun Content.toPanelDetails() = PanelDetails(
    logoUrl = logoUrl,
    backdropUrl = backdropUrl,
    description = description.takeIf { it.isNotBlank() },
    genre = genres.firstOrNull()?.name,
    year = year,
    ageRating = ageRating,
    runtimeMinutes = runtimeMinutes,
    rating = rating,
    seasons = seasons.count { it.seasonNumber > 0 },
    trailerIds = trailerIds
)

private const val KEPT = 150

// The last titles looked up, so moving back along a row asks nothing again
private val kept = object : LinkedHashMap<String, PanelDetails>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<String, PanelDetails>?) = size > KEPT
}

/** What the title's row does not say about it, asked of the addons (as its details page does) once [enabled]. Null until known, or when no addon has the title. */
@Composable
fun rememberPanelDetails(content: Content, enabled: Boolean): State<PanelDetails?> {
    val key = "${content.type.name}|${content.id}"
    return produceState(initialValue = synchronized(kept) { kept[key] }, key, enabled) {
        val providerId = content.providerId
        if (value != null || !enabled || providerId == null) return@produceState
        val found = withContext(Dispatchers.IO) { loadDetails(ProviderRegistry.activeProviders(), providerId, content.type, content.id)?.toPanelDetails() } ?: return@produceState
        synchronized(kept) { kept[key] = found }
        value = found
    }
}

/** "2h 7m", and "46m" rather than "0h 46m". */
fun shortRuntime(minutes: Int): String = if (minutes < 60) "${minutes}m" else "${minutes / 60}h ${minutes % 60}m"

/** The line under an open panel: Show or Movie, its first genre, year, seasons or runtime, and age rating, leaving out what is not known. */
fun panelFacts(content: Content, details: PanelDetails?): List<String> {
    val show = content.type == ContentType.TV_SHOW
    val seasons = max(details?.seasons ?: 0, content.seasons.count { it.seasonNumber > 0 })
    val runtime = (content.runtimeMinutes ?: details?.runtimeMinutes)?.takeIf { it > 0 }
    return listOfNotNull(
        if (show) "Show" else "Movie",
        content.genres.firstOrNull()?.name ?: details?.genre,
        (content.year ?: details?.year)?.toString(),
        if (show) seasons.takeIf { it > 0 }?.let { if (it == 1) "1 Season" else "$it Seasons" } else runtime?.let(::shortRuntime),
        content.ageRating ?: details?.ageRating
    )
}

/** "S2 E4", or null for a movie. */
fun episodeLabel(progress: WatchProgress?): String? {
    val season = progress?.seasonNumber ?: return null
    val episode = progress.episodeNumber ?: return null
    return "S$season E$episode"
}

/** The chip at the bottom right of an open panel: where you are in Continue Watching, else why it was picked for you, else its IMDb rating. */
fun panelNote(content: Content, details: PanelDetails?, continueWatching: Boolean): String? {
    if (continueWatching) {
        val progress = content.watchProgress ?: return null
        val left = (progress.durationMs - progress.positionMs).takeIf { it > 0 }?.let { "${shortRuntime(max(1, (it / 60_000.0).roundToInt()))} left" }
        return listOfNotNull(episodeLabel(progress), left).joinToString(" · ").takeIf { it.isNotEmpty() }?.let { "▶  $it" }
    }
    content.recommendReason?.let { return "👍  $it" }
    return (content.rating ?: details?.rating)?.takeIf { it > 0 }?.let { "⭐  ${imdb(it)}" }
}

fun imdb(rating: Double): String = String.format(Locale.US, "%.1f on IMDb", rating)
