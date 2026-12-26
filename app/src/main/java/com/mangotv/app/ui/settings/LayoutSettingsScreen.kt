package com.mangotv.app.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.layout.LayoutChoice
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.components.focusSoon
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.TextPrimary

private class LayoutOption(val choice: LayoutChoice, val title: String, val text: String)

private val Options = listOf(
    LayoutOption(LayoutChoice.MODERN, "Modern", "A large featured card in its own coloured light, and tall posters that open and play their trailer as you reach them."),
    LayoutOption(LayoutChoice.ORIGINAL, "Original", "The classic Arc TV: a full-width picture at the top, and rows of posters with their names underneath.")
)

private var justChosen = false

/** Settings > Layout: the modern pages or the ones before them. The change shows at once, starting with the bar at the top. */
@Composable
fun ColumnScope.LayoutSettingsContent(navFocusRequester: FocusRequester, contentFocusRequester: FocusRequester, sidebarFocusRequester: FocusRequester) {
    val context = LocalContext.current
    val repository = remember { (context.applicationContext as MangoTvApplication).container.layoutPreferencesRepository }
    val choice by repository.choice.collectAsStateWithLifecycle()
    // Choosing the other layout draws Settings anew in that one: the remote stays on the card that was pressed.
    val second = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (justChosen) (if (choice == Options[0].choice) contentFocusRequester else second).focusSoon()
        justChosen = false
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(SettingsListPadding)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Options.forEachIndexed { index, option ->
                LayoutCard(
                    option = option,
                    chosen = option.choice == choice,
                    onClick = {
                        justChosen = option.choice != choice
                        repository.set(option.choice)
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    focusRequester = if (index == 0) contentFocusRequester else second,
                    focusUp = navFocusRequester,
                    focusLeft = if (index == 0) sidebarFocusRequester else null
                )
            }
        }
        Text(
            text = "You can switch back at any time. This is kept on this TV only.",
            color = SettingsLook.text3,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 14.dp)
        )
    }
}

@Composable
private fun LayoutCard(option: LayoutOption, chosen: Boolean, onClick: () -> Unit, modifier: Modifier, focusRequester: FocusRequester?, focusUp: FocusRequester, focusLeft: FocusRequester?) {
    TvFocusSurface(
        onClick = onClick,
        modifier = modifier.semantics { selected = chosen },
        shape = RoundedCornerShape(14.dp),
        focusedScale = 1.03f,
        backgroundColor = if (chosen) SettingsLook.surfaceHigh else SettingsLook.surface,
        borderColor = TextPrimary,
        borderWidth = 2.5.dp,
        focusRequester = focusRequester,
        focusUp = focusUp,
        focusLeft = focusLeft
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            LayoutPicture(option.choice, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)))
            Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(option.title, color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Box(
                    Modifier.size(22.dp).then(if (chosen) Modifier.background(Color.White, CircleShape) else Modifier.border(2.dp, SettingsLook.text3, CircleShape)),
                    contentAlignment = Alignment.Center
                ) {
                    if (chosen) Icon(Icons.Filled.Check, contentDescription = "Chosen", tint = MangoBackground, modifier = Modifier.size(15.dp))
                }
            }
            Text(option.text, color = SettingsLook.text2, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private val Glow = Color(0xFF1B2A3D)
private val Photo = Color(0xFF3D6187)
private val Tile = Color(0xFF565A66)
private val Mid = Color(0xFF9AA0AD)
private val Bar = Color(0x9908080A)

/** A small drawing of Home in that layout, drawn on a sheet of 320 by 180 (the web app's drawing). */
@Composable
private fun LayoutPicture(of: LayoutChoice, modifier: Modifier) {
    Canvas(modifier) {
        val u = size.width / 320f
        fun box(x: Float, y: Float, w: Float, h: Float, round: Float, color: Color) = drawRoundRect(color, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(round * u))
        fun across(count: Int, x: Float, y: Float, w: Float, h: Float, gap: Float, color: Color) = repeat(count) { box(x + it * (w + gap), y, w, h, 2.5f, color) }
        drawRect(MangoBackground)
        if (of == LayoutChoice.MODERN) {
            drawRect(Glow)
            box(12f, 9f, 16f, 7f, 2f, Mid)
            box(124f, 7f, 22f, 11f, 5.5f, Color.White)
            across(3, 152f, 11f, 16f, 3f, 6f, Mid)
            box(297f, 7f, 11f, 11f, 3f, Mid)
            box(12f, 25f, 296f, 82f, 9f, Photo)
            box(24f, 80f, 72f, 8f, 3f, Color.White)
            box(24f, 93f, 48f, 4f, 2f, Mid)
            across(6, 12f, 114f, 46f, 18f, 4f, Tile)
            across(6, 12f, 140f, 46f, 69f, 4f, Tile)
        } else {
            box(0f, 0f, 320f, 104f, 0f, Photo)
            box(12f, 8f, 18f, 7f, 2f, Color.White)
            box(92f, 5f, 136f, 13f, 6.5f, Bar)
            across(5, 101f, 10f, 18f, 3f, 7f, Color.White)
            box(284f, 6f, 24f, 11f, 5.5f, Mid)
            box(12f, 50f, 80f, 9f, 3f, Color.White)
            box(12f, 65f, 104f, 3.5f, 1.5f, Mid)
            box(12f, 72f, 88f, 3.5f, 1.5f, Mid)
            box(12f, 83f, 34f, 12f, 6f, Color.White)
            box(50f, 83f, 34f, 12f, 6f, Mid)
            across(8, 12f, 114f, 32f, 48f, 6f, Tile)
            across(8, 12f, 167f, 22f, 3.5f, 16f, Mid)
        }
    }
}
