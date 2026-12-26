package com.mangotv.app.ui.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.HomeSection
import com.mangotv.app.ui.RemotePage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The sign-in page, used with the keys of a remote. Nobody is signed in: the account is made up, and what would be sent is only written down. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class SignInScreenTest : RemotePage() {
    private val poster = Regex("\"poster\":\"([^\"]+)\"")
    private fun posters(file: String) = folder?.let { File(it, file) }?.takeIf { it.exists() }?.readText()?.let { text -> poster.findAll(text).map { it.groupValues[1] }.toList() }.orEmpty()
    private val wall = posters("popular-movie.json").zip(posters("popular-series.json")).flatMap { listOf(it.first, it.second) }

    private var register by mutableStateOf(false)
    private var busy by mutableStateOf(false)
    private var error by mutableStateOf<String?>(null)
    private val done = ArrayList<String>()

    private fun open(guest: Boolean = false) = show {
        SignInFrame(wall) {
            SignInForm(register, { register = it }, busy, error, { email, password, name -> done += "$email/$password/$name" }, { done += if (it) "phone, new" else "phone" }, if (guest) ({ done += "guest" }) else null)
        }
    }

    private fun type(text: String) {
        press(Key.DirectionCenter)
        rule.onNode(isFocused()).performTextInput(text)
        settle()
    }

    @Test
    fun `the phone is first, and every part is reached with the arrows`() {
        open(guest = true)
        focusIsOn("Use your phone")
        assertTrue(exists("Welcome back"))
        save("signin")
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        focusIsOn("Log In")
        press(Key.DirectionDown)
        focusIsOn("Email")
        press(Key.DirectionDown)
        focusIsOn("Password")
        press(Key.DirectionRight)
        focusIsOn("Show password")
        press(Key.DirectionCenter)
        focusIsOn("Hide password")
        press(Key.DirectionLeft)
        focusIsOn("Password")
        press(Key.DirectionDown, 2)
        focusIsOn("Forgot your password?")
        press(Key.DirectionCenter)
        assertTrue(exists("web.arctv.org/forgot-password"))
        focusIsOn("Done")
        save("signin-forgot")
        press(Key.DirectionCenter)
        focusIsOn("Forgot your password?")
        press(Key.DirectionRight, 2)
        focusIsOn("Browse without an account")
        press(Key.DirectionCenter)
        press(Key.DirectionLeft)
        focusIsOn("Privacy Policy")
        press(Key.DirectionCenter)
        assertTrue(exists("arctv.org/privacy"))
        back()
        focusIsOn("Privacy Policy")
        press(Key.DirectionUp, 9)
        focusIsOn("Use your phone")
        assertEquals(listOf("phone", "guest"), done)
    }

    @Test
    fun `the keyboard goes from field to field, and sends the form after the last`() {
        open()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertTrue(register && exists("Create your account") && exists("This is also the name of your first profile."))
        assertFalse(exists("Forgot your password?"))
        press(Key.DirectionDown)
        type("sam@example.com")
        rule.onNode(isFocused()).performImeAction()
        settle()
        focusIsOn("Display name")
        rule.onNode(isFocused()).performTextInput("Sam")
        rule.onNode(isFocused()).performImeAction()
        settle()
        focusIsOn("Password")
        rule.onNode(isFocused()).performTextInput("made-up-1")
        settle()
        assertFalse("the password is not shown", exists("made-up-1"))
        rule.onNode(isFocused()).performImeAction()
        settle()
        focusIsOn("Create Account")
        assertEquals(listOf("sam@example.com/made-up-1/Sam"), done)
        change { error = "An account with this email already exists." }
        save("signup")
        change { busy = true; error = null }
        assertTrue(exists("Creating account\u2026"))
        press(Key.DirectionCenter)
        assertEquals("not sent twice", 1, done.size)
        change { busy = false; register = false }
        assertTrue("what was typed is still there", exists("sam@example.com"))
    }

    @Test
    fun `a field that is only passed does not open the keyboard`() {
        open()
        press(Key.DirectionDown, 2)
        focusIsOn("Email")
        assertTrue(runCatching { rule.onNode(isFocused()).performTextInput("x") }.isFailure || !exists("x"))
        press(Key.DirectionDown)
        focusIsOn("Password")
    }

    @Test
    fun `the code for a phone`() {
        var state by mutableStateOf<QrUiState>(QrUiState.Loading)
        var slow by mutableStateOf(false)
        show { SignInFrame(wall) { PhoneSignIn(state, slow, register = false, onRetry = { done += "again" }, onUseEmail = { done += "email" }) } }
        focusIsOn("Use email and password")
        change { state = QrUiState.Ready("https://web.arctv.org/activate?code=MADE-UP-CODE", Long.MAX_VALUE); slow = true }
        assertTrue(exists("Scan to sign in") && exists("still trying"))
        focusIsOn("Use email and password")
        save("signin-phone")
        press(Key.DirectionCenter)
        change { state = QrUiState.Error("Can't reach the server. Check your connection.") }
        focusIsOn("Try again")
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        focusIsOn("Use email and password")
        change { state = QrUiState.Loading }
        focusIsOn("Use email and password")
        assertEquals(listOf("email", "again"), done)
    }

    @Test
    fun `the question about what is on this TV`() {
        show { SignInFrame(wall) { MigrationQuestion({ done += "sync" }, { done += "fresh" }) } }
        focusIsOn("Sync this device")
        save("signin-question")
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        focusIsOn("Start fresh")
        press(Key.DirectionCenter)
        assertEquals(listOf("sync", "fresh"), done)
    }

    @Test
    fun `the wall takes a poster of each row in turn, and each title once`() {
        fun title(id: String, poster: String? = "p$id") = Content(id, ContentType.MOVIE, id, "", poster, null, providerId = "a")
        val rows = listOf(HomeSection("1", "One", listOf(title("a"), title("b"), title("c"))), HomeSection("2", "Two", listOf(title("a"), title("d", null), title("e"))))
        assertEquals(listOf("pa", "pb", "pc", "pe"), mixPosters(rows, 9))
        assertEquals(listOf("pa", "pb"), mixPosters(rows, 2))
        assertEquals(emptyList<String>(), mixPosters(emptyList(), 9))
    }
}
