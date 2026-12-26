package com.mangotv.app.ui.profiles

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import com.mangotv.app.data.profile.avatarById
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** The colour behind a profile picture. */
internal fun avatarTone(avatar: String): Color = Color(avatarById(avatar).tone)

/** How far a deep shade of this colour turns towards its neighbour in the rainbow: yellows and oranges only a little, or they would go brick red. */
internal val Color.turn: Float get() = if (red > 0.78f) 6f else 22f

/** The colour as light as [lightness] (0..1, as the eye sees it), no stronger than [strength], and turned [degrees] around the rainbow. */
internal fun Color.shade(lightness: Float, strength: Float, degrees: Float = 0f): Color {
    val (_, a, b) = convert(ColorSpaces.Oklab)
    val angle = atan2(b, a) - degrees * PI.toFloat() / 180f
    val chroma = hypot(a, b).coerceAtMost(strength)
    return Color(lightness, chroma * cos(angle), chroma * sin(angle), 1f, ColorSpaces.Oklab).convert(ColorSpaces.Srgb)
}

/** A soft round light: [across] and [down] are how far it reaches from [center]. */
internal fun DrawScope.light(color: Color, center: Offset, across: Float, down: Float) = scale(1f, down / across, center) {
    drawRect(
        Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, across),
        topLeft = Offset(center.x - across, center.y - across),
        size = Size(2 * across, 2 * across)
    )
}
