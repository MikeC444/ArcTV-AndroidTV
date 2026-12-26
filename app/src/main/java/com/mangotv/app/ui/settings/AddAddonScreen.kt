package com.mangotv.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mangotv.app.ui.components.MangoButton
import com.mangotv.app.ui.components.MangoButtonStyle
import com.mangotv.app.ui.components.QrCodeImage
import com.mangotv.app.ui.components.PillButton
import com.mangotv.app.ui.components.TypeField
import com.mangotv.app.ui.components.pageText
import com.mangotv.app.data.layout.isOriginalLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import com.mangotv.app.ui.theme.ErrorCoral
import com.mangotv.app.ui.theme.TextPrimary
import kotlinx.coroutines.delay

@Composable
fun AddAddonScreen(
    onNavigate: (String) -> Unit,
    onInstalled: () -> Unit,
    viewModel: AddAddonViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pairingUrl by viewModel.pairingUrl.collectAsStateWithLifecycle()
    val navFocusRequester = remember { FocusRequester() }
    val fieldFocusRequester = remember { FocusRequester() }
    var manualUrl by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        viewModel.startPairingServer()
        onDispose { viewModel.stopPairingServer() }
    }

    LaunchedEffect(uiState) {
        if (uiState is AddAddonUiState.Success) {
            delay(1100)
            onInstalled()
        }
    }

    if (!isOriginalLayout()) return ModernAddAddon(uiState, pairingUrl, manualUrl, { manualUrl = it }) { viewModel.installAddon(manualUrl) }
    SettingsScaffold(
        title = "Add Addon",
        onNavigate = onNavigate,
        navFocusRequester = navFocusRequester,
        firstContentFocusRequester = fieldFocusRequester
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "Scan with your phone", color = TextPrimary, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(16.dp))

                val currentPairingUrl = pairingUrl
                if (currentPairingUrl != null) {
                    QrCodeImage(content = currentPairingUrl, modifier = Modifier.size(240.dp))
                    Spacer(Modifier.height(14.dp))
                    Text(text = currentPairingUrl, color = SettingsLook.text2, style = MaterialTheme.typography.bodyMedium)
                } else {
                    Box(
                        modifier = Modifier
                            .size(240.dp)
                            .background(SettingsLook.surface, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = SettingsLook.accent)
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Your phone must be on the same Wi-Fi network as this Fire TV.",
                    color = SettingsLook.text3,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Spacer(Modifier.width(56.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(text = "Or enter the manifest URL directly", color = TextPrimary, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(16.dp))

                TextField(
                    value = manualUrl,
                    onValueChange = { manualUrl = it },
                    placeholder = { Text("https://example.com/manifest.json") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(fieldFocusRequester)
                        .focusProperties { up = navFocusRequester },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = SettingsLook.surface,
                        unfocusedContainerColor = SettingsLook.surface,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = SettingsLook.accent,
                        focusedIndicatorColor = SettingsLook.accent,
                        unfocusedIndicatorColor = SettingsLook.text3
                    )
                )

                Spacer(Modifier.height(18.dp))

                MangoButton(
                    text = "Install",
                    icon = Icons.Filled.CloudUpload,
                    onClick = { viewModel.installAddon(manualUrl) },
                    style = MangoButtonStyle.FILLED,
                    borderColor = TextPrimary
                )

                Spacer(Modifier.height(24.dp))

                when (val state = uiState) {
                    is AddAddonUiState.Idle -> {}
                    is AddAddonUiState.Installing -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = SettingsLook.accent, strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(text = "Installing…", color = SettingsLook.text2, style = MaterialTheme.typography.bodyMedium)
                    }
                    is AddAddonUiState.Success -> Text(
                        text = "${state.addon.manifest.name} installed ✓",
                        color = SettingsLook.accent,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    is AddAddonUiState.Error -> Text(
                        text = "Couldn't install that addon: ${state.message}",
                        color = ErrorCoral,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Start
                    )
                }
            }
        }
    }
}

/** The same in the modern layout: a page like the other pages of Settings. */
@Composable
internal fun ModernAddAddon(state: AddAddonUiState, pairingUrl: String?, address: String, onAddress: (String) -> Unit, onInstall: () -> Unit) {
    val field = remember { FocusRequester() }
    val install = remember { FocusRequester() }
    SettingsPage("Add Addon", "From your phone, or by typing its address", rememberWatcher().tone, field) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.width(290.dp).background(SettingsLook.surface, RoundedCornerShape(18.dp)).padding(20.dp)) {
                Text("Scan with your phone", color = Color.White, style = pageText(17f), fontWeight = FontWeight.Bold)
                Text("It must be on the same Wi-Fi network as this TV.", color = SettingsLook.text2, style = pageText(12.5f, 17f), modifier = Modifier.padding(top = 3.dp, bottom = 14.dp))
                Box(Modifier.size(210.dp).background(SettingsLook.surface, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    if (pairingUrl != null) QrCodeImage(content = pairingUrl, modifier = Modifier.size(210.dp)) else CircularProgressIndicator(color = Color.White)
                }
                Text(pairingUrl.orEmpty(), color = SettingsLook.text2, style = pageText(12.5f), maxLines = 1, modifier = Modifier.padding(top = 10.dp))
            }
            Column(Modifier.weight(1f).background(SettingsLook.surface, RoundedCornerShape(18.dp)).padding(20.dp)) {
                Text("Or type its address", color = Color.White, style = pageText(17f), fontWeight = FontWeight.Bold)
                Text("It ends in manifest.json. Press OK to open the keyboard.", color = SettingsLook.text2, style = pageText(12.5f, 17f), modifier = Modifier.padding(top = 3.dp, bottom = 14.dp))
                TypeField(
                    address, onAddress, "https://example.com/manifest.json", field, keyboardType = KeyboardType.Uri,
                    onNext = onInstall, onUp = {}, onDown = { runCatching { install.requestFocus() } }
                )
                PillButton("Install", onInstall, Modifier.padding(top = 14.dp), icon = Icons.Filled.CloudUpload, white = true, height = 42.dp, focusRequester = install, focusUp = field)
                when (state) {
                    is AddAddonUiState.Idle -> {}
                    is AddAddonUiState.Installing -> Text("Installing\u2026", color = SettingsLook.text2, style = pageText(14f), modifier = Modifier.padding(top = 14.dp))
                    is AddAddonUiState.Success -> Text("${state.addon.manifest.name} installed \u2713", color = Color.White, style = pageText(15f), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
                    is AddAddonUiState.Error -> Text("Couldn't install that addon: ${state.message}", color = ErrorCoral, style = pageText(14f, 19f), modifier = Modifier.padding(top = 14.dp))
                }
            }
        }
    }
}
