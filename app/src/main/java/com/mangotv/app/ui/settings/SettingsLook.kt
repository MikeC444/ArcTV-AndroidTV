package com.mangotv.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import com.mangotv.app.ui.components.LocalModernLook
import com.mangotv.app.ui.theme.ArcAccent
import com.mangotv.app.ui.theme.ArcBrandGradient
import com.mangotv.app.ui.theme.ArcViolet
import com.mangotv.app.ui.theme.MangoBackground
import com.mangotv.app.ui.theme.MangoSurface
import com.mangotv.app.ui.theme.MangoSurfaceHigh
import com.mangotv.app.ui.theme.TextPrimary
import com.mangotv.app.ui.theme.TextSecondary
import com.mangotv.app.ui.theme.TextTertiary

/**
 * The colours of the settings themselves, which are the same in both layouts: solid greys and cyan in the original one, and in the modern one see-through greys (the
 * page's light shows through) with white in the place of the cyan, and greys for text that are lighter.
 */
internal object SettingsLook {
    @Composable @ReadOnlyComposable private fun pick(modern: Color, original: Color) = if (LocalModernLook.current) modern else original
    val surface: Color @Composable @ReadOnlyComposable get() = pick(Color.White.copy(alpha = 0.085f), MangoSurface)
    val surfaceHigh: Color @Composable @ReadOnlyComposable get() = pick(Color.White.copy(alpha = 0.16f), MangoSurfaceHigh)
    /** A window over the page is solid, whatever the page's own greys are. */
    @Composable @ReadOnlyComposable fun window(original: Color): Color = pick(Color(0xFF1C1C21), original)
    val accent: Color @Composable @ReadOnlyComposable get() = pick(Color.White, ArcAccent)
    /** What is drawn on the accent. (The surface's own grey is see-through in the modern look, and white.) */
    val onAccent: Color @Composable @ReadOnlyComposable get() = pick(MangoBackground, MangoSurface)
    val heart: Color @Composable @ReadOnlyComposable get() = pick(Color.White, ArcViolet)
    val text2: Color @Composable @ReadOnlyComposable get() = pick(Color.White.copy(alpha = 0.8f), TextSecondary)
    val text3: Color @Composable @ReadOnlyComposable get() = pick(Color.White.copy(alpha = 0.72f), TextTertiary)
    val brand: Brush @Composable @ReadOnlyComposable get() = if (LocalModernLook.current) SolidColor(Color.White) else ArcBrandGradient
}

/** A switch's colours. In the original layout some are cyan when they are on ([cyan]) and the others white; in the modern one all of them are white. */
@Composable
internal fun settingsSwitchColors(cyan: Boolean = false): SwitchColors = when {
    LocalModernLook.current -> SwitchDefaults.colors(
        checkedThumbColor = MangoBackground, checkedTrackColor = Color.White, checkedBorderColor = Color.White,
        uncheckedThumbColor = Color.White, uncheckedTrackColor = Color.White.copy(alpha = 0.22f), uncheckedBorderColor = Color.Transparent
    )
    cyan -> SwitchDefaults.colors(checkedTrackColor = ArcAccent)
    else -> SwitchDefaults.colors(
        checkedThumbColor = MangoBackground, checkedTrackColor = TextPrimary, checkedBorderColor = TextPrimary,
        uncheckedThumbColor = TextTertiary, uncheckedTrackColor = MangoBackground, uncheckedBorderColor = TextTertiary
    )
}

/** Things to choose from, one under the other in the original layout and [across] to a line in the modern one, so a long list is a short way down. */
internal fun <T> LazyListScope.choices(options: List<T>, across: Int, key: (T) -> Any, option: @Composable (T) -> Unit) =
    items(options.chunked(across), key = { key(it.first()) }) { line ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            line.forEach { Box(Modifier.weight(1f)) { option(it) } }
            repeat(across - line.size) { Spacer(Modifier.weight(1f)) }
        }
    }
