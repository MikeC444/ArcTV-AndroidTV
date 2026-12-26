package com.mangotv.app.ui.profiles

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import com.mangotv.app.data.profile.KIND_ADULT
import com.mangotv.app.data.profile.KIND_KIDS
import com.mangotv.app.data.profile.Profile
import com.mangotv.app.ui.RemotePage
import com.mangotv.app.ui.components.PageWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Who's watching?" of the modern layout and its two windows, used with the keys of a remote. The profiles are made up. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class ProfilesPageTest : RemotePage() {
    private val sam = Profile("1", "Sam", "fox", isDefault = true)
    private val alex = Profile("2", "Alex", "dog", hasPin = true)
    private val robin = Profile("3", "Robin", "octopus", kind = KIND_KIDS)
    private val charlie = Profile("4", "Charlie", "raccoon")
    private var state by mutableStateOf(ProfilesUiState(ready = true, supported = true, plus = true, profiles = listOf(sam, alex, robin, charlie), activeId = "2"))
    private var managing by mutableStateOf(false)
    private var window by mutableStateOf(false)
    private var add by mutableStateOf(true)
    private var canGoBack by mutableStateOf(false)
    private val pressed = ArrayList<String>()

    private fun open() = show {
        ProfilesPage(
            state, managing, null, canGoBack, window,
            onProfile = { pressed += it.name }, onAdd = if (add) ({ pressed += "add" }) else null, onManage = { managing = !managing },
            onSwitchAccount = { pressed += "switch" }, onBack = { pressed += "back" }
        )
    }

    @Test
    fun `it starts on the profile in use, and OK opens the one the remote is on`() {
        open()
        assertTrue(exists("Who\u2019s watching?") && exists("Kids") && exists("PIN"))
        focusIsOn("Alex, locked with a PIN")
        save("who")
        press(Key.DirectionRight)
        focusIsOn("Robin, kids profile")
        save("who-kids")
        press(Key.DirectionCenter)
        press(Key.DirectionLeft, 5)
        focusIsOn("Sam")
        press(Key.DirectionCenter)
        press(Key.DirectionRight, 9)
        focusIsOn("Add profile")
        press(Key.DirectionCenter)
        assertEquals(listOf("Robin", "Sam", "add"), pressed)
    }

    @Test
    fun `up and down reach the buttons, and come back to the same card`() {
        canGoBack = true
        open()
        press(Key.DirectionRight, 2)
        focusIsOn("Charlie")
        press(Key.DirectionUp)
        focusIsOn("Switch account")
        press(Key.DirectionDown)
        focusIsOn("Charlie")
        press(Key.DirectionDown)
        focusIsOn("Manage profiles")
        press(Key.DirectionRight)
        focusIsOn("Back")
        press(Key.DirectionCenter)
        press(Key.DirectionUp)
        focusIsOn("Charlie")
        assertEquals(listOf("back"), pressed)
    }

    @Test
    fun `managing keeps the remote where it is, and so does a window`() {
        open()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertTrue(managing)
        focusIsOn("Done")
        press(Key.DirectionUp)
        focusIsOn("Edit Alex, locked with a PIN")
        save("manage")
        press(Key.DirectionRight, 2)
        change { window = true }
        change { window = false; state = state.copy(profiles = listOf(sam, alex, robin)) } // Charlie was removed
        focusIsOn("Edit Alex, locked with a PIN")
        change { window = true }
        change { window = false }
        focusIsOn("Edit Alex, locked with a PIN")
    }

    @Test
    fun `an account with one profile, and one with as many as there can be`() {
        state = state.copy(plus = false, profiles = listOf(sam), activeId = "1")
        open()
        focusIsOn("Sam")
        assertFalse(exists("Manage profiles"))
        save("one")
        change { add = false; state = state.copy(plus = true, profiles = listOf(sam, alex, robin, charlie, Profile("5", "A quite long profile name", "lion", kind = KIND_KIDS, hasPin = true))) }
        press(Key.DirectionRight, 4)
        focusIsOn("A quite long profile name, kids profile, locked with a PIN")
        assertTrue(exists("up to 5 profiles"))
        save("five")
    }

    @Test
    fun `the PIN window fills its boxes, and starts again after a wrong one`() {
        var message by mutableStateOf<String?>(null)
        val entered = ArrayList<String>()
        show { PageWindow({ pressed += "closed" }) { PinWindow("dog", "Enter PIN for Alex", message, message, { entered += it }, { pressed += "cancel" }) } }
        focusIsOn("1")
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertTrue(exists("2 of 4 digits"))
        save("pin")
        press(Key.DirectionDown)
        press(Key.DirectionCenter, 2)
        assertEquals(listOf("1255"), entered)
        change { message = "That PIN isn\u2019t right." }
        assertTrue(exists("0 of 4 digits") && exists("That PIN isn\u2019t right."))
        press(Key.DirectionCenter)
        press(Key.DirectionDown, 2)
        focusIsOn("0")
        press(Key.DirectionLeft)
        focusIsOn("Delete")
        press(Key.DirectionCenter)
        assertTrue(exists("0 of 4 digits"))
        press(Key.DirectionRight, 2)
        press(Key.DirectionCenter)
        back()
        assertEquals(listOf("cancel", "closed"), pressed)
    }

    @Test
    fun `the edit window shows the card as it will be`() {
        var name by mutableStateOf("Robin")
        var avatar by mutableStateOf("octopus")
        var kind by mutableStateOf(KIND_KIDS)
        show {
            PageWindow({}) {
                ProfileForm(
                    robin, name, { name = it }, avatar, { avatar = it }, kind, { kind = it }, willHavePin = true, onSetPin = { pressed += "pin" }, onRemovePin = { pressed += "no pin" },
                    error = null, busy = false, start = FormStart.NAME, onSave = { pressed += "save" }, onRemove = { pressed += "remove" }, onClose = { pressed += "close" }
                )
            }
        }
        focusIsOn("Name")
        press(Key.DirectionDown)
        focusIsOn("Fox")
        press(Key.DirectionRight, 2)
        press(Key.DirectionCenter)
        assertEquals("dog", avatar)
        save("edit")
        press(Key.DirectionDown, 2)
        focusIsOn("Kids")
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        assertEquals(KIND_ADULT, kind)
        press(Key.DirectionDown)
        focusIsOn("Change PIN")
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        focusIsOn("Remove PIN")
        press(Key.DirectionDown)
        focusIsOn("Remove")
        press(Key.DirectionCenter)
        focusIsOn("Keep it")
        press(Key.DirectionCenter)
        focusIsOn("Remove")
        press(Key.DirectionLeft, 2)
        focusIsOn("Save")
        press(Key.DirectionCenter)
        assertEquals(listOf("pin", "save"), pressed)
    }
}
