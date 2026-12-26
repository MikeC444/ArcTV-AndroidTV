package com.mangotv.app.ui.components

import com.mangotv.app.ui.settings.PendingSettingsTab
import com.mangotv.app.ui.plus.rememberPlusAskEligible
import com.mangotv.app.ui.plus.PlusAskDialog
import com.mangotv.app.ui.plus.PICKED_ASK
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import com.mangotv.app.ui.theme.TextSecondary
import com.mangotv.app.ui.theme.MangoSurfaceHigh
import com.mangotv.app.ui.theme.DividerSubtle
import com.mangotv.app.ui.theme.ArcCyan
import com.mangotv.app.ui.theme.ArcAccent
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.mangotv.app.data.layout.isOriginalLayout
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.auth.GuestGate
import com.mangotv.app.data.feedback.FeedbackRepository
import com.mangotv.app.data.feedback.FeedbackTarget
import com.mangotv.app.data.plus.PlusRepository
import com.mangotv.app.data.recommend.Feedback
import com.mangotv.app.data.recommend.PickedStateRepository
import com.mangotv.app.data.provider.MyListRepository
import com.mangotv.app.data.sync.ContinueWatchingSyncRepository
import com.mangotv.app.navigation.MangoRoutes
import com.mangotv.app.ui.theme.FocusBorder
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoBackgroundElevated
import com.mangotv.app.ui.theme.ErrorCoral
import com.mangotv.app.ui.theme.MangoSurface
import com.mangotv.app.ui.theme.TextPrimary
import kotlinx.coroutines.launch

/**
 * Holds which card (if any) currently has its long-press actions menu open.
 * One instance lives for the whole app (provided by MangoNavHost via
 * [LocalCardActionsMenu]) so any ContentCard, however deeply nested inside
 * Home's rows or a browse grid, can open it with zero prop-threading --
 * the same reasoning LocalUiSoundPlayer already uses for a cross-cutting,
 * app-scoped concern. The menu itself renders once, at the NavHost root
 * (see CardActionsMenuOverlay), on top of whatever screen is showing.
 */
class CardActionsMenuState {
    var target: Content? by mutableStateOf(null)
        private set

    // Whether the overlay may move keyboard focus onto its own rows yet.
    // Starts false on every open() -- see TvFocusSurface's own
    // onLongClickKeyReleased doc for why stealing focus while the
    // triggering D-pad button is still physically held causes an unwanted
    // extra click. armFocus() is the signal that it's now safe, called
    // once the card that opened this menu observes that button's release.
    var canFocusActions: Boolean by mutableStateOf(false)
        private set

    // The FocusRequester of the card that opened this menu (handed back by
    // TvFocusSurface's onLongClickKeyReleased) -- not Compose state, since
    // it's only ever read imperatively from dismiss() below, never during
    // composition. Lets dismiss() return focus to that exact card instead
    // of wherever Compose's focus system falls back to once this overlay's
    // own focused row leaves composition (empirically, the top nav bar's
    // Home button, since that's this app's other default-focus target).
    private var originFocusRequester: FocusRequester? = null

    /** Where the card is, for the menu that opens beside it (null: in the middle of the screen). */
    internal var place: CardPlace? = null
        private set

    fun open(content: Content, place: CardPlace? = null) {
        target = content
        this.place = place
        canFocusActions = false
        originFocusRequester = null
    }

    /** The card that opened the menu, so something opened from the menu (the Plus invitation) can hand focus back to it when it closes. */
    fun origin(): FocusRequester? = originFocusRequester

    fun armFocus(requester: FocusRequester) {
        canFocusActions = true
        originFocusRequester = requester
    }

    // Bumped by every dismiss() that should hand focus back: the overlay, which stays composed once the menu is gone, reacts by returning
    // focus to the card (see CardActionsMenuOverlay). Done after the menu has left the screen, not while it is still there, because
    // asking for focus mid-removal let Compose fall back to the first thing on the page (Home's hero Play button).
    var restoreTick: Int by mutableIntStateOf(0)
        private set

    // Where focus goes if the card that opened the menu is gone by then (a rated pick that left the row). Set by the screen showing the
    // cards (Home), which knows which row and place focus was in.
    var fallbackFocus: (() -> Unit)? = null

    internal var restoreRequester: FocusRequester? = null
        private set

    /** Closes the menu. [restoreFocus] is false when the person is leaving the screen anyway (View Details, Play, Choose Source). */
    fun dismiss(restoreFocus: Boolean = true) {
        restoreRequester = if (restoreFocus) originFocusRequester else null
        if (restoreFocus) restoreTick++
        target = null
        canFocusActions = false
        originFocusRequester = null
    }
}

val LocalCardActionsMenu = staticCompositionLocalOf { CardActionsMenuState() }

/**
 * Puts focus back on the poster that opened the menu, once the menu (or a dialog opened from it) has left the screen. Asks two frames after, again a few
 * frames on, and once more shortly after: the request can succeed and the page still hand focus to its first button (the hero's Play, or the nav bar's
 * Home) as the closing window finishes leaving, and asking a poster that already has focus changes nothing. When the poster cannot be asked at all
 * (it is gone) [fallback] focuses the poster now at that place in the same row.
 */
private suspend fun restoreCardFocus(requester: FocusRequester?, fallback: (() -> Unit)?) {
    withFrameNanos { }
    withFrameNanos { }
    val restored = requester?.let { runCatching { it.requestFocus() }.isSuccess } ?: false
    if (!restored) {
        fallback?.invoke()
        return
    }
    repeat(2) { attempt ->
        repeat(if (attempt == 0) 3 else 12) { withFrameNanos { } }
        runCatching { requester!!.requestFocus() }
    }
}

/** The Play button's fill: the accent cyan, lightened so dark text on it reads at a distance (the web app's same tint). */
private val PlayFill: Color get() = lerp(ArcCyan, Color.White, 0.38f)

internal fun formatElapsed(positionMs: Long): String {
    val totalMinutes = (positionMs / 60_000L).coerceAtLeast(0L)
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

/**
 * The long-press quick-actions panel: a centered card showing the title's
 * own artwork alongside a short list of actions (Play/Resume, My List,
 * View Details, Remove from Continue Watching, Choose Source). Rendered
 * once at the NavHost root rather than per-row/per-grid, reading whichever
 * [Content] [state] currently points at -- see [CardActionsMenuState]'s own
 * doc for why. [onNavigate] is the same top-level nav callback MangoNavHost
 * already threads everywhere else.
 */
@Composable
fun CardActionsMenuOverlay(
    state: CardActionsMenuState,
    myListRepository: MyListRepository,
    continueWatchingSyncRepository: ContinueWatchingSyncRepository,
    // Saving a title (My List, Watched) needs an account: for someone browsing without one these ask them to sign in.
    guestGate: GuestGate,
    // Like / Not for me on movies (the "Picked for you" preview).
    feedbackRepository: FeedbackRepository,
    // Whether this account has ArcTV Plus (the backend decides): Like / Not for me are Plus features.
    plusRepository: PlusRepository,
    // "Remove from Picked for you": keeps a title out of that row without being a Like / Not for me.
    pickedStateRepository: PickedStateRepository,
    onNavigate: (String) -> Unit,
    resolvePlayRoute: (Content) -> String,
    modifier: Modifier = Modifier
) {
    val content = state.target
    BackHandler(enabled = content != null) { state.dismiss() }

    // The Plus invitation opened by pressing Like / Not for me without Plus. It lives here, above the early return below, because pressing
    // either closes the menu at once and the dialog has to outlive it.
    var showPlusAsk by remember { mutableStateOf(false) }
    var askOrigin by remember { mutableStateOf<FocusRequester?>(null) }
    var askClosedTick by remember { mutableIntStateOf(0) }
    if (showPlusAsk) {
        PlusAskDialog(
            ask = PICKED_ASK,
            onClose = {
                showPlusAsk = false
                askClosedTick++
            },
            onGo = {
                showPlusAsk = false
                PendingSettingsTab.openPlus()
                onNavigate(MangoRoutes.SETTINGS)
            }
        )
    }
    val plusAskEligible = rememberPlusAskEligible()

    // Focus back onto the card that opened the menu once the menu is gone; if that card no longer exists, onto where it was.
    val restoreTick = state.restoreTick
    LaunchedEffect(restoreTick) {
        if (restoreTick == 0) return@LaunchedEffect
        restoreCardFocus(state.restoreRequester, state.fallbackFocus)
    }
    // The same when the Plus invitation, opened from this menu, is closed: focus goes back to the poster the menu was opened from.
    LaunchedEffect(askClosedTick) {
        if (askClosedTick == 0) return@LaunchedEffect
        restoreCardFocus(askOrigin, state.fallbackFocus)
    }

    if (content == null) return

    val coroutineScope = rememberCoroutineScope()
    val savedIds by myListRepository.items.collectAsStateWithLifecycle()
    val isInMyList = savedIds.any { it.id == content.id }
    // Derived the same way as isInMyList above (from the live
    // myListRepository.items snapshot, not content.watched) so this is
    // always accurate regardless of which screen's Content this menu was
    // opened from -- some callers stamp watched onto Content, some don't.
    val isWatched = savedIds.any { it.id == content.id && it.watched }
    val feedbackEntries by feedbackRepository.entries.collectAsStateWithLifecycle()
    val plusStatus by plusRepository.status.collectAsStateWithLifecycle()
    val feedback = feedbackEntries[content.id]?.feedback
    val firstRowFocusRequester = remember(content.id) { FocusRequester() }

    // Gated on canFocusActions rather than firing as soon as content is set
    // -- see CardActionsMenuState's own doc for why taking focus early
    // (while the long-press button is still held) causes an unwanted click
    // on whichever row ends up focused.
    LaunchedEffect(content.id, state.canFocusActions) {
        if (state.canFocusActions) {
            runCatching { firstRowFocusRequester.requestFocus() }
        }
    }

    fun dismissAndNavigate(route: String) {
        state.dismiss(restoreFocus = false)
        onNavigate(route)
    }

    val watchProgress = content.watchProgress
    val providerId = content.providerId
    val target = FeedbackTarget(content.id, content.title, content.providerId, content.type, content.posterUrl)

    val actions = CardActions(
        isInMyList = isInMyList,
        isWatched = isWatched,
        feedback = feedback,
        plusActive = plusStatus.active,
        plusLocked = !plusStatus.active && plusAskEligible,
        onPlay = { if (providerId != null) dismissAndNavigate(resolvePlayRoute(content)) },
        // My List, Watched, Like and Not for me leave the menu open, so the person sees the change and can undo it; a guest, who is sent to
        // sign in instead, has the menu closed so it does not sit in front of that.
        onToggleMyList = {
            if (!guestGate.requireAccount { coroutineScope.launch { myListRepository.toggle(content) } }) state.dismiss(restoreFocus = false)
        },
        // Non-suspend: toggleWatched() already fires fire-and-forget on MyListRepository's own long-lived scope, unlike toggle() above.
        // Unlike the player's own one-way markWatched(), this flips watched in either direction on each tap.
        onToggleWatched = {
            if (!guestGate.requireAccount { myListRepository.toggleWatched(content) }) state.dismiss(restoreFocus = false)
        },
        onLike = {
            if (plusAskEligible && !plusStatus.active) {
                askOrigin = state.origin()
                state.dismiss(restoreFocus = false)
                showPlusAsk = true
            } else if (!guestGate.requireAccount { coroutineScope.launch { feedbackRepository.toggle(target, Feedback.LIKE) } }) state.dismiss(restoreFocus = false)
        },
        onDislike = {
            if (plusAskEligible && !plusStatus.active) {
                askOrigin = state.origin()
                state.dismiss(restoreFocus = false)
                showPlusAsk = true
            } else if (!guestGate.requireAccount { coroutineScope.launch { feedbackRepository.toggle(target, Feedback.DISLIKE) } }) state.dismiss(restoreFocus = false)
        },
        onRemoveFromPicked = {
            coroutineScope.launch { pickedStateRepository.dismiss(content.id) }
            state.dismiss()
        },
        onViewDetails = { if (providerId != null) dismissAndNavigate(MangoRoutes.detail(providerId, content.type, content.id)) },
        // Not "finished": taking a title out of Continue Watching must not mark it watched, and it starts over next time.
        onRemoveFromContinueWatching = if (watchProgress != null && providerId != null) {
            {
                continueWatchingSyncRepository.removeEntry(providerId, content.id, content.type)
                state.dismiss()
            }
        } else {
            null
        },
        onChooseSource = if (providerId != null) {
            {
                dismissAndNavigate(
                    MangoRoutes.sources(providerId, content.type, content.id, watchProgress?.seasonNumber, watchProgress?.episodeNumber, skipAutoSelect = true)
                )
            }
        } else {
            null
        }
    )
    // the remote's Menu button, which opens it, closes it too
    val closesOnMenu = modifier.onPreviewKeyEvent { event ->
        if (event.key != Key.Menu) return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyUp) state.dismiss()
        true
    }
    if (isOriginalLayout()) CardActionsMenuPanel(content, actions, firstRowFocusRequester, closesOnMenu)
    else PosterMenu(content, actions, firstRowFocusRequester, state.place, armed = state.canFocusActions, modifier = closesOnMenu)
}

/** What a card's menu shows as switched on, and what its entries do. */
class CardActions(
    val isInMyList: Boolean,
    val isWatched: Boolean,
    val feedback: Feedback?,
    val plusActive: Boolean,
    // Without Plus (and allowed to be asked): Like / Not for me still show, tagged Plus, and pressing them opens the invitation.
    val plusLocked: Boolean = false,
    val onPlay: () -> Unit,
    val onToggleMyList: () -> Unit,
    val onToggleWatched: () -> Unit,
    val onLike: () -> Unit,
    val onDislike: () -> Unit,
    val onRemoveFromPicked: () -> Unit,
    val onViewDetails: () -> Unit,
    val onRemoveFromContinueWatching: (() -> Unit)?,
    val onChooseSource: (() -> Unit)?
)

/**
 * The menu of the original layout, with everything it needs handed in (also drawn on its own by the screenshot test). Laid out like the web app's: a small
 * poster with the title beside it, one big Play (or Resume) button, a two-by-two grid of My List / Watched / Like / Not for me, then a
 * short list of the other actions. Kept compact because the screen is only 540 dp tall.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun CardActionsMenuPanel(
    content: Content,
    actions: CardActions,
    firstFocusRequester: FocusRequester,
    modifier: Modifier = Modifier
) = with(actions) {
    val watchProgress = content.watchProgress
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f))
            // Keeps the D-pad inside the menu: Up from Play (or any edge) stops there instead of reaching the nav bar or rows behind it.
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(440.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(MangoBackgroundElevated)
        ) {
            if (content.backdropUrl != null) {
                // The title's wide backdrop with its logo over it (the title as text when there is no logo).
                MenuBanner(content)
            } else {
                // No backdrop: the small poster with the title beside it.
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 16.dp)) {
                    AsyncImage(
                        model = rememberOpaqueImageRequest(content.posterUrl),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(64.dp)
                            .height(96.dp)
                            .clip(RoundedCornerShape(9.dp))
                    )
                    Spacer(Modifier.width(18.dp))
                    Text(
                        text = content.title,
                        color = TextPrimary,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Column(modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 10.dp, bottom = 14.dp)) {
            PlayButton(
                label = if (watchProgress != null) "Resume from ${formatElapsed(watchProgress.positionMs)}" else "Play",
                focusRequester = firstFocusRequester,
                onClick = onPlay
            )
            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                GridAction(
                    icon = if (isInMyList) Icons.Filled.Check else Icons.Filled.Add,
                    label = if (isInMyList) "In My List" else "Add to My List",
                    on = isInMyList,
                    onClick = onToggleMyList,
                    modifier = Modifier.weight(1f)
                )
                GridAction(
                    icon = if (isWatched) Icons.Filled.Check else Icons.Outlined.CheckCircle,
                    label = if (isWatched) "Watched" else "Mark as watched",
                    on = isWatched,
                    onClick = onToggleWatched,
                    modifier = Modifier.weight(1f)
                )
            }
            if (plusActive || plusLocked) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    GridAction(
                        icon = if (feedback == Feedback.LIKE) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                        label = "Like",
                        on = feedback == Feedback.LIKE,
                        tag = if (plusLocked) "Plus" else null,
                        onClick = onLike,
                        modifier = Modifier.weight(1f)
                    )
                    GridAction(
                        icon = if (feedback == Feedback.DISLIKE) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                        label = "Not for me",
                        on = feedback == Feedback.DISLIKE,
                        tag = if (plusLocked) "Plus" else null,
                        onClick = onDislike,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(DividerSubtle))
            Spacer(Modifier.height(4.dp))
            if (plusActive && content.pickedForYou) {
                CardActionRow(icon = Icons.Filled.Close, label = "Remove from Picked for you", onClick = onRemoveFromPicked)
            }
            CardActionRow(icon = Icons.Filled.Info, label = "View Details", chevron = true, onClick = onViewDetails)
            if (onRemoveFromContinueWatching != null) {
                CardActionRow(icon = Icons.Filled.Delete, label = "Remove from Continue Watching", destructive = true, onClick = onRemoveFromContinueWatching)
            }
            if (onChooseSource != null) {
                CardActionRow(icon = Icons.Filled.List, label = "Choose Source", chevron = true, onClick = onChooseSource)
            }
            }
        }
    }
}

/**
 * The top of the menu when the title has a wide backdrop: the backdrop across the full width, fading into the card, with the title's logo
 * over it at the bottom left (the title as bold text when it has no logo, or the logo cannot be loaded).
 */
@Composable
private fun MenuBanner(content: Content) {
    var logoFailed by remember(content.id) { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth().height(160.dp)) {
        AsyncImage(
            model = rememberOpaqueImageRequest(content.backdropUrl),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = BiasAlignment(0f, -0.5f), // the web app's 'center 25%'
            modifier = Modifier.fillMaxSize()
        )
        // Fades the backdrop into the card from about a third of the way down (the card colour with no opacity, to the card colour).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        Brush.verticalGradient(
                            0f to MangoBackgroundElevated.copy(alpha = 0f),
                            0.3f to MangoBackgroundElevated.copy(alpha = 0f),
                            0.62f to MangoBackgroundElevated.copy(alpha = 0.55f),
                            1f to MangoBackgroundElevated
                        )
                    )
                }
        )
        Box(modifier = Modifier.align(Alignment.BottomStart).padding(start = 22.dp, end = 22.dp, bottom = 14.dp)) {
            if (content.logoUrl != null && !logoFailed) {
                AsyncImage(
                    model = content.logoUrl,
                    contentDescription = content.title,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomStart,
                    onError = { logoFailed = true },
                    modifier = Modifier.heightIn(max = 60.dp).widthIn(max = 260.dp)
                )
            } else {
                Text(
                    text = content.title,
                    color = TextPrimary,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** The one big button at the top: Play, or Resume from where the person stopped. */
@Composable
private fun PlayButton(label: String, focusRequester: FocusRequester, onClick: () -> Unit) {
    TvFocusSurface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        backgroundColor = PlayFill,
        focusRequester = focusRequester,
        borderColor = TextPrimary,
        focusedScale = 1.02f,
        bringIntoViewOnFocus = false,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(imageVector = Icons.Filled.PlayArrow, contentDescription = null, tint = MangoBackground, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
            Text(text = label, color = MangoBackground, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** One cell of the two-by-two grid. [on] marks a state that is set (in My List, watched, liked, not for me): a teal fill and outline, a bold label, and a tick or filled icon. Pressing it again undoes it. */
@Composable
private fun GridAction(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, tag: String? = null) {
    TvFocusSurface(
        onClick = onClick,
        shape = RoundedCornerShape(11.dp),
        backgroundColor = if (on) lerp(MangoSurface, ArcAccent, 0.22f) else MangoSurface,
        borderColor = TextPrimary,
        focusedScale = 1.03f,
        bringIntoViewOnFocus = false,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // A set state keeps a teal outline (the focus outline is the white one), so it reads at a distance.
                .then(if (on) Modifier.border(1.dp, ArcAccent, RoundedCornerShape(11.dp)) else Modifier)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = ArcAccent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                text = label,
                color = TextPrimary,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (tag != null) {
                Spacer(Modifier.width(8.dp))
                PlusBadge()
            }
        }
    }
}

@Composable
private fun CardActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    destructive: Boolean = false,
    chevron: Boolean = false
) {
    TvFocusSurface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        backgroundColor = Color.Transparent,
        focusRequester = focusRequester,
        borderColor = if (destructive) ErrorCoral else FocusBorder,
        bringIntoViewOnFocus = false,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (destructive) ErrorCoral else TextPrimary,
                modifier = Modifier.width(20.dp)
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = label,
                color = if (destructive) ErrorCoral else TextPrimary,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (chevron) {
                Icon(imageVector = Icons.Filled.ChevronRight, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(22.dp))
            }
        }
    }
}
