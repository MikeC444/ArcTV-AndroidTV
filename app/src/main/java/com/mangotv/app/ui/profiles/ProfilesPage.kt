package com.mangotv.app.ui.profiles

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mangotv.app.data.profile.Profile
import com.mangotv.app.data.profile.avatarById
import com.mangotv.app.ui.components.ArcLogo
import com.mangotv.app.ui.components.ClickSound
import com.mangotv.app.ui.components.Ink
import com.mangotv.app.ui.components.PillButton
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.components.focusSoon
import com.mangotv.app.ui.components.pageText
import com.mangotv.app.ui.detail.onArrows
import com.mangotv.app.ui.theme.ErrorCoral
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoDimens
import kotlinx.coroutines.launch

private const val SWITCH = "switch"
private const val ADD = "add"
private const val MANAGE = "manage"
private const val BACK = "back"
private fun card(profile: Profile) = "card:${profile.id}"

private val CardGap = 15.dp
private val WidestCard = 164.dp

/**
 * "Who's watching?" in the modern layout (the web app's `Profiles.tsx`): a tall card for each profile in the colour behind its picture, and a page lit by the one the
 * remote is on. What it does is the same as in the original layout; the PIN and edit windows belong to [ProfilesScreen].
 *
 * [windowOpen] is true while one of those is over the page: the remote returns to where it was when it closes.
 */
@Composable
internal fun ProfilesPage(
    state: ProfilesUiState,
    managing: Boolean,
    error: String?,
    canGoBack: Boolean,
    windowOpen: Boolean,
    onProfile: (Profile) -> Unit,
    onAdd: (() -> Unit)?,
    onManage: () -> Unit,
    onSwitchAccount: () -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val focus = remember { HashMap<String, FocusRequester>() }
    fun at(place: String) = focus.getOrPut(place) { FocusRequester() }
    var spot by remember { mutableStateOf<String?>(null) }
    var lastCard by remember { mutableStateOf<String?>(null) }

    val active = state.profiles.find { it.id == state.activeId } ?: state.profiles.firstOrNull()
    val cards = state.profiles.map(::card) + listOfNotNull(ADD.takeIf { onAdd != null })
    val foot = listOfNotNull(MANAGE.takeIf { state.supported && state.plus }, BACK.takeIf { !managing && state.ready && canGoBack })
    fun go(place: String?) {
        if (place != null) scope.launch { at(place).focusSoon() }
    }
    fun cardFor(last: String?) = last?.takeIf { it in cards } ?: active?.let(::card) ?: cards.firstOrNull() ?: foot.firstOrNull()
    fun toCards() = go(cardFor(lastCard))

    // The first profile the remote is on is the one in use. It goes back to where it was after a window, and to another card when that one is gone.
    // (Both are read now: once a card goes, the remote is sent to the first one by itself.)
    val here = Snapshot.withoutReadObservation { spot }
    val hereCard = Snapshot.withoutReadObservation { lastCard }
    LaunchedEffect(cards, foot, windowOpen) {
        if (!windowOpen && state.ready) go(here?.takeIf { it == SWITCH || it in cards || it in foot } ?: cardFor(hereCard))
    }

    val lit = state.profiles.find { card(it) == lastCard } ?: active
    val light = animateColorAsState(lit?.let { avatarTone(it.avatar) } ?: Color(0xFF4A4FD0), tween(500), label = "profileLight")
    Box(
        Modifier.fillMaxSize().background(MangoBackground).drawBehind {
            light(light.value.copy(alpha = 0.46f), Offset(size.width / 2, size.height * 0.6f), size.width * 0.46f, size.height * 0.55f)
            light(light.value.copy(alpha = 0.22f), Offset(size.width / 2, -size.height * 0.1f), size.width * 0.5f, size.height * 0.36f)
        }
    ) {
        Row(Modifier.fillMaxWidth().padding(start = MangoDimens.ScreenPaddingHorizontal, end = MangoDimens.ScreenPaddingHorizontal, top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            ArcLogo()
            Spacer(Modifier.weight(1f))
            PillButton(
                "Switch account", onSwitchAccount, icon = Icons.Filled.Logout, height = 34.dp, focusRequester = at(SWITCH),
                modifier = Modifier.onFocusChanged { if (it.hasFocus) spot = SWITCH }.onArrows(up = {}, down = ::toCards, left = {}, right = {})
            )
        }
        Column(Modifier.fillMaxSize().padding(start = MangoDimens.ScreenPaddingHorizontal, end = MangoDimens.ScreenPaddingHorizontal, top = 50.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(if (managing) "Manage profiles" else "Who\u2019s watching?", color = Color.White, style = pageText(32f, 37f), fontWeight = FontWeight.ExtraBold)
            Text(
                if (managing) "Choose a profile to rename it, change its picture, lock it with a PIN or remove it" else "Choose your profile to pick up where you left off",
                color = Color.White.copy(alpha = 0.82f), style = pageText(14f), modifier = Modifier.padding(top = 4.dp)
            )
            Text(error.orEmpty(), color = ErrorCoral, style = pageText(13f), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.padding(top = 4.dp).height(18.dp))
            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
                val width = if (cards.isEmpty()) WidestCard else minOf(WidestCard, (maxWidth - CardGap * (cards.size - 1)) / cards.size)
                Row(Modifier.height(width * CARD_SHAPE), horizontalArrangement = Arrangement.spacedBy(CardGap)) {
                    fun keys(index: Int) = Modifier.onFocusChanged {
                        if (it.hasFocus) {
                            spot = cards[index]
                            lastCard = cards[index]
                        }
                    }.onArrows(up = { go(SWITCH) }, down = { go(foot.firstOrNull()) }, left = { go(cards.getOrNull(index - 1)) }, right = { go(cards.getOrNull(index + 1)) })
                    state.profiles.forEachIndexed { index, profile ->
                        ProfileCard(profile, width, managing, dimmed = spot in cards && spot != card(profile), at(card(profile)), { onProfile(profile) }, keys(index))
                    }
                    if (onAdd != null) AddCard(width, dimmed = spot in cards && spot != ADD, at(ADD), onAdd, keys(cards.lastIndex))
                }
            }
            if (state.ready && !state.supported) Text(
                "Profiles aren\u2019t available yet. Everything you watch stays in your account\u2019s one library for now.",
                color = Color.White.copy(alpha = 0.82f), style = pageText(14f), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 20.dp)
            )
            Row(Modifier.padding(top = 26.dp).height(36.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                foot.forEachIndexed { index, place ->
                    val keys = Modifier.onFocusChanged { if (it.hasFocus) spot = place }
                        .onArrows(up = ::toCards, down = {}, left = { go(foot.getOrNull(index - 1)) }, right = { go(foot.getOrNull(index + 1)) })
                    if (place == MANAGE) PillButton(if (managing) "Done" else "Manage profiles", onManage, keys, icon = if (managing) Icons.Filled.Check else Icons.Filled.Edit, height = 36.dp, focusRequester = at(MANAGE))
                    else PillButton("Back", onBack, keys, icon = Icons.Filled.ArrowBack, height = 36.dp, clickSound = ClickSound.BACK, focusRequester = at(BACK))
                }
            }
            if (state.supported && state.plus && state.profiles.size >= state.limit) Text(
                "An account can have up to ${state.limit} profiles.", color = Color.White.copy(alpha = 0.74f), style = pageText(12f), modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

/** How tall a card is, in its own widths. */
private const val CARD_SHAPE = 420f / 290f

@Composable
private fun ProfileCard(profile: Profile, width: Dp, managing: Boolean, dimmed: Boolean, requester: FocusRequester, onClick: () -> Unit, modifier: Modifier) {
    CardSurface(
        width, avatarTone(profile.avatar), dimmed, requester, onClick,
        "${if (managing) "Edit " else ""}${profile.name}${if (profile.isKids) ", kids profile" else ""}${if (profile.hasPin) ", locked with a PIN" else ""}", modifier
    ) {
        CardFace(profile.name, profile.avatar, width) {
            if (profile.isKids) Tag("Kids", Icons.Filled.ChildCare)
            if (profile.hasPin) Tag("PIN", Icons.Filled.Lock)
        }
        if (managing) Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(28.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Edit, contentDescription = null, tint = Ink, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun AddCard(width: Dp, dimmed: Boolean, requester: FocusRequester, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    CardSurface(width, Color.White.copy(alpha = 0.09f), dimmed, requester, onClick, "Add profile", modifier.onFocusChanged { focused = it.hasFocus }) {
        Box(Modifier.align(Alignment.Center).offset(y = -width * 0.1f).size(width * 0.34f).background(if (focused) Color.White else Color.White.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = if (focused) Ink else Color.White, modifier = Modifier.size(width * 0.17f))
        }
        Text("Add profile", color = Color.White, style = pageText(15f), fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.BottomStart).padding(12.dp))
    }
}

@Composable
private fun CardSurface(width: Dp, color: Color, dimmed: Boolean, requester: FocusRequester, onClick: () -> Unit, name: String, modifier: Modifier, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val strength = animateFloatAsState(if (dimmed) 0.7f else 1f, tween(220), label = "profileCardDim")
    TvFocusSurface(
        onClick = onClick,
        modifier = modifier.size(width, width * CARD_SHAPE).semantics { contentDescription = name },
        shape = RoundedCornerShape(16.dp),
        borderColor = Color.White, borderWidth = 3.dp, focusedScale = 1.05f, focusedElevation = 0f, focusRequester = requester, bringIntoViewOnFocus = false
    ) {
        // Only what is on the card is dimmed, not the card itself: while something is see-through it is cut off at its own edges, and the larger card's outline is outside them
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = strength.value }.background(color), content = content)
    }
}

/** What is on a profile's card: its picture, and its name on a darker foot. Also the card in the add and edit window, which shows what the profile will look like. */
@Composable
internal fun CardFace(name: String, avatar: String, width: Dp, tags: @Composable () -> Unit = {}) {
    val tone = avatarTone(avatar)
    Box(Modifier.fillMaxSize()) {
        Image(
            painterResource(avatarById(avatar).res), contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.align(Alignment.BottomStart).padding(bottom = width * CARD_SHAPE * 0.21f).size(width)
        )
        val dark = lerp(Color.Black, tone, 0.5f)
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().height(width * CARD_SHAPE * 0.5f)
                .background(Brush.verticalGradient(0f to dark.copy(alpha = 0f), 0.56f to dark, 1f to dark)).padding(12.dp),
            verticalArrangement = Arrangement.Bottom
        ) {
            Row(Modifier.padding(bottom = 5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) { tags() }
            Text(name, color = Color.White, style = pageText(18f, 21f), fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The card as a picture only, in a window. */
@Composable
internal fun CardPreview(name: String, avatar: String, width: Dp) = Box(
    Modifier.size(width, width * CARD_SHAPE).background(avatarTone(avatar), RoundedCornerShape(16.dp)).graphicsLayer {
        clip = true
        shape = RoundedCornerShape(16.dp)
    }
) { CardFace(name, avatar, width) }

@Composable
private fun Tag(text: String, icon: ImageVector) = Row(
    Modifier.background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)
) {
    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
    Text(text, color = Color.White, style = pageText(12f, 16f), fontWeight = FontWeight.Bold)
}
