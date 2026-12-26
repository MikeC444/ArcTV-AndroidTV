package com.mangotv.app.ui.auth

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mangotv.app.data.model.HomeSection
import com.mangotv.app.data.recommend.RecommendConfig
import com.mangotv.app.ui.theme.MangoBackground

private const val COLUMNS = 8
private const val ROWS = 4
private val TileWidth = 124.dp
private val TileHeight = 186.dp
private val TileGap = 10.dp

/** The posters on the wall, kept while the app is open: the same ones stay up through every step of signing in, and after signing out. */
private var kept: List<String> = emptyList()

/** The posters for the wall behind the sign-in pages: the ones on Home right now ([sections]), or the ones there were. */
internal fun wallPosters(sections: List<HomeSection>?): List<String> {
    // "Picked for you" is one person's; the wall is also there after they have signed out
    if (kept.isEmpty() && sections != null) kept = mixPosters(sections.filterNot { it.id == RecommendConfig.PICKED_ROW_ID }, COLUMNS * ROWS)
    return kept
}

/** One title's poster from each row in turn, each title once. */
internal fun mixPosters(sections: List<HomeSection>, count: Int): List<String> {
    val seen = HashSet<String>()
    val out = ArrayList<String>()
    for (i in 0 until (sections.maxOfOrNull { it.items.size } ?: 0)) for (section in sections) {
        val title = section.items.getOrNull(i) ?: continue
        val poster = title.posterUrl ?: continue
        if (out.size < count && seen.add(title.id)) out += poster
    }
    return out
}

/** A tilted wall of posters, dimmed, behind the sign-in pages. Only decoration: without posters the page is plain dark. */
@Composable
internal fun PosterWall(posters: List<String>) {
    val context = LocalContext.current
    // They are dimmed: two thirds of their size on the screen is enough, and much less to keep in memory
    val pixels = with(LocalDensity.current) { (TileWidth * 0.67f).roundToPx() }
    Box(
        Modifier.fillMaxSize().clipToBounds().drawWithContent {
            drawContent()
            scale(1f, 0.9f) {
                val reach = size.width * 0.5f
                drawRect(
                    Brush.radialGradient(0f to MangoBackground.copy(alpha = 0.955f), 0.46f to MangoBackground.copy(alpha = 0.955f), 1f to MangoBackground.copy(alpha = 0.58f), center = center, radius = reach),
                    topLeft = Offset(0f, -size.height), size = Size(size.width, size.height * 3)
                )
            }
        }
    ) {
        Row(
            Modifier.fillMaxSize().wrapContentSize(unbounded = true).graphicsLayer { rotationZ = -8f },
            horizontalArrangement = Arrangement.spacedBy(TileGap)
        ) {
            repeat(COLUMNS) { column ->
                Column(Modifier.offset(y = if (column % 2 == 0) 34.dp else (-34).dp), verticalArrangement = Arrangement.spacedBy(TileGap)) {
                    repeat(ROWS) { row ->
                        // the ones in the middle are under the form and would not be seen
                        val url = if (column in 3..4 && row in 1..2) null else posters.getOrNull(row * COLUMNS + column)
                        Box(Modifier.size(TileWidth, TileHeight).clip(RoundedCornerShape(9.dp)).background(Color.White.copy(alpha = 0.035f)), contentAlignment = Alignment.Center) {
                            if (url != null) AsyncImage(
                                model = remember(url, pixels) { ImageRequest.Builder(context).data(url).bitmapConfig(Bitmap.Config.RGB_565).size(pixels, pixels * 3 / 2).crossfade(500).build() },
                                contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }
}
