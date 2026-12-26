package com.mangotv.app.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.toSize

/**
 * Where a card is on the screen, for the menu that opens beside it. It is only worked out when asked, so a card that has one costs nothing while it scrolls.
 * [corner] is the card's own rounding; [restWidth] its width once the remote has left it, for a poster that is open (null: it is always as wide as it is).
 */
class CardPlace(val corner: Dp, val restWidth: Dp? = null) {
    internal var at: LayoutCoordinates? = null

    /** The card's edges, or null when it is not on the page any more. */
    fun bounds(): Rect? = at?.takeIf { it.isAttached }?.let { Rect(it.positionInRoot(), it.size.toSize()) }
}

/** Keeps [place] up to date with this card. It has to come before anything that moves or resizes the card. */
fun Modifier.cardPlace(place: CardPlace): Modifier = onPlaced { place.at = it }
