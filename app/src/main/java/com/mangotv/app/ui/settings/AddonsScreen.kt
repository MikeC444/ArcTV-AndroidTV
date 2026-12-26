package com.mangotv.app.ui.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.Info
import androidx.compose.foundation.border
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mangotv.app.data.model.InstalledAddon
import com.mangotv.app.ui.components.MangoButton
import com.mangotv.app.ui.components.MangoButtonStyle
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.components.LocalModernLook
import com.mangotv.app.ui.components.pageText
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.TextPrimary

/** SettingsListPadding with a roomier bottom, so the last addon of a long list scrolls fully clear of the screen edge (its outline and scale-up included). */
private val AddonsListPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 96.dp)

/** A ColumnScope extension hosted by SettingsScreen's detail pane -- see AccountSettingsContent's kdoc for why this isn't its own screen anymore. */
@Composable
fun ColumnScope.AddonsSettingsContent(
    onAddAddon: () -> Unit,
    navFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    sidebarFocusRequester: FocusRequester,
    viewModel: AddonsViewModel = viewModel()
) {
    val modern = LocalModernLook.current
    val addons by viewModel.installedAddons.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val refreshMessage by viewModel.refreshMessage.collectAsStateWithLifecycle()
    // "Click here for help" on the debrid note: a QR code for a phone.
    var showDebridHelp by remember { mutableStateOf(false) }
    if (showDebridHelp) DebridHelpDialog(onClose = { showDebridHelp = false })
    // Down walks the page in the order it reads: Add Addon, the help link, then the first addon's on/off row (not its bin, which the default focus
    // search would pick, being nearest to the Add Addon button on the right). Right from a row still reaches the bin.
    val helpLinkFocus = remember { FocusRequester() }
    val firstAddonFocus = remember { FocusRequester() }

    // The "Add Addon" header and the addon list are both items in this one
    // LazyColumn (rather than a static header above a separately-scrolling
    // list) so the whole tab scrolls as a unit -- the header scrolls away
    // with everything else instead of permanently reserving space at the
    // top, leaving more of the screen for addon rows once scrolled.
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
        contentPadding = AddonsListPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Stremio-compatible addons contribute their catalogs directly into Home.",
                    color = SettingsLook.text2,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(20.dp))
                MangoButton(
                    text = "Add Addon",
                    icon = Icons.Filled.Add,
                    onClick = onAddAddon,
                    style = MangoButtonStyle.FILLED,
                    modifier = Modifier.onPreviewKeyEvent { downTo(it, if (modern) firstAddonFocus else helpLinkFocus) },
                    focusRequester = contentFocusRequester,
                    focusUp = navFocusRequester,
                    focusLeft = sidebarFocusRequester,
                    compact = true,
                    borderColor = TextPrimary
                )
            }
        }

        // Same note as the web app: only debrid-backed addons give playable links. After the addons in the modern layout.
        if (!modern) item(key = "debrid_notice") { DebridNotice(onHelp = { showDebridHelp = true }, focusRequester = helpLinkFocus, onDown = firstAddonFocus) }

        if (addons.isEmpty()) {
            item(key = "empty") { EmptyAddonsHint() }
        } else {
            itemsIndexed(addons, key = { _, addon -> addon.manifestUrl }) { index, addon ->
                AddonRow(
                    addon = addon,
                    toggleFocusRequester = if (index == 0) firstAddonFocus else null,
                    focusLeft = sidebarFocusRequester,
                    onToggle = { enabled -> viewModel.setEnabled(addon.manifestUrl, enabled) },
                    onRemove = { viewModel.remove(addon.manifestUrl) }
                )
            }
        }

        if (modern) item(key = "debrid_notice") { DebridNotice(onHelp = { showDebridHelp = true }, focusRequester = helpLinkFocus, onDown = null) }

        // At the bottom, after the last addon: re-reads the account's addons, for ones added on the phone while this app was already open.
        item(key = "refresh") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MangoButton(
                    text = if (refreshing) "Refreshing..." else "Refresh addons",
                    icon = Icons.Filled.Refresh,
                    onClick = { viewModel.refresh() },
                    style = MangoButtonStyle.GLASS,
                    focusLeft = sidebarFocusRequester,
                    compact = true,
                    borderColor = TextPrimary
                )
                refreshMessage?.let {
                    Spacer(Modifier.width(16.dp))
                    Text(text = it, color = SettingsLook.text2, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun DebridNotice(onHelp: () -> Unit, focusRequester: FocusRequester, onDown: FocusRequester?) {
    val shape = RoundedCornerShape(MangoDimens.CardCornerRadius)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(SettingsLook.accent.copy(alpha = 0.08f))
            .border(1.dp, SettingsLook.accent.copy(alpha = 0.25f), shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(Icons.Filled.Info, contentDescription = null, tint = SettingsLook.accent, modifier = Modifier.size(20.dp).padding(top = 2.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Torrent sources play inside Arc TV.") }
                    append(" A debrid service (Real-Debrid, TorBox) is still faster and needs no downloading.")
                },
                color = TextPrimary,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(6.dp))
            // Selectable with the remote; opens a QR code to scan with a phone.
            TvFocusSurface(
                onClick = onHelp,
                modifier = Modifier.onPreviewKeyEvent { onDown != null && downTo(it, onDown) },
                shape = RoundedCornerShape(8.dp),
                focusedScale = 1.04f,
                focusRequester = focusRequester
            ) {
                Text(
                    text = "Click here for help",
                    color = SettingsLook.accent,
                    style = MaterialTheme.typography.labelLarge,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun EmptyAddonsHint() {
    Column {
        Icon(imageVector = Icons.Filled.Extension, contentDescription = null, tint = SettingsLook.text3)
        Spacer(Modifier.height(12.dp))
        Text(
            text = "No addons installed yet",
            color = TextPrimary,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Add a Stremio-compatible addon to bring its catalog into Arc TV.",
            color = SettingsLook.text2,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AddonRow(
    addon: InstalledAddon,
    toggleFocusRequester: FocusRequester?,
    focusLeft: FocusRequester,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit
) {
    val titleColor = if (addon.enabled) TextPrimary else SettingsLook.text3
    val bodyColor = if (addon.enabled) SettingsLook.text2 else SettingsLook.text3
    // The focused addon's description scrolls sideways so all of it can be read; the others stay cut with "..." so the list isn't all moving.
    var focused by remember { mutableStateOf(false) }
    // Two stops per addon, side by side: the whole row is the on/off switch (a bordered, scaled-up row you can't miss, like Home rows),
    // and a separate Remove button to its right. Left always goes back to the category list.
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TvFocusSurface(
            onClick = { onToggle(!addon.enabled) },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            shape = RoundedCornerShape(MangoDimens.CardCornerRadius),
            // A full-width row: the default poster-card scale would push it past the screen's safe margin.
            focusedScale = 1.02f,
            backgroundColor = SettingsLook.surface,
            borderColor = TextPrimary,
            focusRequester = toggleFocusRequester,
            focusLeft = focusLeft,
            onFocusChanged = { focused = it }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (LocalModernLook.current) AddonMark(addon)
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(text = addon.manifest.name, color = titleColor, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.width(10.dp))
                        Text(text = "v${addon.manifest.version}", color = SettingsLook.text3, style = MaterialTheme.typography.labelSmall)
                    }
                    addon.manifest.description?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = it,
                            color = bodyColor,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            // Clipped (not "...") while it scrolls, so the whole text is readable.
                            overflow = if (focused) TextOverflow.Clip else TextOverflow.Ellipsis,
                            modifier = if (focused) Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 800) else Modifier
                        )
                    }
                    if (addon.manifest.types.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = addon.manifest.types.joinToString("  ·  ") { it.replaceFirstChar { c -> c.uppercase() } },
                            color = SettingsLook.text3,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                Spacer(Modifier.width(16.dp))

                // Display only: the row around it takes the press, so focus shows on the whole row rather than as a faint ring on the switch.
                Text(text = if (addon.enabled) "On" else "Off", color = bodyColor, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = addon.enabled,
                    onCheckedChange = null,
                    colors = settingsSwitchColors()
                )
            }
        }

        TvFocusSurface(
            onClick = onRemove,
            shape = if (LocalModernLook.current) CircleShape else RoundedCornerShape(8.dp),
            backgroundColor = if (LocalModernLook.current) SettingsLook.surface else MangoBackground,
            borderColor = TextPrimary
        ) {
            Icon(
                imageVector = Icons.Filled.Delete,
                contentDescription = "Remove ${addon.manifest.name}",
                tint = SettingsLook.text2,
                modifier = Modifier.padding(10.dp)
            )
        }
    }
}

/** An addon's own picture, or its first letter when it has none (or while it can't be loaded). */
@Composable
private fun AddonMark(addon: InstalledAddon) {
    var shown by remember(addon.manifest.logo) { mutableStateOf(false) }
    Box(Modifier.padding(end = 14.dp).size(38.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        if (!shown) Text(addon.manifest.name.trim().take(1).uppercase(), color = Color.White, style = pageText(17f), fontWeight = FontWeight.ExtraBold)
        val pixels = with(LocalDensity.current) { 38.dp.roundToPx() }
        val context = LocalContext.current
        if (addon.manifest.logo != null) AsyncImage(
            model = remember(addon.manifest.logo, pixels) { ImageRequest.Builder(context).data(addon.manifest.logo).size(pixels).build() },
            contentDescription = null, contentScale = ContentScale.Fit, onSuccess = { shown = true }, modifier = Modifier.size(38.dp)
        )
    }
}

/** A Down press moves focus to [target] instead of wherever the default search would go. False (default behaviour) for any other key or when [target] isn't on screen. */
private fun downTo(event: KeyEvent, target: FocusRequester): Boolean =
    event.key == Key.DirectionDown && event.type == KeyEventType.KeyDown && runCatching { target.requestFocus() }.isSuccess
