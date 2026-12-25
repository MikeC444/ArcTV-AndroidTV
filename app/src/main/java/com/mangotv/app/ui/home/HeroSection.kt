package com.mangotv.app.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import com.mangotv.app.R
import com.mangotv.app.ui.theme.MangoSurface
import kotlin.math.roundToInt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.widget.Toast
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import coil.compose.AsyncImage
import coil.imageLoader
import android.graphics.Bitmap
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.mangotv.app.data.trailer.TrailerLauncher
import coil.compose.AsyncImagePainter
import com.mangotv.app.data.model.Content
import com.mangotv.app.ui.components.HeroIconButton
import com.mangotv.app.ui.components.MangoButton
import com.mangotv.app.ui.components.MangoButtonStyle
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoMotion
import com.mangotv.app.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import androidx.compose.ui.focus.FocusRequester

private const val HERO_ROTATE_MILLIS = 9000L

private val HeroTextShadow = Shadow(
    color = Color.Black.copy(alpha = 0.85f),
    offset = Offset(0f, 2f),
    blurRadius = 10f
)

private val HeroCorner = 18.dp
private val HeroShape = RoundedCornerShape(HeroCorner)

private const val HERO_FIRST_IMAGES = 4
private const val HERO_REST_DELAY_MS = 2_500L

/**
 * The featured title: one large rounded card that changes title by itself. At rest it shows only the title and a line of facts. While the remote is on it, it gets a
 * white outline and opens: the title glides up and the description and the buttons appear under it, and it waits on that title until the remote leaves.
 */
@Composable
fun HeroSection(
    items: List<Content>,
    // The card's own size: Home works it out so that the streaming tiles under it are in view
    width: Dp,
    height: Dp,
    playFocusRequester: FocusRequester,
    onPlay: (Content) -> Unit,
    onAddToList: (Content) -> Unit,
    onMoreInfo: (Content) -> Unit,
    modifier: Modifier = Modifier,
    // Looks up a title's trailer for the Trailer button beside Play; null leaves the button out.
    findTrailer: (suspend (Content) -> String?)? = null,
    navUpFocusRequester: FocusRequester? = null,
    onNavigateUpPastHero: () -> Unit = {},
    onNavigateDownFromHero: () -> Unit = {},
    savedIds: Set<String> = emptySet(),
    // The colour of the title on show's artwork (null when it has none), for the soft light Home casts from the hero's lower edge onto the rows
    onBackdropColor: (Color?) -> Unit = {}
) {
    if (items.isEmpty()) return

    var index by remember { mutableIntStateOf(0) }
    val current = items[index % items.size]
    val context = LocalContext.current

    LaunchedEffect(current.backdropUrl) {
        val url = current.backdropUrl
        onBackdropColor(if (url == null) null else backdropWashColor(context, url))
    }

    // Fetch every picture the hero will show now, in rotation order, so each slide appears instantly instead of
    // loading as it arrives. Only warms Coil's caches; nothing is drawn from here.
    LaunchedEffect(items) {
        val imageLoader = context.imageLoader
        val images = heroImages(items)
        // Only the download is wanted from these (the slides ahead are decoded properly by the effect below), so each is decoded no bigger than the
        // screen and kept out of the memory cache. With no size Coil decoded every one at its full original size, and the hero asks for the biggest size an
        // addon has (a TMDB "original" is often 3840 x 2160, 16 MB decoded): about twenty of those at once filled the memory the rows need.
        val screen = context.resources.displayMetrics
        fun warm(image: HeroImage) = ImageRequest.Builder(context)
            .data(image.url)
            .size(screen.widthPixels, screen.heightPixels)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        // The first slides straight away; the rest after a pause, so on a cold boot they don't compete with the
        // first slide and the poster rows for the same connection.
        images.take(HERO_FIRST_IMAGES).forEach { image -> imageLoader.enqueue(warm(image)) }
        delay(HERO_REST_DELAY_MS)
        images.drop(HERO_FIRST_IMAGES).forEach { image -> imageLoader.enqueue(warm(image)) }
    }

    // Trailer lookups, once per title as its slide comes round: a key present means "looked up", whatever the answer
    // (null = no trailer found). A looked-up title is never asked again while the hero is on screen.
    val trailers = remember { mutableStateMapOf<String, String?>() }
    LaunchedEffect(current.id) {
        if (findTrailer != null && !trailers.containsKey(current.id)) {
            trailers[current.id] = findTrailer(current)
        }
    }

    // The remote is on the card (on one of its buttons): it is open, and stays on this title
    var open by remember { mutableStateOf(false) }

    LaunchedEffect(items, open) {
        if (items.size <= 1 || open) return@LaunchedEffect
        while (true) {
            delay(HERO_ROTATE_MILLIS)
            index = (index + 1) % items.size
        }
    }

    val widthPx = with(LocalDensity.current) { width.roundToPx() }
    val heightPx = with(LocalDensity.current) { height.roundToPx() }

    // Decode the next two slides' pictures NOW, into Coil's memory cache, with exactly the request the slide will use (same size and bitmap
    // format, so it is a cache hit): until now only the download was warmed, so every slide change decoded a full-screen picture just as the
    // slide started -- the picture popped in late and the slide stuttered. Two ahead, not all of them, to keep the memory cache for the rows.
    LaunchedEffect(index, items) {
        if (items.size <= 1) return@LaunchedEffect
        val imageLoader = context.imageLoader
        for (ahead in 1..2) {
            val url = items[(index + ahead) % items.size].backdropUrl ?: continue
            imageLoader.enqueue(heroBackdropRequest(context, sharpBackdrop(url) ?: url, widthPx, heightPx))
        }
    }
    val openness = animateFloatAsState(if (open) 1f else 0f, tween(380, easing = MangoMotion.StandardEasing), label = "heroOpen")

    Box(
        modifier = modifier
            .size(width, height)
            .onFocusChanged { open = it.hasFocus }
            .clip(HeroShape)
            .background(MangoSurface)
            .drawWithContent {
                drawContent()
                val line = 2.dp.toPx()
                drawRoundRect(
                    color = Color.White,
                    alpha = 0.85f * openness.value,
                    topLeft = Offset(line / 2f, line / 2f),
                    size = Size(size.width - line, size.height - line),
                    cornerRadius = CornerRadius(HeroCorner.toPx() - line / 2f),
                    style = Stroke(line)
                )
            }
    ) {
        // Each title is a slide: the next one slides in from the right as the old one slides out to the left (as on
        // the web). Keyed by id, not by the Content itself: a watched-flag refresh hands the hero an equal-looking copy
        // of the same title, which must not replay the slide.
        AnimatedContent(
            targetState = current.id,
            transitionSpec = { heroSlideTransition(widthPx) },
            label = "heroBackdrop",
            modifier = Modifier.matchParentSize()
        ) { id ->
            // The slow zoom only runs while the slide is settled: not while it slides in or out (two large pictures zooming and
            // sliding together was too much for a Fire TV), and the outgoing one just stays as it was.
            val settled = transition.currentState == EnterExitState.Visible && transition.targetState == EnterExitState.Visible
            KenBurnsBackdrop(
                url = (items.firstOrNull { it.id == id } ?: current).backdropUrl,
                zoom = settled,
                widthPx = widthPx,
                heightPx = heightPx
            )
        }

        // Shade for the writing: a corner of it at the bottom left, darker while the card is open, and a little along the bottom and the top
        Box(
            modifier = Modifier.matchParentSize().drawBehind {
                drawRect(
                    Brush.radialGradient(
                        0f to MangoBackground.copy(alpha = 0.9f), 0.5f to MangoBackground.copy(alpha = 0.55f), 1f to Color.Transparent,
                        center = Offset(0f, size.height), radius = size.width * 0.72f
                    ),
                    alpha = 0.65f + 0.35f * openness.value
                )
                drawRect(Brush.verticalGradient(0f to MangoBackground.copy(alpha = 0.3f), 0.2f to Color.Transparent, 0.55f to Color.Transparent, 1f to MangoBackground.copy(alpha = 0.6f)))
            }
        )

        Image(painterResource(R.drawable.arc_mark), contentDescription = null, modifier = Modifier.align(Alignment.TopStart).padding(start = 24.dp, top = 20.dp).size(28.dp))

        // Which title this is, out of how many. Only shown, not focusable: the card changes by itself, and a focus stop here would sit in the
        // way of the remote moving between the buttons and the rows below.
        if (items.size > 1) {
            HeroPageDots(count = items.size, selected = index % items.size, modifier = Modifier.align(Alignment.TopEnd).padding(end = 24.dp, top = 24.dp))
        }

        Row(Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            current.genres.firstOrNull()?.let { HomeChip("\uD83C\uDF7F  In the mood for ${it.name}?") }
            current.rating?.takeIf { it > 0 }?.let { HomeChip("\u2B50  ${imdb(it)}") }
        }

        Column(modifier = Modifier.align(Alignment.BottomStart).padding(start = 30.dp, end = 30.dp, bottom = 22.dp)) {
            // The title and its facts slide with the picture; the buttons below stay where they are, so
            // the remote's focus is never disturbed by the rotation. Same slide as the backdrop, in step with it.
            AnimatedContent(
                targetState = current.id,
                transitionSpec = { heroSlideTransition(widthPx) },
                contentAlignment = Alignment.BottomStart,
                label = "heroText"
            ) { id ->
                val item = items.firstOrNull { it.id == id } ?: current
                Column {
                    // The addon's clearlogo (the title in its own lettering) when it has one, else the name in plain text. In a box of a
                    // fixed size, so every logo has the same footprint whatever its picture's proportions.
                    if (item.logoUrl != null) {
                        AsyncImage(
                            model = item.logoUrl,
                            contentDescription = item.title,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.BottomStart,
                            modifier = Modifier.size(width = 300.dp, height = 84.dp)
                        )
                    } else {
                        Text(
                            text = item.title,
                            color = TextPrimary,
                            style = MaterialTheme.typography.displayMedium.copy(shadow = HeroTextShadow),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = width * 0.6f)
                        )
                    }
                    Spacer(Modifier.height(if (item.logoUrl != null) 3.dp else 12.dp)) // most logos have some room of their own around them
                    Text(
                        text = panelFacts(item, null).joinToString("  \u2022  "),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, lineHeight = 18.sp, shadow = HeroTextShadow),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            // The part that opens. It is always there, so the remote can go straight to Play, but it takes up no room until the card is open: the title
            // above it then glides up. Its height is only read while laying out, so nothing is recomposed on the way.
            Column(
                modifier = Modifier
                    .graphicsLayer {
                        alpha = openness.value
                        clip = openness.value < 1f // never while open: a focused button is a little larger than its place
                    }
                    .layout { measurable, constraints ->
                        val child = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                        val room = (child.height * openness.value).roundToInt()
                        // Folded away upwards, not downwards: hanging below the card, the unseen Play button was what the remote's DOWN found from the tiles
                        layout(child.width, room) { child.place(0, room - child.height) }
                    }
            ) {
            if (current.description.isNotBlank()) {
                Text(
                    text = current.description,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.5.sp, lineHeight = 19.sp, shadow = HeroTextShadow),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 12.dp).widthIn(max = width * 0.46f)
                )
            }
            Spacer(Modifier.height(18.dp))

            // Handling UP here (imperatively) rather than only through
            // focusProperties/focusUp: that mechanism points at a
            // FocusRequester, and if it ever targeted something inside the
            // lazily-composed list that's been scrolled far enough to be
            // disposed, using it throws. This scroll-then-focus path only
            // ever targets the always-composed nav bar overlay, so it can't
            // hit that. focusUp below still points at navUpFocusRequester
            // as a harmless fallback in case this doesn't consume the event.
            Row(
                modifier = Modifier.onPreviewKeyEvent { event ->
                    when {
                        // Consume BOTH the KeyDown and KeyUp phases of UP —
                        // leaving KeyUp unconsumed let it fall through to
                        // Compose's default focus-move handling (which
                        // appears to run its own scroll-into-view
                        // independent of bringIntoViewOnFocus), causing a
                        // second unwanted scroll after the imperative one
                        // below already ran on KeyDown.
                        event.key == Key.DirectionUp -> {
                            if (event.type == KeyEventType.KeyDown) {
                                onNavigateUpPastHero()
                            }
                            true
                        }
                        // DOWN is intentionally NOT consumed: moving from
                        // the hero into the first content row is supposed
                        // to scroll (that's the one legitimate case), so
                        // default focus-move handling is left to do it.
                        // This only flags that the hero/nav "must stay
                        // static" region is being left, so HomeContent's
                        // watchdog stops correcting the list back to (0, 0).
                        event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown -> {
                            onNavigateDownFromHero()
                            false
                        }
                        else -> false
                    }
                }
            ) {
                // bringIntoViewOnFocus = false on all of them: the card is always fully in view while the remote is on it (Home sees to that)
                MangoButton(
                    text = "Play",
                    icon = Icons.Filled.PlayArrow,
                    onClick = { onPlay(current) },
                    style = MangoButtonStyle.LIGHT,
                    compact = true,
                    focusRequester = playFocusRequester,
                    focusUp = navUpFocusRequester,
                    bringIntoViewOnFocus = false
                )
                Spacer(Modifier.width(12.dp))
                MangoButton(
                    text = "More Info",
                    icon = Icons.Filled.Info,
                    onClick = { onMoreInfo(current) },
                    style = MangoButtonStyle.GLASS,
                    pill = true,
                    compact = true,
                    focusUp = navUpFocusRequester,
                    bringIntoViewOnFocus = false
                )
                if (findTrailer != null) {
                    Spacer(Modifier.width(12.dp))
                    val trailerId = trailers[current.id]
                    val lookedUp = trailers.containsKey(current.id)
                    // Dimmed (but still focusable, so the remote can land on it) until a trailer is found; pressing it
                    // then says why nothing opened.
                    MangoButton(
                        text = "Trailer",
                        icon = Icons.Filled.Theaters,
                        onClick = {
                            when {
                                trailerId != null -> TrailerLauncher.launch(context, trailerId)
                                !lookedUp -> Toast.makeText(context, "Looking for a trailer\u2026", Toast.LENGTH_SHORT).show()
                                else -> Toast.makeText(context, "No trailer found for this title", Toast.LENGTH_SHORT).show()
                            }
                        },
                        style = MangoButtonStyle.GLASS,
                        pill = true,
                        compact = true,
                        focusUp = navUpFocusRequester,
                        bringIntoViewOnFocus = false,
                        dimmed = trailerId == null
                    )
                }
                Spacer(Modifier.width(12.dp))
                val isSaved = current.id in savedIds
                HeroIconButton(
                    icon = if (isSaved) Icons.Filled.Check else Icons.Filled.Add,
                    contentDescription = if (isSaved) "Remove from My List" else "Add to My List",
                    onClick = { onAddToList(current) },
                    compact = true,
                    focusUp = navUpFocusRequester
                )
            }
            }
        }
    }
}

/** One dot per hero title; the [selected] one is a longer, brighter pill. The change between them animates. */
@Composable
private fun HeroPageDots(count: Int, selected: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { dotIndex ->
            val isSelected = dotIndex == selected
            val width by animateDpAsState(
                targetValue = if (isSelected) 20.dp else 6.dp,
                animationSpec = tween(durationMillis = MangoMotion.MediumMillis),
                label = "heroDotWidth"
            )
            Box(
                modifier = Modifier
                    .size(width = width, height = 6.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) Color.White else Color.White.copy(alpha = 0.4f))
            )
        }
    }
}

/**
 * The next title slides in from the right while the old one slides out to the left, [screenWidthPx] each, in step. A gentle ease-in-out over
 * 750 ms: the old curve (very fast start, very long tail) moved the pictures a long way in the first few frames, which on a Fire TV that drops a
 * few frames reads as a jolt; this one starts and ends softly and covers the same distance more evenly.
 */
private fun heroSlideTransition(screenWidthPx: Int): ContentTransform {
    val spec = tween<IntOffset>(durationMillis = HERO_SLIDE_MILLIS, easing = HeroSlideEasing)
    // `using` only exists inside the transition scope, so the size behaviour is passed to the constructor instead.
    return ContentTransform(
        targetContentEnter = slideInHorizontally(animationSpec = spec) { screenWidthPx },
        initialContentExit = slideOutHorizontally(animationSpec = spec) { -screenWidthPx },
        sizeTransform = SizeTransform(clip = false)
    )
}

private const val HERO_SLIDE_MILLIS = 750
private val HeroSlideEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

/** The one request both the warm-up and the slide use, so the picture is already decoded (same key) when the slide starts. */
private fun heroBackdropRequest(context: android.content.Context, url: String?, widthPx: Int, heightPx: Int): ImageRequest =
    ImageRequest.Builder(context)
        .data(url)
        .bitmapConfig(Bitmap.Config.RGB_565)
        .size(widthPx, heightPx)
        .build()

@Composable
private fun KenBurnsBackdrop(url: String?, zoom: Boolean, widthPx: Int, heightPx: Int, modifier: Modifier = Modifier) {
    // The backdrop shows nothing until it loads (no placeholder), so zooming it before then is pointless and, now that Home can paint from
    // cache the instant the app opens, a per-frame transform competing with every other loading row image on a cold boot. It starts from 1x
    // each time a slide settles and zooms slowly over the slide's whole time on screen (it used to bounce back and forth forever, on both
    // the incoming and outgoing picture); the outgoing slide keeps whatever zoom it had reached. The scale is read inside graphicsLayer, so
    // a frame only redraws the layer instead of recomposing anything.
    var isLoaded by remember(url) { mutableStateOf(false) }
    val scale = remember(url) { Animatable(1f) }
    LaunchedEffect(zoom, isLoaded) {
        if (zoom && isLoaded) {
            scale.animateTo(KEN_BURNS_END_SCALE, tween((HERO_ROTATE_MILLIS + HERO_SLIDE_MILLIS).toInt(), easing = LinearEasing))
        }
    }

    // Ask for the sharper size where the address says which sizes exist (see sharpBackdrop), and fall back to the
    // address as given if that one fails to load.
    val sharpUrl = remember(url) { sharpBackdrop(url) }
    var sharpFailed by remember(url) { mutableStateOf(false) }
    val requestUrl = if (sharpFailed || sharpUrl == null) url else sharpUrl
    val context = LocalContext.current
    val request = remember(requestUrl, widthPx, heightPx) { heroBackdropRequest(context, requestUrl, widthPx, heightPx) }

    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onState = { state ->
            if (state is AsyncImagePainter.State.Success) isLoaded = true
            if (state is AsyncImagePainter.State.Error && sharpUrl != null && sharpUrl != url) sharpFailed = true
        },
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val appliedScale = if (isLoaded) scale.value else 1f
                scaleX = appliedScale
                scaleY = appliedScale
            }
    )
}

private const val KEN_BURNS_END_SCALE = 1.06f
