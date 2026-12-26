package com.mangotv.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Almost black: what is written on white. */
internal val Ink = Color(0xFF08080A)

/** True in the modern layout's own pages that are made of the original's parts (Settings): [MangoButton] is a [PillButton] there. */
val LocalModernLook = staticCompositionLocalOf { false }

@Composable
internal fun pageText(size: Float, line: Float = size * 1.3f): TextStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = size.sp, lineHeight = line.sp)

/** A round button of the modern pages. The quiet ones turn white under the remote; a [white] one gets a ring. */
@Composable
internal fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    white: Boolean = false,
    height: Dp = 38.dp,
    dimmed: Boolean = false,
    clickSound: ClickSound = ClickSound.DEFAULT,
    focusRequester: FocusRequester? = null,
    focusUp: FocusRequester? = null,
    focusDown: FocusRequester? = null,
    focusLeft: FocusRequester? = null,
    bringIntoViewOnFocus: Boolean = true
) {
    var focused by remember { mutableStateOf(false) }
    val bright = white || focused
    val ink = (if (bright) Ink else Color.White).copy(alpha = if (dimmed) 0.5f else 1f)
    TvFocusSurface(
        onClick = onClick,
        modifier = modifier.focusRing { if (focused) 1f else 0f }.height(height),
        shape = RoundedCornerShape(50),
        backgroundColor = if (bright) Color.White.copy(alpha = if (dimmed && !focused) 0.6f else 1f) else Color.White.copy(alpha = 0.14f),
        borderWidth = 0.dp, focusedScale = 1f, focusedElevation = 0f, clickSound = clickSound,
        focusRequester = focusRequester, focusUp = focusUp, focusDown = focusDown, focusLeft = focusLeft, bringIntoViewOnFocus = bringIntoViewOnFocus,
        onFocusChanged = { focused = it }
    ) {
        Row(Modifier.align(Alignment.Center).fillMaxHeight().padding(horizontal = height * 0.47f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (icon != null) Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(height * 0.46f))
            Text(text, color = ink, style = pageText(if (height >= 42.dp) 15f else 13.5f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * A text field of the modern pages. The keyboard only opens when OK is pressed on it: a text field shows it as soon as it has the focus, which on a TV is whenever
 * the remote passes by. Up, down and (from the end of the text) right leave it; [onNext] is what the keyboard's own button does.
 */
@Composable
internal fun TypeField(
    value: String,
    onValue: (String) -> Unit,
    label: String,
    requester: FocusRequester,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 42.dp,
    keyboardType: KeyboardType = KeyboardType.Text,
    hidden: Boolean = false,
    ime: ImeAction = ImeAction.Done,
    onNext: () -> Unit = {},
    onUp: (() -> Unit)? = null,
    onDown: (() -> Unit)? = null,
    onRight: (() -> Unit)? = null,
    /** Goes up by one to open the keyboard here from outside (the field before this one was finished). */
    openOn: Int = 0,
    end: @Composable () -> Unit = {}
) {
    val keyboard = LocalSoftwareKeyboardController.current
    var editing by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    // what is typed, with the cursor: kept here so the cursor stays where it is, and replaced when the text is changed from outside
    var typed by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val shown = if (typed.text == value) typed else TextFieldValue(value, TextRange(value.length))
    LaunchedEffect(editing) { if (editing) keyboard?.show() }
    LaunchedEffect(openOn) {
        if (openOn == 0) return@LaunchedEffect
        requester.focusSoon()
        withFrameNanos { }
        editing = focused
    }
    fun leave() {
        editing = false
        keyboard?.hide()
    }
    val style = pageText(15f).copy(color = Color.White, fontWeight = FontWeight.Medium)
    val corner = 13.dp
    Row(
        Modifier.fillMaxWidth().height(height).focusRing(corner) { if (focused) 1f else 0f }.background(Color(0xE636363D), RoundedCornerShape(corner)).padding(end = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = Color.White.copy(alpha = 0.78f), modifier = Modifier.padding(start = 13.dp).size(18.dp))
        BasicTextField(
            value = shown,
            onValueChange = {
                typed = it
                if (it.text != value) onValue(it.text)
            },
            readOnly = !editing,
            singleLine = true,
            textStyle = style,
            cursorBrush = SolidColor(if (editing) Color.White else Color.Transparent),
            visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ime, autoCorrectEnabled = keyboardType == KeyboardType.Text),
            keyboardActions = KeyboardActions { leave(); onNext() },
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (shown.text.isEmpty()) Text(label, color = Color.White.copy(alpha = 0.74f), style = style.copy(color = Color.Unspecified), maxLines = 1)
                    inner()
                }
            },
            modifier = modifier.weight(1f).padding(start = if (icon != null) 10.dp else 14.dp, end = 8.dp).focusRequester(requester)
                .semantics { contentDescription = label }
                .onFocusChanged {
                    focused = it.isFocused
                    if (!it.isFocused) editing = false
                }
                .onPreviewKeyEvent { event ->
                    val down = event.type == KeyEventType.KeyDown
                    fun go(way: (() -> Unit)?): Boolean {
                        if (way == null) return false
                        if (down) {
                            leave()
                            way()
                        }
                        return true
                    }
                    when (event.key) {
                        Key.DirectionDown -> go(onDown)
                        Key.DirectionUp -> go(onUp)
                        Key.DirectionLeft -> !editing
                        Key.DirectionRight -> if (editing && shown.selection.end < shown.text.length) false else go(onRight ?: {})
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (editing) false else {
                            if (down) {
                                typed = TextFieldValue(value, TextRange(value.length))
                                editing = true
                            }
                            true
                        }
                        else -> false
                    }
                }
        )
        end()
    }
}

/** Focus for something that may only be there a moment from now. */
internal suspend fun FocusRequester.focusSoon(): Boolean {
    repeat(8) {
        withFrameNanos { }
        if (runCatching { requestFocus() }.isSuccess) return true
    }
    return false
}

/** A window of the modern pages, over the dimmed page. Back closes it. */
@Composable
internal fun PageWindow(onClose: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)), contentAlignment = Alignment.Center) {
            Box(modifier.background(Color(0xFF17171C), RoundedCornerShape(20.dp)).padding(horizontal = 26.dp, vertical = 22.dp)) { content() }
        }
    }
}

/** A page for a phone: the TV has no browser, so it is a code to scan, and its address to type in. */
@Composable
internal fun ScanWindow(title: String, text: String, url: String, address: String, onClose: () -> Unit) = PageWindow(onClose) {
    val close = remember { FocusRequester() }
    LaunchedEffect(Unit) { close.focusSoon() }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        QrCodeImage(content = url, modifier = Modifier.size(190.dp))
        Column(Modifier.width(260.dp)) {
            Text(title, color = Color.White, style = pageText(21f, 26f), fontWeight = FontWeight.ExtraBold)
            Text(text, color = Color.White.copy(alpha = 0.82f), style = pageText(13.5f, 19f), modifier = Modifier.padding(top = 7.dp))
            Text(address, color = Color.White, style = pageText(13.5f), fontWeight = FontWeight.Bold, textAlign = TextAlign.Start, modifier = Modifier.padding(top = 9.dp))
            PillButton("Done", onClose, Modifier.padding(top = 16.dp), icon = Icons.Filled.Check, clickSound = ClickSound.BACK, focusRequester = close)
        }
    }
}
