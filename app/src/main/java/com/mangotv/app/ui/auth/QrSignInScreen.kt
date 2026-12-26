package com.mangotv.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mangotv.app.ui.components.ClickSound
import com.mangotv.app.ui.components.PillButton
import com.mangotv.app.ui.components.QrCodeImage
import com.mangotv.app.ui.components.focusSoon
import com.mangotv.app.ui.components.pageText
import com.mangotv.app.ui.theme.ErrorCoral

/**
 * "Use your phone" on [SignInScreen]: a code to scan. A page of its own (not a part of that one), so that it stops asking the server about the code as soon as it is
 * left; a code nobody used expires there by itself.
 */
@Composable
fun QrSignInScreen(posters: List<String>, onAuthenticated: () -> Unit, onUseEmail: () -> Unit, viewModel: QrSignInViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val slow by viewModel.pollingDegraded.collectAsStateWithLifecycle()
    val authenticated by viewModel.authenticated.collectAsStateWithLifecycle()
    LaunchedEffect(authenticated) { if (authenticated) onAuthenticated() }
    SignInFrame(posters) {
        if (state is QrUiState.MigrationChoice) MigrationQuestion(viewModel::onSyncChosen, viewModel::onStartFreshChosen)
        else PhoneSignIn(state, slow, viewModel.intent == "register", viewModel::startNewQrSession, onUseEmail)
    }
}

/** The page without its view model. */
@Composable
internal fun ColumnScope.PhoneSignIn(state: QrUiState, slow: Boolean, register: Boolean, onRetry: () -> Unit, onUseEmail: () -> Unit) {
    val email = remember { FocusRequester() }
    val again = remember { FocusRequester() }
    val failed = state is QrUiState.Error
    LaunchedEffect(failed) { (if (failed) again else email).focusSoon() }
    PhoneHeading(register)
    Box(Modifier.padding(top = 16.dp).size(210.dp).background(Color.White.copy(alpha = 0.09f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        when (state) {
            is QrUiState.Ready -> QrCodeImage(content = state.activationUrl, modifier = Modifier.size(210.dp))
            is QrUiState.Error -> Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(state.message, color = ErrorCoral, style = pageText(13f, 17f), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 5)
                PillButton("Try again", onRetry, icon = Icons.Filled.Refresh, white = true, height = 36.dp, focusRequester = again)
            }
            else -> CircularProgressIndicator(color = Color.White)
        }
    }
    Column(Modifier.padding(top = 12.dp).widthIn(max = 560.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (state is QrUiState.Ready) {
            Text("Or open this address on your phone:", color = Color.White.copy(alpha = 0.84f), style = pageText(12.5f, 16f))
            Text(state.activationUrl, color = Color.White, style = pageText(13f, 17f), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
        }
        if (slow) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(Icons.Filled.WifiOff, contentDescription = null, tint = Color.White.copy(alpha = 0.84f), modifier = Modifier.size(15.dp))
            Text("Can\u2019t reach the server right now \u2014 still trying\u2026", color = Color.White.copy(alpha = 0.84f), style = pageText(12.5f))
        }
    }
    PillButton("Use email and password", onUseEmail, Modifier.padding(top = 14.dp), icon = Icons.Filled.Password, height = 38.dp, clickSound = ClickSound.BACK, focusRequester = email)
}
