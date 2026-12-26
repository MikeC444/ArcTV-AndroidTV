package com.mangotv.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mangotv.app.BuildConfig
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.plus.PlusStatus
import com.mangotv.app.data.profile.Profile
import com.mangotv.app.data.profile.avatarById
import com.mangotv.app.data.stats.formatDuration
import com.mangotv.app.navigation.MangoRoutes
import com.mangotv.app.navigation.routeForNavLabel
import com.mangotv.app.ui.components.Ink
import com.mangotv.app.ui.components.LocalModernLook
import com.mangotv.app.ui.components.PillButton
import com.mangotv.app.ui.components.ScanWindow
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.components.focusSoon
import com.mangotv.app.ui.components.pageText
import com.mangotv.app.ui.detail.onArrows
import com.mangotv.app.ui.home.TopNavBar
import com.mangotv.app.ui.player.DevicePlayerPrefs
import com.mangotv.app.ui.player.PreferredPlayer
import com.mangotv.app.ui.plus.PICKED_ASK
import com.mangotv.app.ui.plus.PLUS_SETTINGS_ASK
import com.mangotv.app.ui.plus.PlusAsk
import com.mangotv.app.ui.plus.PlusAskDialog
import com.mangotv.app.ui.profiles.ProfileAvatarTile
import com.mangotv.app.ui.profiles.avatarTone
import com.mangotv.app.ui.profiles.light
import com.mangotv.app.ui.profiles.shade
import com.mangotv.app.ui.profiles.turn
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.TolerantBringIntoView
import com.mangotv.app.ui.update.UpdateViewModel
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val PRIVACY_URL = "https://arctv.org/privacy/"
private const val PRIVACY_ADDRESS = "arctv.org/privacy"

/** The privacy policy, to read on a phone: the TV has no browser. */
@Composable
internal fun PrivacyWindow(onClose: () -> Unit) =
    ScanWindow("Privacy policy", "Point your phone\u2019s camera at the code to read what ArcTV keeps about you and how it is used.", PRIVACY_URL, PRIVACY_ADDRESS, onClose)

/** Who is watching: the profile in use, or the account's own one without Plus. Null when there are no profiles. */
@Composable
internal fun rememberWatcher(): Profile? {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as MangoTvApplication).container }
    val profiles by container.profileRepository.state.collectAsStateWithLifecycle()
    val plus by container.plusRepository.status.collectAsStateWithLifecycle()
    return if (!profiles.supported) null else if (plus.active) profiles.active else profiles.profiles.firstOrNull { it.isDefault }
}

internal val Profile?.tone: Color get() = this?.let { avatarTone(it.avatar) } ?: Color(0xFF4A4FD0)

private const val SWITCH = "switch"
private const val ACCOUNT = "account"
private const val SIGN_OUT = "signout"
private const val PRIVACY = "privacy"

/** Settings in the modern layout (the web app's `SettingsWide.tsx`): a page of tiles, and each category's settings on a page of their own. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ModernSettings(
    open: SettingsCategory?,
    onOpen: (SettingsCategory?) -> Unit,
    onNavigate: (String) -> Unit,
    onSignedOut: () -> Unit,
    onAddAddon: () -> Unit,
    updateViewModel: UpdateViewModel
) {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as MangoTvApplication).container }
    val watcher = rememberWatcher()
    val plus by container.plusRepository.status.collectAsStateWithLifecycle()
    // Where the remote is on the tiles, so Back from a page lands there. Null: the page has just been opened, and it is on the bar at the top.
    var place by rememberSaveable { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf<PlusAsk?>(null) }
    var privacy by remember { mutableStateOf(false) }

    CompositionLocalProvider(LocalModernLook provides true) {
        if (open != null) {
            BackHandler {
                container.uiSoundPlayer.playBack()
                if (place == null) place = if (open == SettingsCategory.ACCOUNT) ACCOUNT else open.name
                onOpen(null)
            }
            val content = remember(open) { FocusRequester() }
            SettingsPage(open.title, if (open == SettingsCategory.SOUNDS) "The sounds of moving around and pressing OK" else open.subtitle, watcher.tone, content, key = open) {
                SettingsPaneContent(
                    category = open,
                    // there is nothing above or beside a page: Up from its first setting stays there
                    navFocusRequester = FocusRequester.Cancel,
                    contentFocusRequester = content,
                    sidebarFocusRequester = FocusRequester.Default,
                    updateViewModel = updateViewModel,
                    onSignedOut = onSignedOut,
                    onAddAddon = onAddAddon,
                    onOpenProfiles = { onNavigate(MangoRoutes.PROFILES) },
                    onSeePlus = { onOpen(SettingsCategory.PLUS) }
                )
            }
        } else {
            val account = viewModel<AccountViewModel>()
            val session by account.session.collectAsStateWithLifecycle()
            val leaving by account.signingOut.collectAsStateWithLifecycle()
            val left by account.signedOut.collectAsStateWithLifecycle()
            LaunchedEffect(left) { if (left) onSignedOut() }
            val month = if (plus.active) monthWatched(viewModel()) else null
            SettingsHub(
                name = watcher?.name ?: session?.user?.displayName ?: session?.user?.email ?: "Your ArcTV",
                line = listOfNotNull(planName(plus), month?.let { "$it in the last 30 days" }).joinToString(" \u00B7 "),
                watcher = watcher,
                tiles = settingsTiles(plus, month),
                leaving = leaving,
                place = place,
                onPlace = { place = it },
                windowOpen = ask != null || privacy,
                onNavigate = onNavigate,
                onSwitch = { onNavigate(MangoRoutes.PROFILES) },
                onAccount = { onOpen(SettingsCategory.ACCOUNT) },
                onSignOut = account::signOut,
                onTile = { tile ->
                    when {
                        tile.id == PRIVACY -> privacy = true
                        tile.id == SettingsCategory.RECOMMENDATIONS.name && tile.locked -> ask = PICKED_ASK
                        tile.locked -> ask = PLUS_SETTINGS_ASK
                        else -> onOpen(SettingsCategory.valueOf(tile.id))
                    }
                }
            )
        }
        if (privacy) PrivacyWindow { privacy = false }
        ask?.let {
            PlusAskDialog(ask = it, onClose = { ask = null }, onGo = {
                ask = null
                onOpen(SettingsCategory.PLUS)
            })
        }
    }
}

@Composable
private fun monthWatched(stats: StatsViewModel): String? {
    val state by stats.state.collectAsStateWithLifecycle()
    return (state as? StatsUiState.Ready)?.stats?.last30DaysMs?.takeIf { it > 0 }?.let(::formatDuration)
}

internal fun planName(plus: PlusStatus): String? = when {
    !plus.active -> if (plus.paywall) "Free plan" else null
    !plus.paywall -> "ArcTV Plus, early access"
    plus.plan != null && plus.plan != "early_access" -> "ArcTV Plus, ${plus.plan}"
    else -> "ArcTV Plus"
}

/** A tile: a page's name, and what it is set to now (or what it is for). */
internal data class SettingsTile(val id: String, val icon: ImageVector, val title: String, val value: String, val locked: Boolean = false)

private val TileOrder = listOf(
    SettingsCategory.PLUS, SettingsCategory.STATS, SettingsCategory.LAYOUT, SettingsCategory.ADDONS, SettingsCategory.HOME_ROWS,
    SettingsCategory.BLOCKED_GENRES, SettingsCategory.PLAYER, SettingsCategory.SUBTITLES, SettingsCategory.AUDIO, SettingsCategory.SOUNDS,
    SettingsCategory.UPDATES, SettingsCategory.PLUS_SETTINGS, SettingsCategory.RECOMMENDATIONS
)

/** Hidden rows are counted without the streaming tiles, which are kept in the same list. */
private val StreamingTile = Regex("^streaming(-on)?:.*")

internal fun rowsOff(hidden: Set<String>): String = when (val off = hidden.count { !StreamingTile.matches(it) }) {
    0 -> "All rows on"
    1 -> "1 row off"
    else -> "$off rows off"
}

internal fun blockedLine(genres: List<String>): String = when {
    genres.isEmpty() -> "Nothing blocked"
    genres.size > 2 -> "${genres.take(2).joinToString(", ")} and ${genres.size - 2} more"
    else -> genres.joinToString(", ")
}

@Composable
private fun settingsTiles(plus: PlusStatus, month: String?): List<SettingsTile> {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as MangoTvApplication).container }
    val addons by container.addonRepository.installedAddons.collectAsStateWithLifecycle()
    val rows by container.homeRowPreferencesRepository.preferences.collectAsStateWithLifecycle()
    val blocked by container.blockedGenresRepository.genres.collectAsStateWithLifecycle()
    val player by container.playerPreferencesRepository.preferences.collectAsStateWithLifecycle()
    val sounds by container.soundPreferencesRepository.preferences.collectAsStateWithLifecycle()
    // kept on this TV, and only changed on the pages behind the tiles
    val smart = remember { DevicePlayerPrefs.smartSourcePicking(context) }
    val vlc = remember { DevicePlayerPrefs.defaultPlayer(context) == PreferredPlayer.VLC }
    fun language(code: String?, none: String) = if (code == null) none else SubtitleLanguageOptions.firstOrNull { it.code == code }?.label ?: code
    return TileOrder.map { category ->
        val locked = (category == SettingsCategory.PLUS_SETTINGS || category == SettingsCategory.RECOMMENDATIONS) && !plus.active
        val value = when (category) {
            SettingsCategory.PLUS -> if (plus.active) (if (plus.paywall) "You have Plus" else "Early access") else if (plus.paywall) "Free plan" else "Extra features"
            SettingsCategory.STATS -> month?.let { "$it in 30 days" } ?: "How much you watch"
            SettingsCategory.LAYOUT -> "Modern"
            SettingsCategory.ADDONS -> {
                val off = addons.count { !it.enabled }
                if (addons.isEmpty()) "None installed" else "${addons.size} installed${if (off > 0) ", $off off" else ""}"
            }
            SettingsCategory.HOME_ROWS -> rowsOff(rows.hiddenRowIds)
            SettingsCategory.BLOCKED_GENRES -> blockedLine(blocked)
            SettingsCategory.PLAYER -> if (vlc) "VLC engine" else "Built-in player"
            SettingsCategory.SUBTITLES -> if (player.subtitlesEnabled) "On \u00B7 ${language(player.defaultSubtitleLanguage, "System default")}" else "Off"
            SettingsCategory.AUDIO -> language(player.defaultAudioLanguage, "Automatic")
            SettingsCategory.SOUNDS -> if (sounds.navigationVolume > 0f) "Volume ${(sounds.navigationVolume * 100).roundToInt()}%" else "Off"
            SettingsCategory.UPDATES -> "Version ${BuildConfig.VERSION_NAME}"
            SettingsCategory.PLUS_SETTINGS -> "Smart picking ${if (smart) "on" else "off"}"
            SettingsCategory.RECOMMENDATIONS -> "What shapes your picks"
            SettingsCategory.ACCOUNT -> ""
        }
        SettingsTile(category.name, category.icon, category.title, if (locked) "Only with Plus" else value, locked)
    } + SettingsTile(PRIVACY, Icons.Filled.PrivacyTip, "Privacy", "How your data is used")
}

/** The page of tiles, without what it reads. All of it fits on the screen. */
@Composable
internal fun SettingsHub(
    name: String,
    line: String,
    watcher: Profile?,
    tiles: List<SettingsTile>,
    leaving: Boolean,
    place: String?,
    onPlace: (String) -> Unit,
    windowOpen: Boolean,
    onNavigate: (String) -> Unit,
    onSwitch: () -> Unit,
    onAccount: () -> Unit,
    onSignOut: () -> Unit,
    onTile: (SettingsTile) -> Unit
) {
    val scope = rememberCoroutineScope()
    val nav = remember { FocusRequester() }
    val focus = remember { HashMap<String, FocusRequester>() }
    fun at(spot: String) = focus.getOrPut(spot) { FocusRequester() }
    val buttons = listOfNotNull(SWITCH.takeIf { watcher != null }, ACCOUNT, SIGN_OUT)
    // the button Up from the tiles comes back to
    var button by remember { mutableStateOf(place?.takeIf { it in buttons } ?: buttons.first()) }
    fun go(spot: String?) {
        if (spot != null) scope.launch { at(spot).focusSoon() }
    }
    val tone = watcher.tone
    // On the bar at the top when Settings has just been opened, else where the remote was: before a page, or before a window.
    LaunchedEffect(windowOpen) {
        if (windowOpen) return@LaunchedEffect
        val there = place?.takeIf { it in buttons || tiles.any { tile -> tile.id == it } }
        if (there != null || !nav.focusSoon()) at(there ?: button).focusSoon()
    }

    Column(Modifier.fillMaxSize().background(MangoBackground).pageLight(tone)) {
        TopNavBar(
            transparentBackground = true,
            selectedLabel = "Settings",
            selectedItemFocusRequester = nav,
            contentFocusRequester = at(buttons.first()),
            onItemClick = { label -> routeForNavLabel(label)?.let(onNavigate) },
            onNavigateDown = { go(button) }
        )
        Banner(name, line, watcher, tone) {
            buttons.forEachIndexed { index, spot ->
                val keys = Modifier.onFocusChanged {
                    if (it.hasFocus) {
                        onPlace(spot)
                        button = spot
                    }
                }.onArrows(up = { scope.launch { nav.focusSoon() } }, down = { go(tiles.first().id) }, left = { go(buttons.getOrNull(index - 1)) }, right = { go(buttons.getOrNull(index + 1)) })
                when (spot) {
                    SWITCH -> PillButton("Switch profile", onSwitch, keys, icon = Icons.Filled.SwitchAccount, white = true, height = 34.dp, focusRequester = at(spot), bringIntoViewOnFocus = false)
                    ACCOUNT -> PillButton("Account", onAccount, keys, icon = Icons.Filled.AccountCircle, height = 34.dp, focusRequester = at(spot), bringIntoViewOnFocus = false)
                    else -> PillButton(if (leaving) "Signing Out\u2026" else "Sign Out", onSignOut, keys, icon = Icons.Filled.Logout, height = 34.dp, focusRequester = at(spot), bringIntoViewOnFocus = false)
                }
            }
        }
        Column(Modifier.padding(start = MangoDimens.ScreenPaddingHorizontal, end = MangoDimens.ScreenPaddingHorizontal, top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            tiles.chunked(ACROSS).forEachIndexed { row, line ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    line.forEachIndexed { column, tile ->
                        val index = row * ACROSS + column
                        // a shorter last row is reached at its end from the tiles past it
                        val below = if (index + ACROSS <= tiles.lastIndex) index + ACROSS else if (row < tiles.lastIndex / ACROSS) tiles.lastIndex else -1
                        val keys = Modifier.onFocusChanged { if (it.hasFocus) onPlace(tile.id) }.onArrows(
                            up = { go(if (row == 0) button else tiles[index - ACROSS].id) }, down = { go(tiles.getOrNull(below)?.id) },
                            left = { if (column > 0) go(tiles[index - 1].id) }, right = { if (column < line.lastIndex) go(tiles[index + 1].id) }
                        )
                        Tile(tile, at(tile.id), { onTile(tile) }, keys.weight(1f))
                    }
                    repeat(ACROSS - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private const val ACROSS = 5

@Composable
private fun Banner(name: String, line: String, watcher: Profile?, tone: Color, buttons: @Composable () -> Unit) {
    // a rich shade of the picture's colour, never so light that white words are hard to read, turning towards its neighbour in the rainbow
    val colours = remember(tone) { Brush.horizontalGradient(0f to tone.shade(0.41f, 0.2f), 0.58f to tone.shade(0.4f, 0.17f, tone.turn), 1f to tone.shade(0.27f, 0.1f, tone.turn * 1.5f)) }
    Box(Modifier.padding(horizontal = MangoDimens.ScreenPaddingHorizontal).fillMaxWidth().height(118.dp).clip(RoundedCornerShape(20.dp)).background(colours)) {
        if (watcher != null) Image(
            painterResource(avatarById(watcher.avatar).res), contentDescription = null,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 34.dp).requiredSize(200.dp).graphicsLayer {
                alpha = 0.26f
                compositingStrategy = CompositingStrategy.Offscreen
            }.drawWithContent {
                drawContent()
                drawRect(Brush.radialGradient(0.3f to Color.Black, 1f to Color.Transparent, center = center, radius = size.width / 2), blendMode = BlendMode.DstIn)
            }
        )
        Row(Modifier.fillMaxHeight().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            if (watcher != null) ProfileAvatarTile(avatar = watcher.avatar, size = 84.dp, cornerRadius = 18.dp)
            else Box(Modifier.size(84.dp).background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.AccountCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(58.dp))
            }
            Column {
                Text(name, color = Color.White, style = pageText(24f, 28f), fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 620.dp))
                if (line.isNotEmpty()) Text(line, color = Color.White.copy(alpha = 0.88f), style = pageText(12.5f), maxLines = 1)
                Row(Modifier.padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) { buttons() }
            }
        }
    }
}

@Composable
private fun Tile(tile: SettingsTile, requester: FocusRequester, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) Ink else Color.White
    TvFocusSurface(
        onClick = onClick,
        modifier = modifier.height(90.dp).semantics { contentDescription = if (tile.locked) "${tile.title}, only for ArcTV Plus" else tile.title },
        shape = RoundedCornerShape(15.dp), backgroundColor = if (focused) Color.White else Color.White.copy(alpha = 0.085f),
        borderWidth = 0.dp, focusedScale = 1.04f, focusedElevation = 0f, focusRequester = requester, bringIntoViewOnFocus = false,
        onFocusChanged = { focused = it }
    ) {
        val faint = if (tile.locked && !focused) 0.6f else 1f
        Icon(tile.icon, contentDescription = null, tint = ink.copy(alpha = faint), modifier = Modifier.padding(start = 13.dp, top = 12.dp).size(22.dp))
        val mark = if (tile.locked) Icons.Filled.Lock else if (focused) Icons.Filled.ArrowForward else null
        if (mark != null) Icon(mark, contentDescription = null, tint = ink, modifier = Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 13.dp).size(16.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 13.dp, end = 10.dp, bottom = 10.dp)) {
            Text(tile.title, color = ink.copy(alpha = faint), style = pageText(14.5f, 18.5f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(tile.value, color = if (focused) Ink.copy(alpha = 0.76f) else Color.White.copy(alpha = 0.78f), style = pageText(12f, 16f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun Modifier.pageLight(tone: Color) = drawBehind {
    light(tone.copy(alpha = 0.42f), Offset(0f, -size.height * 0.08f), size.width * 0.44f, size.height * 0.5f)
    light(tone.copy(alpha = 0.24f), Offset(size.width * 0.78f, -size.height * 0.22f), size.width * 0.52f, size.height * 0.48f)
}

/**
 * A page of Settings in the modern layout: its name and its settings, lit by the colour behind the profile picture. The remote starts on [content], the page's first
 * setting, which may take a moment to be there; it goes there again when the one it was on is gone (a list that was cleared).
 */
@Composable
internal fun SettingsPage(title: String, subtitle: String, tone: Color, content: FocusRequester, key: Any? = title, settings: @Composable ColumnScope.() -> Unit) {
    var inside by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key, inside) {
        if (inside) return@LaunchedEffect
        content.focusSoon()
        while (true) {
            delay(150)
            runCatching { content.requestFocus() }
        }
    }
    CompositionLocalProvider(LocalModernLook provides true) {
        TolerantBringIntoView(slackDp = 3, bottomInsetDp = 64, topInsetDp = 14) {
            Box(Modifier.fillMaxSize().background(MangoBackground).pageLight(tone), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 776.dp).fillMaxSize().padding(top = 26.dp).onFocusChanged { inside = it.hasFocus }) {
                    Text(title, color = Color.White, style = pageText(26f, 31f), fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 8.dp))
                    Text(subtitle, color = Color.White.copy(alpha = 0.8f), style = pageText(13f), modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
                    settings()
                }
            }
        }
    }
}
