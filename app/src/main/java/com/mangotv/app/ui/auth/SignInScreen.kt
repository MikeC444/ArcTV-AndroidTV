package com.mangotv.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mangotv.app.ui.components.ArcLogo
import com.mangotv.app.ui.components.Choices
import com.mangotv.app.ui.components.Ink
import com.mangotv.app.ui.components.PillButton
import com.mangotv.app.ui.components.ScanWindow
import com.mangotv.app.ui.components.SlideTabs
import com.mangotv.app.ui.components.TvFocusSurface
import com.mangotv.app.ui.components.TypeField
import com.mangotv.app.ui.components.focusSoon
import com.mangotv.app.ui.components.pageText
import com.mangotv.app.ui.detail.onArrows
import com.mangotv.app.ui.settings.PrivacyWindow
import com.mangotv.app.ui.theme.ErrorCoral
import com.mangotv.app.ui.theme.MangoBackground
import kotlinx.coroutines.launch

private const val FORGOT_URL = "https://web.arctv.org/forgot-password"
private const val FORGOT_ADDRESS = "web.arctv.org/forgot-password"

/**
 * Signing in, the same in both layouts (the web app's `Auth.tsx`): Log In and Sign Up on one page over a wall of posters, with a phone as the first and easiest way
 * (typing an address and a password with a remote takes long). [onUsePhone] opens the page with the QR code ([QrSignInScreen]).
 *
 * [onBrowseAsGuest] is there when there is nowhere to go back to (right after signing out); someone sent here from inside the app can press Back.
 */
@Composable
fun SignInScreen(
    posters: List<String>,
    onUsePhone: (register: Boolean) -> Unit,
    onAuthenticated: () -> Unit,
    onBrowseAsGuest: (() -> Unit)?,
    viewModel: PasswordSignInViewModel = viewModel()
) {
    val mode by viewModel.mode.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val authenticated by viewModel.authenticated.collectAsStateWithLifecycle()
    LaunchedEffect(authenticated) { if (authenticated) onAuthenticated() }
    SignInFrame(posters) {
        if (state is PasswordAuthUiState.MigrationChoice) MigrationQuestion(viewModel::onSyncChosen, viewModel::onStartFreshChosen)
        else SignInForm(
            register = mode is PasswordAuthMode.Register,
            onRegister = { viewModel.switchMode(if (it) PasswordAuthMode.Register else PasswordAuthMode.Login) },
            busy = state is PasswordAuthUiState.Loading,
            error = (state as? PasswordAuthUiState.Error)?.message,
            onSubmit = viewModel::submit,
            onUsePhone = onUsePhone,
            onBrowseAsGuest = onBrowseAsGuest
        )
    }
}

/** The page every step of signing in shares: the posters and the logo stay, and the column in the middle changes. */
@Composable
internal fun SignInFrame(posters: List<String>, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().background(MangoBackground)) {
    PosterWall(posters)
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        ArcLogo()
        content()
    }
}

private val FormWidth = 336.dp

@Composable
private fun Heading(title: String, text: String) {
    Text(title, color = Color.White, style = pageText(25f, 30f), fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 9.dp))
    Text(text, color = Color.White.copy(alpha = 0.84f), style = pageText(13f, 17f), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
}

private const val PHONE = "phone"
private const val TABS = "tabs"
private const val EMAIL = "email"
private const val NAME = "name"
private const val PASSWORD = "password"
private const val SUBMIT = "submit"
private const val FOOT = "foot"

private class FootLink(val text: String, val onClick: () -> Unit)

/** The page without its view model. What is typed stays when Log In and Sign Up are switched; the password is never kept with the page's saved state. */
@Composable
internal fun SignInForm(
    register: Boolean,
    onRegister: (Boolean) -> Unit,
    busy: Boolean,
    error: String?,
    onSubmit: (email: String, password: String, name: String) -> Unit,
    onUsePhone: (register: Boolean) -> Unit,
    onBrowseAsGuest: (() -> Unit)?
) {
    var email by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var forgot by remember { mutableStateOf(false) }
    var privacy by remember { mutableStateOf(false) }
    // each goes up by one to open the keyboard on that field, once the one before it is finished
    var openName by remember { mutableIntStateOf(0) }
    var openPassword by remember { mutableIntStateOf(0) }

    val scope = rememberCoroutineScope()
    val focus = remember { HashMap<String, FocusRequester>() }
    fun at(place: String) = focus.getOrPut(place) { FocusRequester() }
    val eye = remember { FocusRequester() }
    var link by remember { mutableIntStateOf(0) }
    val links = listOfNotNull(
        FootLink("Forgot your password?") { forgot = true }.takeIf { !register },
        FootLink("Privacy Policy") { privacy = true },
        onBrowseAsGuest?.let { FootLink("Browse without an account", it) }
    )
    val lines = listOfNotNull(PHONE, TABS, EMAIL, NAME.takeIf { register }, PASSWORD, SUBMIT, FOOT)
    fun go(place: String?) {
        if (place != null) scope.launch { at(if (place == FOOT) "$FOOT${link.coerceAtMost(links.lastIndex)}" else place).focusSoon() }
    }
    fun up(from: String) = go(lines.getOrNull(lines.indexOf(from) - 1))
    fun down(from: String) = go(lines.getOrNull(lines.indexOf(from) + 1))
    fun Modifier.upDown(place: String) = onArrows(up = { up(place) }, down = { down(place) })
    fun submit() {
        if (!busy) onSubmit(email, password, name)
    }
    LaunchedEffect(Unit) { at(PHONE).focusSoon() }

    Heading(if (register) "Create your account" else "Welcome back", if (register) "One account for all your screens" else "Log in to pick up where you left off")
    Column(Modifier.padding(top = 13.dp).width(FormWidth), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PillButton("Use your phone", { onUsePhone(register) }, Modifier.fillMaxWidth().upDown(PHONE), icon = Icons.Filled.QrCode2, white = true, height = 42.dp, focusRequester = at(PHONE))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Spacer(Modifier.weight(1f).height(1.dp).background(Color.White.copy(alpha = 0.22f)))
            Text("or", color = Color.White.copy(alpha = 0.8f), style = pageText(12.5f, 15f))
            Spacer(Modifier.weight(1f).height(1.dp).background(Color.White.copy(alpha = 0.22f)))
        }
        SlideTabs(Choices(listOf("Log In", "Sign Up"), if (register) 1 else 0) { onRegister(it == 1) }, at(TABS), Modifier.upDown(TABS))
        TypeField(
            email, { email = it }, "Email", at(EMAIL), icon = Icons.Filled.Email, height = 40.dp, keyboardType = KeyboardType.Email, ime = ImeAction.Next,
            onNext = { if (register) openName++ else openPassword++ }, onUp = { up(EMAIL) }, onDown = { down(EMAIL) }
        )
        if (register) {
            TypeField(name, { name = it }, "Display name", at(NAME), icon = Icons.Filled.Person, height = 40.dp, ime = ImeAction.Next, onNext = { openPassword++ }, onUp = { up(NAME) }, onDown = { down(NAME) }, openOn = openName)
            Text("This is also the name of your first profile.", color = Color.White.copy(alpha = 0.8f), style = pageText(12f, 14f), modifier = Modifier.fillMaxWidth().padding(start = 4.dp))
        }
        TypeField(
            password, { password = it }, "Password", at(PASSWORD), icon = Icons.Filled.Lock, height = 40.dp, keyboardType = KeyboardType.Password, hidden = !visible, ime = ImeAction.Done,
            onNext = {
                go(SUBMIT)
                submit()
            },
            onUp = { up(PASSWORD) }, onDown = { down(PASSWORD) }, onRight = { scope.launch { eye.focusSoon() } }, openOn = openPassword
        ) {
            Eye(visible, { visible = !visible }, eye, Modifier.onArrows(up = { up(PASSWORD) }, down = { down(PASSWORD) }, left = { go(PASSWORD) }, right = {}))
        }
        if (error != null) Text(error, color = ErrorCoral, style = pageText(13f, 17f), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.fillMaxWidth())
        PillButton(
            if (busy) (if (register) "Creating account\u2026" else "Signing in\u2026") else if (register) "Create Account" else "Log In", ::submit,
            Modifier.fillMaxWidth().upDown(SUBMIT), height = 40.dp, dimmed = busy, focusRequester = at(SUBMIT)
        )
    }
    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        links.forEachIndexed { index, one ->
            PillButton(
                one.text, one.onClick, height = 30.dp, focusRequester = at("$FOOT$index"),
                modifier = Modifier.onFocusChanged { if (it.hasFocus) link = index }.onArrows(
                    up = { up(FOOT) }, down = {},
                    left = { if (index > 0) scope.launch { at("$FOOT${index - 1}").focusSoon() } }, right = { if (index < links.lastIndex) scope.launch { at("$FOOT${index + 1}").focusSoon() } }
                )
            )
        }
    }
    if (forgot) ScanWindow("Forgot your password?", "Point your phone\u2019s camera at the code, or open the address in any browser, to choose a new one. Then log in here with it.", FORGOT_URL, FORGOT_ADDRESS) { forgot = false }
    if (privacy) PrivacyWindow { privacy = false }
}

@Composable
private fun Eye(visible: Boolean, onClick: () -> Unit, requester: FocusRequester, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    TvFocusSurface(
        onClick = onClick,
        modifier = modifier.size(32.dp).semantics { contentDescription = if (visible) "Hide password" else "Show password" },
        shape = CircleShape, backgroundColor = if (focused) Color.White else Color.Transparent, borderWidth = 0.dp, focusedScale = 1f, focusedElevation = 0f,
        focusRequester = requester, onFocusChanged = { focused = it }
    ) { Icon(if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null, tint = if (focused) Ink else Color.White, modifier = Modifier.align(Alignment.Center).size(18.dp)) }
}

/** Asked once when this TV has a watchlist, addons or viewing of its own that the account does not have. */
@Composable
internal fun ColumnScope.MigrationQuestion(onSync: () -> Unit, onStartFresh: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.focusSoon() }
    Text("Sync existing ArcTV data to your account?", color = Color.White, style = pageText(24f, 30f), fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp))
    Text(
        "This device has watchlist, addon, and viewing data that isn\u2019t in this account yet. You can add it to your account, or leave it behind and start fresh with what\u2019s already in the cloud.",
        color = Color.White.copy(alpha = 0.84f), style = pageText(14f, 20f), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp).width(440.dp)
    )
    Column(Modifier.padding(top = 22.dp).width(FormWidth), verticalArrangement = Arrangement.spacedBy(11.dp)) {
        PillButton("Sync this device\u2019s data", onSync, Modifier.fillMaxWidth(), icon = Icons.Filled.Check, white = true, height = 42.dp, focusRequester = first)
        PillButton("Start fresh", onStartFresh, Modifier.fillMaxWidth(), icon = Icons.Filled.Refresh, height = 42.dp)
    }
}

@Composable
internal fun PhoneHeading(register: Boolean) =
    Heading(if (register) "Scan to create your account" else "Scan to sign in", "Point your phone\u2019s camera at the code. This TV signs in by itself when you\u2019re done.")
