package com.mangotv.app.ui.search

import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.components.focusRing
import com.mangotv.app.ui.detail.onArrows
import com.mangotv.app.ui.theme.TextSecondary

/** The places in the column at the left that are not in its list; the names of titles are "name:" and the title's id. */
internal const val FIELD = "field"
internal const val CLEAR = "clear"
internal const val NAME = "name:"

internal enum class SideKind { NAME, RECENT, FORGET, SERVICE }

internal class SideEntry(
    val key: String,
    val label: String,
    val kind: SideKind,
    val aside: String? = null,
    val titleId: String? = null,
    val onHold: (() -> Unit)? = null,
    val onClick: () -> Unit
)

/** Puts the remote on a line of the column at the left, and knows which one it was on last. */
internal class SideFocus {
    private val requesters = HashMap<String, FocusRequester>()
    private var key = FIELD
    /** Which line of the list it was; what is in its place when it goes away. */
    var index = 0
        private set

    fun of(key: String) = requesters.getOrPut(key) { FocusRequester() }

    fun on(key: String, index: Int = 0) {
        this.key = key
        this.index = index
    }

    fun last(entries: List<SideEntry>) = if (entries.any { it.key == key }) key else FIELD

    suspend fun go(key: String) {
        repeat(6) {
            if (runCatching { of(key).requestFocus() }.isSuccess) return
            withFrameNanos { }
        }
        if (key != FIELD) runCatching { of(FIELD).requestFocus() }
    }
}

private val FieldHeight = 42.dp
private val RowHeight = 31.dp
private val Ink = Color(0xFF0B0B0E)
private val Corner = 10.dp

/** The field, and the list under it, which scrolls when it is longer than the screen. */
@Composable
internal fun SearchSide(
    text: TextFieldValue,
    onText: (TextFieldValue) -> Unit,
    onSubmit: () -> Unit,
    entries: List<SideEntry>,
    focus: SideFocus,
    pointed: State<String?>,
    onFocus: (key: String, titleId: String?) -> Unit,
    onUp: () -> Unit,
    onRight: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scroll = rememberScrollState()
    val tops = remember { HashMap<String, Int>() }
    var at by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(at, entries) {
        val top = if (at == null || at == entries.firstOrNull()?.key) 0 else tops[at] ?: return@LaunchedEffect
        scroll.animateScrollTo((top - scroll.viewportSize * 2 / 5).coerceIn(0, scroll.maxValue), tween(220))
    }
    fun to(key: String?) {
        if (key != null) runCatching { focus.of(key).requestFocus() }
    }
    Column(modifier) {
        Field(
            text = text, onText = onText, onSubmit = onSubmit, field = focus.of(FIELD), clear = focus.of(CLEAR),
            onFocus = {
                focus.on(it)
                at = null
                onFocus(it, null)
            },
            onUp = onUp, onDown = { to(entries.firstOrNull()?.key) }, onRight = onRight
        )
        Column(Modifier.padding(top = 8.dp).fillMaxWidth().weight(1f).verticalScroll(scroll).padding(bottom = 26.dp)) {
            entries.forEachIndexed { index, entry ->
                key(entry.key) {
                    Column(Modifier.onPlaced { tops[entry.key] = it.positionInParent().y.toInt() }) {
                        val first = entries.getOrNull(index - 1)?.kind.let { it != entry.kind && !(entry.kind == SideKind.FORGET) }
                        if (first && entry.kind == SideKind.RECENT) Head("Recent", "Hold OK to remove one".takeIf { at?.startsWith("recent:") == true })
                        if (first && entry.kind == SideKind.SERVICE) Head("Browse", null)
                        val lit by remember { derivedStateOf { entry.titleId != null && pointed.value == entry.titleId } }
                        Entry(
                            entry, lit, focus.of(entry.key),
                            Modifier.onArrows(up = { to(entries.getOrNull(index - 1)?.key ?: FIELD) }, down = { to(entries.getOrNull(index + 1)?.key) }, left = {}, right = onRight)
                        ) {
                            focus.on(entry.key, index)
                            at = entry.key
                            onFocus(entry.key, entry.titleId)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Head(text: String, aside: String?) = Row(Modifier.fillMaxWidth().height(28.dp).padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
    Text(text, color = TextSecondary, style = small().copy(fontSize = 12.sp), fontWeight = FontWeight.SemiBold)
    if (aside != null) Text(aside, color = TextSecondary, style = small(), maxLines = 1)
}

@Composable
private fun Entry(entry: SideEntry, lit: Boolean, requester: FocusRequester, keys: Modifier, onFocus: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val quiet = entry.kind == SideKind.FORGET
    TvFocusSurface(
        onClick = entry.onClick,
        onLongClick = entry.onHold,
        modifier = keys.fillMaxWidth().height(RowHeight).semantics { contentDescription = entry.label + (entry.aside?.let { ", $it" } ?: "") },
        shape = RoundedCornerShape(9.dp),
        backgroundColor = if (focused) Color.White else Color.White.copy(alpha = if (lit) 0.16f else 0f),
        borderWidth = 0.dp, focusedScale = 1f, focusedElevation = 0f, focusRequester = requester, bringIntoViewOnFocus = false,
        onFocusChanged = {
            focused = it
            if (it) onFocus()
        }
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (entry.kind == SideKind.RECENT) Icon(Icons.Filled.History, contentDescription = null, tint = if (focused) Ink else TextSecondary, modifier = Modifier.size(16.dp))
            Text(
                entry.label, color = if (focused) Ink else if (quiet) TextSecondary else Color.White.copy(alpha = if (lit) 1f else 0.86f),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = if (quiet) 12.sp else 14.sp), fontWeight = if (focused || lit) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            entry.aside?.let { Text(it, color = if (focused) Ink.copy(alpha = 0.7f) else TextSecondary, style = small()) }
        }
    }
}

/**
 * The field. The keyboard only opens when OK is pressed on it (read-only until then: a text field shows the keyboard as soon as it has the focus, which on a TV is
 * whenever the remote passes by). While typing, right moves through the text and goes on to the pictures from its end.
 */
@Composable
private fun Field(text: TextFieldValue, onText: (TextFieldValue) -> Unit, onSubmit: () -> Unit, field: FocusRequester, clear: FocusRequester, onFocus: (String) -> Unit, onUp: () -> Unit, onDown: () -> Unit, onRight: () -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    var editing by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(editing) { if (editing) keyboard?.show() }
    fun leave() {
        editing = false
        keyboard?.hide()
    }
    val style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
    Row(
        Modifier.fillMaxWidth().height(FieldHeight).focusRing(Corner) { if (focused) 1f else 0f }.background(Color.White, RoundedCornerShape(Corner)).padding(start = 12.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = Ink, modifier = Modifier.size(19.dp))
        BasicTextField(
            value = text,
            onValueChange = onText,
            readOnly = !editing,
            singleLine = true,
            textStyle = style,
            cursorBrush = SolidColor(if (editing) Ink else Color.Transparent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                leave()
                onSubmit()
            }),
            decorationBox = { typed ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (text.text.isEmpty()) Text("Search movies and shows", color = Color(0xFF5D5E67), style = style.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color(0xFF5D5E67)), maxLines = 1)
                    typed()
                }
            },
            modifier = Modifier.weight(1f).padding(start = 9.dp).focusRequester(field)
                .semantics { contentDescription = "Search movies and TV shows" }
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocus(FIELD) else editing = false
                }
                .onPreviewKeyEvent { event ->
                    val down = event.type == KeyEventType.KeyDown
                    when (event.key) {
                        Key.DirectionDown -> { if (down) { leave(); onDown() }; true }
                        Key.DirectionUp -> { if (down) { leave(); onUp() }; true }
                        Key.DirectionLeft -> !editing
                        Key.DirectionRight -> if (editing && text.selection.end < text.text.length) false else {
                            if (down) {
                                leave()
                                if (text.text.isNotEmpty()) runCatching { clear.requestFocus() } else onRight()
                            }
                            true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (editing) false else {
                            if (down) {
                                editing = true
                                onText(text.copy(selection = TextRange(text.text.length)))
                            }
                            true
                        }
                        else -> false
                    }
                }
        )
        if (text.text.isNotEmpty()) {
            var on by remember { mutableStateOf(false) }
            TvFocusSurface(
                onClick = {
                    runCatching { field.requestFocus() }
                    onText(TextFieldValue())
                },
                modifier = Modifier.onArrows(up = onUp, down = onDown, left = { runCatching { field.requestFocus() } }, right = onRight).size(28.dp).semantics { contentDescription = "Clear search" },
                shape = CircleShape, backgroundColor = if (on) Ink else Color.Black.copy(alpha = 0.08f), borderWidth = 0.dp, focusedScale = 1f, focusedElevation = 0f, focusRequester = clear, bringIntoViewOnFocus = false,
                onFocusChanged = {
                    on = it
                    if (it) onFocus(CLEAR)
                }
            ) { Icon(Icons.Filled.Close, contentDescription = null, tint = if (on) Color.White else Color(0xFF33343B), modifier = Modifier.align(Alignment.Center).size(16.dp)) }
        }
    }
}
