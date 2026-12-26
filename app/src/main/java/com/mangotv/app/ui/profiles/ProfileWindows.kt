package com.mangotv.app.ui.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mangotv.app.data.profile.AVATARS
import com.mangotv.app.data.profile.KIND_ADULT
import com.mangotv.app.data.profile.KIND_KIDS
import com.mangotv.app.data.profile.PIN_LENGTH
import com.mangotv.app.data.profile.PROFILE_NAME_MAX
import com.mangotv.app.data.profile.Profile
import com.mangotv.app.ui.components.ClickSound
import com.mangotv.app.ui.components.Ink
import com.mangotv.app.ui.components.PillButton
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.components.TypeField
import com.mangotv.app.ui.components.focusRing
import com.mangotv.app.ui.components.focusSoon
import com.mangotv.app.ui.components.pageText
import com.mangotv.app.ui.theme.ErrorCoral

/** The PIN window of the modern layout: the profile's picture and four boxes that fill up, and keys to press beside them. The original's is [PinPad]. */
@Composable
internal fun PinWindow(avatar: String, title: String, message: String?, resetKey: Any?, onComplete: (String) -> Unit, onCancel: () -> Unit) {
    var digits by remember(resetKey) { mutableStateOf("") }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.focusSoon() }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(30.dp)) {
        Column(Modifier.width(236.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ProfileAvatarTile(avatar = avatar, size = 84.dp, cornerRadius = 18.dp)
            Text(title, color = Color.White, style = pageText(19f, 24f), fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 13.dp))
            Row(Modifier.padding(top = 14.dp).semantics { contentDescription = "${digits.length} of $PIN_LENGTH digits" }, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                repeat(PIN_LENGTH) { index ->
                    Box(
                        Modifier.size(44.dp, 50.dp).background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(11.dp))
                            .then(if (index == digits.length) Modifier.border(2.dp, Color.White, RoundedCornerShape(11.dp)) else Modifier),
                        contentAlignment = Alignment.Center
                    ) { if (index < digits.length) Box(Modifier.size(11.dp).background(Color.White, CircleShape)) }
                }
            }
            Text(message.orEmpty(), color = ErrorCoral, style = pageText(13f, 17f), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 9.dp).height(34.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            fun press(digit: String) {
                if (digits.length >= PIN_LENGTH) return
                digits += digit
                if (digits.length == PIN_LENGTH) onComplete(digits)
            }
            listOf("123", "456", "789").forEachIndexed { row, keys ->
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    keys.forEachIndexed { column, digit -> PinWindowKey(digit.toString(), if (row + column == 0) first else null) { press(digit.toString()) } }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                PinWindowKey("Delete") { digits = digits.dropLast(1) }
                PinWindowKey("0") { press("0") }
                PinWindowKey("Cancel", onClick = onCancel)
            }
        }
    }
}

@Composable
private fun PinWindowKey(label: String, requester: FocusRequester? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    TvFocusSurface(
        onClick = onClick,
        modifier = Modifier.size(74.dp, 50.dp).semantics { contentDescription = label },
        shape = RoundedCornerShape(12.dp), backgroundColor = if (focused) Color.White else Color.White.copy(alpha = 0.1f),
        borderWidth = 0.dp, focusedScale = 1f, focusedElevation = 0f, focusRequester = requester,
        onFocusChanged = { focused = it }
    ) {
        val ink = if (focused) Ink else Color.White
        if (label == "Delete") Icon(Icons.Filled.Backspace, contentDescription = null, tint = ink, modifier = Modifier.align(Alignment.Center).size(20.dp))
        else Text(label, color = ink, style = pageText(if (label.length > 1) 13.5f else 20f), fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
    }
}

/** Where the remote starts when the form of the edit window is (again) on the screen. */
internal enum class FormStart { NAME, PIN }

/** The add and edit window of the modern layout: the card as it will look, live, beside the choices. All it does is up to [ProfilesScreen]'s editor. */
@Composable
internal fun ProfileForm(
    existing: Profile?,
    name: String, onName: (String) -> Unit,
    avatar: String, onAvatar: (String) -> Unit,
    kind: String, onKind: (String) -> Unit,
    willHavePin: Boolean, onSetPin: () -> Unit, onRemovePin: () -> Unit,
    error: String?, busy: Boolean, start: FormStart,
    onSave: () -> Unit, onRemove: () -> Unit, onClose: () -> Unit
) {
    val nameField = remember { FocusRequester() }
    val pinButton = remember { FocusRequester() }
    val pictures = remember { FocusRequester() }
    val keep = remember { FocusRequester() }
    val removeButton = remember { FocusRequester() }
    var asking by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { (if (start == FormStart.PIN) pinButton else nameField).focusSoon() }
    LaunchedEffect(asking) { if (asking) keep.focusSoon() else if (asked) removeButton.focusSoon() }
    val label = pageText(12.5f)
    val quiet = Color.White.copy(alpha = 0.78f)
    Column {
        Text(if (existing == null) "Add profile" else "Edit ${existing.name}", color = Color.White, style = pageText(21f, 26f), fontWeight = FontWeight.ExtraBold)
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            CardPreview(name.trim().ifEmpty { "Name" }, avatar, 168.dp)
            Column(Modifier.width(474.dp)) {
                TypeField(name, { if (it.length <= PROFILE_NAME_MAX) onName(it) }, "Name", nameField, height = 40.dp, onUp = {}, onDown = { runCatching { pictures.requestFocus() } }, onNext = { runCatching { pictures.requestFocus() } })
                Text("Picture", color = quiet, style = label, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AVATARS.chunked(8).forEach { line ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { line.forEach { one -> PictureChoice(one.id, one.label, one.id == avatar, if (one.id == AVATARS.first().id) pictures else null) { onAvatar(one.id) } } }
                    }
                }
                Text("Who is it for?", color = quiet, style = label, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 11.dp, bottom = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    KindPill("Adult", kind == KIND_ADULT) { onKind(KIND_ADULT) }
                    if (existing?.isDefault != true) KindPill("Kids", kind == KIND_KIDS) { onKind(KIND_KIDS) }
                    Text(
                        if (existing?.isDefault == true) "The account\u2019s own profile is always an adult profile." else "A kids profile hides horror, thriller, crime, war and mystery titles, and has no Settings.",
                        color = quiet, style = pageText(12f, 15.5f), modifier = Modifier.weight(1f)
                    )
                }
                Row(Modifier.padding(top = 13.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (willHavePin) "Locked with a PIN" else "Lock with a PIN", color = Color.White, style = pageText(14f), fontWeight = FontWeight.Bold)
                        Text("Asked when this profile is opened, changed or removed.", color = quiet, style = pageText(12f))
                    }
                    PillButton(if (willHavePin) "Change PIN" else "Set a PIN", onSetPin, icon = Icons.Filled.Lock, height = 34.dp, focusRequester = pinButton)
                    if (willHavePin) PillButton("Remove PIN", { onRemovePin(); runCatching { pinButton.requestFocus() } }, height = 34.dp)
                }
                Text(if (busy) "Working\u2026" else error.orEmpty(), color = if (busy) quiet else ErrorCoral, style = pageText(13f), fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = 7.dp).height(18.dp))
                if (asking && existing != null) Row(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Remove ${existing.name}? Its My List, Continue Watching, settings and recommendations are deleted for good.", color = Color.White, style = pageText(12f, 15.5f), modifier = Modifier.weight(1f))
                    PillButton("Keep it", { asking = false }, icon = Icons.Filled.Check, height = 36.dp, focusRequester = keep)
                    PillButton("Remove", { asking = false; onRemove() }, icon = Icons.Filled.Delete, white = true, height = 36.dp)
                } else Row(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(if (existing == null) "Create" else "Save", onSave, icon = Icons.Filled.Check, white = true, height = 36.dp)
                    PillButton("Cancel", onClose, icon = Icons.Filled.Close, height = 36.dp, clickSound = ClickSound.BACK)
                    Spacer(Modifier.weight(1f))
                    if (existing != null && !existing.isDefault) PillButton("Remove", { asked = true; asking = true }, icon = Icons.Filled.Delete, height = 36.dp, focusRequester = removeButton)
                }
            }
        }
    }
}

@Composable
private fun PictureChoice(avatar: String, label: String, chosen: Boolean, requester: FocusRequester?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(Modifier.size(50.dp)) {
        TvFocusSurface(
            onClick = onClick,
            modifier = Modifier.size(50.dp).focusRing(11.dp) { if (focused) 1f else 0f }.semantics { contentDescription = label; selected = chosen },
            shape = RoundedCornerShape(11.dp), borderWidth = 0.dp, focusedScale = 1f, focusedElevation = 0f, focusRequester = requester,
            onFocusChanged = { focused = it }
        ) { ProfileAvatarTile(avatar = avatar, size = 50.dp, cornerRadius = 11.dp) }
        // a tick, so the chosen one is not taken for the one the remote is on
        if (chosen) Box(Modifier.align(Alignment.BottomEnd).padding(3.dp).size(18.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = Ink, modifier = Modifier.size(13.dp))
        }
    }
}

@Composable
private fun KindPill(text: String, chosen: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    TvFocusSurface(
        onClick = onClick,
        modifier = Modifier.focusRing { if (focused) 1f else 0f }.height(34.dp).semantics { selected = chosen },
        shape = RoundedCornerShape(50), backgroundColor = if (chosen) Color.White else Color.White.copy(alpha = 0.12f),
        borderWidth = 0.dp, focusedScale = 1f, focusedElevation = 0f, onFocusChanged = { focused = it }
    ) { Text(text, color = if (chosen) Ink else Color.White, style = pageText(13.5f), fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center).padding(horizontal = 18.dp)) }
}
