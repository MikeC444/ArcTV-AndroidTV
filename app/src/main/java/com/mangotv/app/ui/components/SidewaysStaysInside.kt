package com.mangotv.app.ui.components

import androidx.compose.foundation.focusGroup
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties

/**
 * Left on the first of a row and right on its last one do nothing: the remote would jump to whatever is nearest on that side, often in the top bar. With [left]
 * or [right] they go there instead.
 */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.sidewaysStaysInside(left: FocusRequester? = null, right: FocusRequester? = null): Modifier = focusProperties {
    exit = { direction ->
        when (direction) {
            FocusDirection.Left -> left ?: FocusRequester.Cancel
            FocusDirection.Right -> right ?: FocusRequester.Cancel
            else -> FocusRequester.Default
        }
    }
}.focusGroup()
