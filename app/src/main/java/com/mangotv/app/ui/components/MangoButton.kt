package com.mangotv.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mangotv.app.ui.theme.FocusBorder
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.ArcBrandGradient
import com.mangotv.app.ui.theme.MangoDimens
import com.mangotv.app.ui.theme.TextPrimary

enum class MangoButtonStyle { FILLED, GLASS, LIGHT }

@Composable
fun MangoButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: MangoButtonStyle = MangoButtonStyle.GLASS,
    focusRequester: FocusRequester? = null,
    focusUp: FocusRequester? = null,
    focusDown: FocusRequester? = null,
    focusLeft: FocusRequester? = null,
    bringIntoViewOnFocus: Boolean = true,
    // Used by the movie detail page to fit its whole layout on one screen
    // without scrolling — every other caller leaves this false, so their
    // buttons are completely unaffected.
    compact: Boolean = false,
    borderColor: Color = FocusBorder,
    // A fully rounded pill whatever the style (the Trailer button matches Play); LIGHT is always a pill.
    pill: Boolean = false,
    // Only set by full-width, list-item-style buttons (e.g. the auth start
    // screen's "Log In"/"Sign Up") — leaving this null preserves the
    // original wrap-content, left-aligned icon+text layout every other
    // caller already relies on.
    trailingIcon: ImageVector? = null,
    // Per-caller solid-color override, e.g. Search's button wanting plain
    // white instead of FILLED's brand gradient without recoloring every
    // other FILLED button (Settings, empty-state retry, ...) app-wide.
    // Null (the default) leaves `style` in full control of both the
    // background and content color, same as before this param existed.
    backgroundOverride: Color? = null,
    // Passed straight through to TvFocusSurface -- e.g. PlaybackErrorOverlay's
    // "Back" button passes ClickSound.BACK.
    clickSound: ClickSound = ClickSound.DEFAULT,
    // Looks switched off (e.g. the Trailer button until a trailer is found) while staying focusable. Done by fading the button's own fill,
    // icon and text -- NOT with Modifier.alpha around it: that wraps the button in a clipped layer, which cut off the focus ring and its
    // scale-up (the "blue outline looks cut out" bug). The focus ring itself is never faded. The gradient fill of FILLED is not faded.
    dimmed: Boolean = false
) {
    if (LocalModernLook.current) return PillButton(
        text, onClick, modifier, icon = icon, white = style != MangoButtonStyle.GLASS, height = if (compact) 36.dp else 42.dp, dimmed = dimmed, clickSound = clickSound,
        focusRequester = focusRequester, focusUp = focusUp, focusDown = focusDown, focusLeft = focusLeft, bringIntoViewOnFocus = bringIntoViewOnFocus
    )
    val dim = if (dimmed) DIMMED_ALPHA else 1f
    val baseContentColor = backgroundOverride?.let { Color.Black } ?: when (style) {
        MangoButtonStyle.FILLED -> MangoBackground
        MangoButtonStyle.LIGHT -> Color.Black
        MangoButtonStyle.GLASS -> TextPrimary
    }
    val contentColor = baseContentColor.copy(alpha = baseContentColor.alpha * dim)
    val buttonHeight = if (compact) 40.dp else 52.dp
    val horizontalPadding = if (compact) 16.dp else 26.dp
    val iconHeight = if (compact) 16.dp else 22.dp
    val iconTextSpacing = if (compact) 6.dp else 10.dp
    val textStyle = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge

    // LIGHT is a full pill (used for the detail page's restyled Play
    // button); FILLED/GLASS keep the app's standard corner radius, used
    // everywhere else (Home's hero, Settings) — this doesn't change their
    // existing shape.
    val shape = if (style == MangoButtonStyle.LIGHT || pill) {
        RoundedCornerShape(percent = 50)
    } else {
        RoundedCornerShape(MangoDimens.ButtonCornerRadius)
    }

    TvFocusSurface(
        onClick = onClick,
        modifier = modifier.height(buttonHeight),
        shape = shape,
        backgroundColor = (backgroundOverride ?: when (style) {
            MangoButtonStyle.GLASS -> Color.White.copy(alpha = 0.12f)
            MangoButtonStyle.LIGHT -> Color.White
            MangoButtonStyle.FILLED -> Color.Transparent
        }).let { it.copy(alpha = it.alpha * dim) },
        backgroundBrush = if (backgroundOverride == null && style == MangoButtonStyle.FILLED) ArcBrandGradient else null,
        focusRequester = focusRequester,
        focusUp = focusUp,
        focusDown = focusDown,
        focusLeft = focusLeft,
        borderColor = borderColor,
        bringIntoViewOnFocus = bringIntoViewOnFocus,
        clickSound = clickSound
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .let { if (trailingIcon != null) it.fillMaxWidth() else it }
                .padding(horizontal = horizontalPadding),
            horizontalArrangement = if (trailingIcon != null) Arrangement.SpaceBetween else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.height(iconHeight)
                )
                Spacer(modifier = Modifier.width(iconTextSpacing))
                Text(
                    text = text,
                    color = contentColor,
                    fontWeight = FontWeight.SemiBold,
                    style = textStyle
                )
            }
            if (trailingIcon != null) {
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.height(iconHeight)
                )
            }
        }
    }
}

/** How faded a [MangoButton] looks when `dimmed`. */
private const val DIMMED_ALPHA = 0.45f
