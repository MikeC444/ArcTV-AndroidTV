package com.mangotv.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mangotv.app.ui.components.ClickSound
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.MangoMotion
import com.mangotv.app.ui.theme.TextPrimary
import kotlin.math.roundToInt

// How much each LEFT/RIGHT press moves the volume row -- 10 presses spans
// silent to full.
private const val VOLUME_STEP = 0.1f

/**
 * A ColumnScope extension hosted by SettingsScreen's detail pane -- see
 * AccountSettingsContent's kdoc for why this isn't its own screen anymore.
 * No sidebarFocusRequester param (unlike its siblings) -- see the
 * focusLeft comment on the volume row below for why it'd never be reached.
 */
@Composable
fun ColumnScope.SoundSettingsContent(
    navFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    viewModel: SoundSettingsViewModel = viewModel()
) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.weight(1f),
        // LazyColumn clips to its own bounds, and every row below fills
        // its full width with no margin of its own -- so a row's focus
        // scale-up (TvFocusSurface, 1.08x) had nowhere to grow into and
        // got clipped flush against the list's left/right edges, and the
        // last row's bottom edge the same way against the list's bottom
        // edge. Same fix as TopNavBar/SourcesScreen: reserve a little
        // headroom via contentPadding for the scale to grow into.
        contentPadding = SettingsListPadding,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item(key = "volume_header") {
            Text(
                text = "Applies to the navigation and click sounds.",
                color = SettingsLook.text2,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        item(key = "volume_row") {
            // No focusLeft wired here (unlike this pane's siblings) --
            // VolumeRow's own onPreviewKeyEvent below already
            // consumes DirectionLeft to lower the volume, so a focusLeft
            // override would never actually be reached.
            VolumeRow(
                label = "Navigation Volume",
                volume = preferences.navigationVolume,
                onTurn = { viewModel.setNavigationVolume((preferences.navigationVolume + it).coerceIn(0f, 1f)) },
                focusRequester = contentFocusRequester,
                focusUp = navFocusRequester
            )
        }
    }
}

/** A volume from 0 to 1. LEFT and RIGHT turn it, by less or more than nothing ([onTurn]). */
@Composable
internal fun VolumeRow(
    label: String,
    volume: Float,
    onTurn: (Float) -> Unit,
    dimmed: Boolean = false,
    focusedScale: Float = MangoMotion.FocusScale,
    focusRequester: FocusRequester? = null,
    focusUp: FocusRequester? = null
) {
    var focused by remember { mutableStateOf(false) }
    val labelColor = if (dimmed) SettingsLook.text3 else if (focused) TextPrimary else SettingsLook.text2

    TvFocusSurface(
        // Nothing to "click" here -- LEFT/RIGHT (intercepted below) is how
        // this row is actually used. clickSound = NONE since a stray
        // DPAD_CENTER/Enter press shouldn't play the click tone for a
        // control that doesn't do anything on select.
        onClick = {},
        clickSound = ClickSound.NONE,
        focusedScale = focusedScale,
        modifier = Modifier
            .fillMaxWidth()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val delta = when (event.key) {
                    Key.DirectionLeft -> -VOLUME_STEP
                    Key.DirectionRight -> VOLUME_STEP
                    else -> return@onPreviewKeyEvent false
                }
                onTurn(delta)
                true
            },
        shape = RoundedCornerShape(MangoDimens.CardCornerRadius),
        backgroundColor = SettingsLook.surface,
        borderColor = TextPrimary,
        focusRequester = focusRequester,
        focusUp = focusUp,
        onFocusChanged = { focused = it }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(imageVector = Icons.Filled.VolumeUp, contentDescription = null, tint = labelColor)
                Spacer(Modifier.width(16.dp))
                Text(
                    text = label,
                    color = labelColor,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${(volume * 100).roundToInt()}%",
                    color = SettingsLook.text2,
                    style = MaterialTheme.typography.labelMedium
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(SettingsLook.surfaceHigh)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(volume.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(if (dimmed) SettingsLook.text3 else SettingsLook.accent)
                )
            }
            if (focused) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "LEFT / RIGHT to adjust",
                    color = SettingsLook.text3,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}
