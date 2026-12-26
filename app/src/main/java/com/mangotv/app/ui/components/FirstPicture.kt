package com.mangotv.app.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage

private val IMDB_ID = Regex("^tt\\d+$")

/** A title's "poster", "background" or "logo" at Metahub, which has them for most titles with an IMDb id; null for any other id. */
internal fun metahub(kind: String, id: String): String? = if (IMDB_ID.matches(id)) "https://images.metahub.space/$kind/medium/$id/img" else null

/** The first of [sources] that loads, or [fallback] when none does. [onReady] is told once either is there; the picture then does not fade in by itself, as whoever asks shows it. */
@Composable
internal fun BoxScope.FirstPicture(sources: List<String?>, description: String?, modifier: Modifier, contentScale: ContentScale, alignment: Alignment, opaque: Boolean, onReady: (() -> Unit)? = null, fallback: @Composable BoxScope.() -> Unit = {}) {
    val urls = remember(sources) { sources.filterNot { it.isNullOrBlank() }.distinct() }
    var failed by remember(urls) { mutableIntStateOf(0) }
    val url = urls.getOrNull(failed)
    if (url == null) {
        fallback()
        if (onReady != null) LaunchedEffect(urls) { onReady() }
        return
    }
    AsyncImage(
        model = if (opaque) rememberOpaqueImageRequest(url, fades = onReady == null) else url,
        contentDescription = description,
        contentScale = contentScale,
        alignment = alignment,
        onSuccess = onReady?.let { ready -> { _ -> ready() } },
        onError = { failed++ },
        modifier = modifier
    )
}
