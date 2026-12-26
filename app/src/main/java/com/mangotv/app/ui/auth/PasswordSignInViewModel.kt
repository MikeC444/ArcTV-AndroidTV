package com.mangotv.app.ui.auth

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.network.ApiException
import com.mangotv.app.data.sync.MigrationDecision
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface PasswordAuthMode {
    data object Login : PasswordAuthMode
    data object Register : PasswordAuthMode
}

sealed interface PasswordAuthUiState {
    data object Idle : PasswordAuthUiState
    data object Loading : PasswordAuthUiState
    data class Error(val message: String) : PasswordAuthUiState

    /** Same meaning as QrUiState.MigrationChoice -- see that class's kdoc. Reachable from this path too, since it depends on the device's local data and the account's cloud state, not on how the session was obtained. */
    data object MigrationChoice : PasswordAuthUiState
}

private const val MIN_PASSWORD_LENGTH = 8

/** The longest display name an account can be created with: it is also the account's first profile, whose name has the same limit (the server enforces both). */
private const val MAX_DISPLAY_NAME_LENGTH = 24
private val EMAIL_PATTERN = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+\$")

/**
 * A minimal, deliberately-not-RFC5322-exact check: catches obvious typos
 * (no @, no domain dot, stray whitespace) before wasting a network round
 * trip, without trying to out-validate the server's own zod `.email()`
 * check, which remains the real authority. Plain Kotlin regex rather than
 * android.util.Patterns.EMAIL_ADDRESS specifically so this stays testable
 * on the plain JVM unit tests this project already has (no Robolectric
 * dependency exists here to make an Android-framework class usable in a
 * unit test).
 */
internal fun validateCredentials(email: String, password: String): String? = when {
    email.isBlank() -> "Enter your email address."
    !EMAIL_PATTERN.matches(email.trim()) -> "Enter a valid email address."
    password.length < MIN_PASSWORD_LENGTH -> "Password must be at least $MIN_PASSWORD_LENGTH characters."
    else -> null
}

/** What the page says when signing in did not work. The server only takes a few attempts a minute, and says no more than "Too many requests". */
internal fun signInError(error: Throwable): String =
    if ((error as? ApiException)?.statusCode == 429) "Too many sign-in attempts right now. Wait a minute, then try again."
    else error.message ?: "Something went wrong. Please try again."

/** Creating an account needs a display name, which becomes its first profile; null when this one is fine. */
internal fun validateDisplayName(displayName: String?): String? = when {
    displayName.isNullOrBlank() -> "Enter a display name."
    displayName.trim().length > MAX_DISPLAY_NAME_LENGTH -> "Display name can be at most $MAX_DISPLAY_NAME_LENGTH characters."
    else -> null
}

/**
 * Signing in with an email address and a password, behind ui/auth/SignInScreen.kt; the QR code for a phone is the other way (QrSignInViewModel). Talks to the
 * /auth/register and /auth/login endpoints.
 *
 * [PasswordAuthMode] is which of the page's two tabs is open. It starts on Log In, unless the page was opened with the "intent" argument "register".
 *
 * Deliberately duplicates, rather than shares, QrSignInViewModel's own
 * post-auth migration-decision handling and its exact fire-and-forget-
 * vs-await semantics (see that class's kdoc). Two real call sites isn't
 * yet enough to justify guessing at a shared abstraction's shape; worth
 * revisiting if a third ever appears.
 */
class PasswordSignInViewModel(
    application: Application,
    savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {
    private val container = (application as MangoTvApplication).container
    private val authRepository = container.authRepository
    private val syncManager = container.syncManager
    private val migrationCoordinator = container.firstLoginMigrationCoordinator

    private val initialMode: PasswordAuthMode =
        if (savedStateHandle.get<String>("intent") == "register") PasswordAuthMode.Register else PasswordAuthMode.Login

    private val _mode = MutableStateFlow(initialMode)
    val mode: StateFlow<PasswordAuthMode> = _mode.asStateFlow()

    private val _uiState = MutableStateFlow<PasswordAuthUiState>(PasswordAuthUiState.Idle)
    val uiState: StateFlow<PasswordAuthUiState> = _uiState.asStateFlow()

    private val _authenticated = MutableStateFlow(false)
    val authenticated: StateFlow<Boolean> = _authenticated.asStateFlow()

    fun switchMode(mode: PasswordAuthMode) {
        _mode.value = mode
        _uiState.value = PasswordAuthUiState.Idle
    }

    fun submit(email: String, password: String, displayName: String?) {
        // Creating an account needs a display name (it becomes the account's first profile, which is at most 24 characters long).
        val nameError = if (_mode.value == PasswordAuthMode.Register) validateDisplayName(displayName) else null
        val validationError = nameError ?: validateCredentials(email, password)
        if (validationError != null) {
            _uiState.value = PasswordAuthUiState.Error(validationError)
            return
        }
        viewModelScope.launch {
            _uiState.value = PasswordAuthUiState.Loading
            val result = when (_mode.value) {
                PasswordAuthMode.Login -> authRepository.loginWithPassword(email.trim(), password)
                PasswordAuthMode.Register -> authRepository.registerWithPassword(email.trim(), password, displayName?.trim()?.takeIf { it.isNotEmpty() })
            }
            result.fold(
                onSuccess = { onAuthenticatedSession() },
                onFailure = { error -> _uiState.value = PasswordAuthUiState.Error(signInError(error)) }
            )
        }
    }

    /** The user picked SYNC on the MigrationChoice prompt — see QrSignInViewModel.onSyncChosen()'s identical kdoc. */
    fun onSyncChosen() {
        viewModelScope.launch {
            _uiState.value = PasswordAuthUiState.Loading
            migrationCoordinator.resolveSync()
            _authenticated.value = true
        }
    }

    /** The user picked START FRESH — see QrSignInViewModel.onStartFreshChosen()'s identical kdoc. */
    fun onStartFreshChosen() {
        viewModelScope.launch {
            _uiState.value = PasswordAuthUiState.Loading
            migrationCoordinator.resolveStartFresh()
            _authenticated.value = true
        }
    }

    private suspend fun onAuthenticatedSession() {
        when (migrationCoordinator.decide()) {
            MigrationDecision.NeedsUserChoice -> _uiState.value = PasswordAuthUiState.MigrationChoice
            MigrationDecision.AutoSyncEmptyCloud -> {
                _authenticated.value = true
                migrationCoordinator.resolveSync()
            }
            MigrationDecision.ProceedNormally -> {
                _authenticated.value = true
                syncManager.syncAll()
            }
        }
    }
}
