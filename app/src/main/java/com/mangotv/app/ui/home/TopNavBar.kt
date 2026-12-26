package com.mangotv.app.ui.home

import androidx.compose.runtime.mutableLongStateOf
import kotlinx.coroutines.delay
import com.mangotv.app.data.provider.ProviderRegistry
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.mangotv.app.MangoTvApplication
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mangotv.app.data.layout.isOriginalLayout
import com.mangotv.app.navigation.PROFILES_NAV_LABEL
import com.mangotv.app.ui.home.original.OriginalNavContent
import com.mangotv.app.ui.components.ArcLogo
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.profiles.ProfileAvatarTile
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.TextSecondary

private val NavRestPill = Color.White
private val NavPillSpec = tween<Float>(durationMillis = 420, easing = CubicBezierEasing(0.3f, 0.9f, 0.25f, 1f))
private const val SEARCH_NAV_LABEL = "Search"

val MangoNavItems = listOf("Home", "Movies", "TV Shows", "Search", "My List", "Settings")

/** The tab for anime, after TV Shows: it only exists while an installed addon has anime catalogues (see [navItemsWithAnime]). */
const val ANIME_NAV_LABEL = "Anime"

/** [items] with the Anime tab after TV Shows when [hasAnime]; otherwise unchanged. */
fun navItemsWithAnime(items: List<String>, hasAnime: Boolean): List<String> {
    if (!hasAnime || ANIME_NAV_LABEL in items) return items
    val at = items.indexOf("TV Shows")
    return if (at < 0) items else items.take(at + 1) + ANIME_NAV_LABEL + items.drop(at + 1)
}

/** The nav items for someone without an account: the same tabs in the same places, with Settings replaced by Sign In. */
fun navItemsForGuest(items: List<String>): List<String> = items.map { if (it == "Settings") "Sign In" else it }

@Composable
fun TopNavBar(
    transparentBackground: Boolean,
    modifier: Modifier = Modifier,
    selectedIndex: Int = 0,
    // The label of the open tab. Preferred over [selectedIndex] when given: the Anime tab comes and goes, which shifts every index after TV Shows.
    selectedLabel: String? = null,
    selectedItemFocusRequester: FocusRequester? = null,
    contentFocusRequester: FocusRequester? = null,
    onItemClick: (String) -> Unit = {},
    // Imperative override for the DOWN seam into content. Prefer this over
    // relying only on contentFocusRequester/focusDown when that requester
    // targets something inside a lazily-composed list: focusProperties
    // pointing at a FocusRequester with no currently-attached node throws,
    // and a scrolled-far-enough list item can be disposed. This callback
    // lets the caller scroll first, then focus, guaranteeing the target
    // exists before it's used. contentFocusRequester still applies as a
    // harmless fallback when this isn't provided (e.g. non-scrolling
    // screens, where the declarative path is already safe).
    onNavigateDown: (() -> Unit)? = null,
    // False while the page is scrolled down: the bar slides away, and slides back down when visible is true again or when focus is on it.
    visible: Boolean = true
) {
    // Settings > Layout: the bar as it was before the modern look, on every page
    val original = isOriginalLayout()
    // Someone browsing without an account sees "Sign In" where Settings would be (Settings needs an account).
    val context = LocalContext.current
    val guestGate = remember { (context.applicationContext as MangoTvApplication).container.guestGate }
    val isGuest by guestGate.isGuest.collectAsStateWithLifecycle()
    // The active profile's picture and name sit at the top right for everyone signed in (it opens "Who's watching?", like the web app), and a kids profile has no Settings.
    val container = remember { (context.applicationContext as MangoTvApplication).container }
    val profiles by container.profileRepository.state.collectAsStateWithLifecycle()
    val plus by container.plusRepository.status.collectAsStateWithLifecycle()
    // Everyone signed in sees their profile: with Plus the one in use, without it the account's own (default) profile, which is the only one
    // they can use (a lapsed Plus can leave another profile as the stored choice). Pressing it opens the Profiles screen either way.
    val activeProfile = if (!isGuest && profiles.supported) {
        if (plus.active) profiles.active else profiles.profiles.firstOrNull { it.isDefault }
    } else {
        null
    }
    val baseItems = if (isGuest) navItemsForGuest(MangoNavItems) else MangoNavItems.filterNot { activeProfile?.isKids == true && it == "Settings" }
    val providers by ProviderRegistry.providers.collectAsStateWithLifecycle()
    val navItems = navItemsWithAnime(baseItems, ProviderRegistry.hasAnime(providers))

    // Over the Home / Detail picture there is no dark band behind the bar any more ; on every other screen it is the page colour, which only matters when content scrolls up under it.
    val scrimAlpha by animateFloatAsState(
        targetValue = if (transparentBackground) 0f else if (original) 0.96f else 1f,
        animationSpec = tween(300),
        label = "navBarScrimAlpha"
    )

    // Focus on the bar always brings it back (UP from the first row, the remote's BACK to the bar ...)
    var barHasFocus by remember { mutableStateOf(false) }
    val shown = visible || barHasFocus
    // Hiding slides it up and away, showing slides it back down, both smoothly; the slide starts the moment the page scrolls up
    val shownFraction by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(450, easing = FastOutSlowInEasing),
        label = "navBarShown"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { barHasFocus = it.hasFocus }
            .graphicsLayer {
                translationY = -size.height * (1f - shownFraction)
                alpha = shownFraction
            }
            .let { base ->
                if (onNavigateDown != null) {
                    base.onPreviewKeyEvent { event ->
                        // Consume both KeyDown and KeyUp for this key so
                        // neither phase falls through to Compose's default
                        // focus-move handling, which appears to run its own
                        // scroll-into-view independent of
                        // bringIntoViewOnFocus and was causing a second,
                        // unwanted scroll after the imperative one above.
                        if (event.key == Key.DirectionDown) {
                            if (event.type == KeyEventType.KeyDown) {
                                onNavigateDown()
                            }
                            true
                        } else {
                            false
                        }
                    }
                } else {
                    base
                }
            }
            .background(
                // Solid behind the links and down to where the row above ends, then a short fade into the page
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to MangoBackground.copy(alpha = scrimAlpha),
                        (if (original) 0.7f else 0.84f) to MangoBackground.copy(alpha = scrimAlpha),
                        1f to Color.Transparent
                    )
                )
            )
            // Top padding trimmed from the original 20dp -- the logo and
            // nav items were sitting noticeably lower than the actual top
            // edge of the screen. Bottom stays as-is so the bar's overall
            // height (and everything that reserves MangoDimens.NavBarHeight
            // of clearance below it, e.g. RowsBrowseContent) is unaffected.
            .padding(
                start = MangoDimens.ScreenPaddingHorizontal,
                end = MangoDimens.ScreenPaddingHorizontal,
                top = if (original) 8.dp else 14.dp,
                bottom = if (original) 20.dp else 18.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val selected = selectedLabel ?: MangoNavItems.getOrNull(selectedIndex)
        if (original) {
            OriginalNavContent(
                labels = navItems,
                selected = selected,
                profile = activeProfile,
                selectedItemFocusRequester = selectedItemFocusRequester,
                focusDown = contentFocusRequester,
                onItemClick = onItemClick
            )
            return@Row
        }
        // The same on every page: the logo at the left, the links in the middle of the screen (search first, as an icon) and who is watching at the right.
        // The two side boxes share the spare width equally, which is what keeps the links centred. The logo is not focusable.
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            ArcLogo(fontSize = 22.sp)
        }
        NavLinks(
            labels = navBarOrder(navItems),
            selected = selected,
            selectedItemFocusRequester = selectedItemFocusRequester,
            focusDown = contentFocusRequester,
            onItemClick = onItemClick
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            if (activeProfile != null) {
                ProfileNavButton(avatar = activeProfile.avatar, name = activeProfile.name, onClick = { onItemClick(PROFILES_NAV_LABEL) }, focusDown = contentFocusRequester)
            }
        }
    }
}

/** The order the links are drawn in: search first, as an icon, then the rest as they are. */
fun navBarOrder(items: List<String>): List<String> = items.filter { it == SEARCH_NAV_LABEL } + items.filter { it != SEARCH_NAV_LABEL }

/** The label the remote was on last and whether it still is, whichever page's bar that was: every page draws a bar of its own, and the pill carries on from there. */
private var lastPillLabel: String? = null
private var lastPillLit = false

/** A bar that is new, or whose link was pressed, waits this long for the next page to take the remote before its white goes. */
private const val PILL_WAIT_NEW_MS = 250L
private const val PILL_WAIT_PRESSED_MS = 1_000L

/**
 * The links. While the remote is on them one white pill glides to where it goes, and the name it lies on is black exactly where the white covers it. The page
 * you are on has a quiet grey mark. When the remote leaves, the white fades where it is: gliding back while it fades, it would hide the names on its way in grey.
 */
@Composable
private fun NavLinks(
    labels: List<String>,
    selected: String?,
    selectedItemFocusRequester: FocusRequester?,
    focusDown: FocusRequester?,
    onItemClick: (String) -> Unit
) {
    var focused by remember { mutableStateOf<String?>(null) }
    // Where each link is in the row (left and right edge), known once it is laid out
    val places = remember(labels) { mutableStateMapOf<String, Pair<Float, Float>>() }
    val left = remember { Animatable(Float.NaN) }
    val right = remember { Animatable(Float.NaN) }
    val white = remember { Animatable(if (lastPillLit) 1f else 0f) }
    var wait by remember { mutableLongStateOf(PILL_WAIT_NEW_MS) }
    val target = (focused ?: lastPillLabel.takeIf { left.value.isNaN() })?.takeIf { it in labels }
    val place = target?.let { places[it] }
    LaunchedEffect(target, place) {
        if (place == null) return@LaunchedEffect
        if (left.value.isNaN()) {
            val from = lastPillLabel?.let { places[it] } ?: place
            left.snapTo(from.first)
            right.snapTo(from.second)
        }
        if (focused == null) return@LaunchedEffect
        if (white.value < 0.02f) { // there is nothing to be seen gliding
            left.snapTo(place.first)
            right.snapTo(place.second)
            return@LaunchedEffect
        }
        launch { left.animateTo(place.first, NavPillSpec) }
        right.animateTo(place.second, NavPillSpec)
    }
    LaunchedEffect(focused) {
        val on = focused
        if (on != null) {
            lastPillLabel = on
            lastPillLit = true
            wait = 0L
            white.animateTo(1f, tween(180))
        } else {
            if (wait == 0L) lastPillLit = false
            delay(wait)
            if (wait == PILL_WAIT_NEW_MS) lastPillLit = false // the page itself has the remote
            white.animateTo(0f, tween(180))
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.drawWithContent {
            val lit = if (left.value.isNaN()) 0f else white.value
            val corner = CornerRadius(size.height / 2f)
            selected?.let { places[it] }?.let { (l, r) ->
                drawRoundRect(NavRestPill.copy(alpha = 0.26f - 0.12f * lit), Offset(l, 0f), Size(r - l, size.height), corner)
            }
            if (lit < 0.02f) {
                drawContent()
                return@drawWithContent
            }
            val pill = Rect(left.value, 0f, right.value, size.height)
            drawRoundRect(Color.White.copy(alpha = lit), pill.topLeft, pill.size, corner)
            // white names, and black inside the pill once it is light enough for that: anything in between could not be read half way
            if (lit < 0.45f) {
                drawContent()
                return@drawWithContent
            }
            val path = Path().apply { addRoundRect(RoundRect(pill, corner)) }
            clipPath(path, ClipOp.Difference) { this@drawWithContent.drawContent() }
            clipPath(path) {
                drawContext.canvas.saveLayer(pill, BlackNames)
                this@drawWithContent.drawContent()
                drawContext.canvas.restore()
            }
        }
    ) {
        labels.forEach { label ->
            NavItem(
                label = label,
                onClick = {
                    // the white stays where it was pressed until the next page's bar has it there
                    if (label != selected) wait = PILL_WAIT_PRESSED_MS
                    onItemClick(label)
                },
                modifier = Modifier.onPlaced { at ->
                    val x = at.positionInParent().x
                    val edges = x to x + at.size.width
                    if (places[label] != edges) places[label] = edges
                },
                onFocusChanged = { has -> if (has) focused = label else if (focused == label) focused = null },
                focusRequester = if (label == selected) selectedItemFocusRequester else null,
                focusDown = focusDown
            )
        }
    }
}

private val BlackNames = Paint().apply { colorFilter = ColorFilter.tint(Color.Black) }

/** One link. It has no outline of its own: the white pill behind it is what shows where the remote is. */
@Composable
private fun NavItem(label: String, onClick: () -> Unit, modifier: Modifier, onFocusChanged: (Boolean) -> Unit, focusRequester: FocusRequester?, focusDown: FocusRequester?) {
    TvFocusSurface(
        onClick = onClick,
        modifier = modifier.height(34.dp),
        shape = RoundedCornerShape(50),
        borderWidth = 0.dp,
        focusedScale = 1f,
        focusedElevation = 0f,
        onFocusChanged = onFocusChanged,
        bringIntoViewOnFocus = false,
        focusRequester = focusRequester,
        focusDown = focusDown
    ) {
        if (label == SEARCH_NAV_LABEL) {
            Icon(Icons.Filled.Search, contentDescription = label, tint = Color.White, modifier = Modifier.align(Alignment.Center).padding(horizontal = 13.dp).size(20.dp))
        } else {
            Text(
                text = label,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 15.dp)
            )
        }
    }
}

/** Who is watching, at the right of the bar: pressing it opens "Who's watching?". */
@Composable
private fun ProfileNavButton(avatar: String, name: String, onClick: () -> Unit, focusDown: FocusRequester?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TvFocusSurface(
            onClick = onClick,
            modifier = Modifier.semantics { contentDescription = "$name, switch profile" },
            shape = RoundedCornerShape(8.dp),
            borderColor = Color.White,
            borderWidth = 2.5.dp,
            focusedElevation = 0f,
            borderAnimationSpec = snap(),
            focusDown = focusDown
        ) {
            ProfileAvatarTile(avatar = avatar, size = 34.dp, cornerRadius = 8.dp)
        }
        Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = TextSecondary, modifier = Modifier.padding(start = 3.dp).size(20.dp))
    }
}

/** A page has to be scrolled at least this far before the top bar slides away (so the bar stays while the first row or two is in view). */
private const val NAV_HIDE_AFTER_PX = 120

/**
 * Whether a page's top bar should be showing: it slides away as the page scrolls down and comes back the moment the page scrolls up, or is at its top.
 * [listState] is the page's own list. A scroll up of any size brings it back (it starts sliding back at once, see [TopNavBar]'s `visible`).
 */
@Composable
fun rememberNavBarVisible(listState: LazyListState): Boolean {
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        var lastIndex = listState.firstVisibleItemIndex
        var lastOffset = listState.firstVisibleItemScrollOffset
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }.collect { (index, offset) ->
            val down = index > lastIndex || (index == lastIndex && offset > lastOffset + 2)
            val up = index < lastIndex || (index == lastIndex && offset < lastOffset - 2)
            if (index == 0 && offset <= NAV_HIDE_AFTER_PX) visible = true
            else if (up) visible = true
            else if (down) visible = false
            if (down || up) {
                lastIndex = index
                lastOffset = offset
            }
        }
    }
    return visible
}
