package com.mangotv.app.ui.settings

import androidx.lifecycle.ViewModelProvider
import com.mangotv.app.data.plus.PlanPrices
import com.mangotv.app.data.plus.PlanPrice
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import com.mangotv.app.data.stats.HistoryItem
import com.mangotv.app.data.stats.computeStats
import com.mangotv.app.ui.profiles.avatarTone
import java.time.ZoneId
import com.mangotv.app.data.layout.LayoutChoice
import com.mangotv.app.data.plus.PlusStatus
import com.mangotv.app.data.profile.Profile
import com.mangotv.app.ui.RemotePage
import com.mangotv.app.ui.update.UpdateViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings of the modern layout, used with the keys of a remote: its tiles, and the pages behind them (the app's own, for somebody without an account). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class SettingsHubTest : RemotePage() {
    private val pressed = ArrayList<String>()

    /** Settings are only there for somebody with an account: these tests are not to make one up, so the app is only told that this is not a guest. */
    @Before
    fun noGuest() = app.container.guestGate.javaClass.getDeclaredField("isGuest").run {
        isAccessible = true
        set(app.container.guestGate, MutableStateFlow(false))
    }

    @After
    fun asItWas() = app.container.layoutPreferencesRepository.set(LayoutChoice.MODERN)

    private fun tile(category: SettingsCategory, value: String, locked: Boolean = false) = SettingsTile(category.name, category.icon, category.title, value, locked)
    private val tiles = listOf(
        tile(SettingsCategory.PLUS, "You have Plus"), tile(SettingsCategory.STATS, "31h 20m in 30 days"), tile(SettingsCategory.LAYOUT, "Modern"),
        tile(SettingsCategory.ADDONS, "4 installed, 1 off"), tile(SettingsCategory.HOME_ROWS, "2 rows off"), tile(SettingsCategory.BLOCKED_GENRES, "Horror, War and 2 more"),
        tile(SettingsCategory.PLAYER, "VLC engine"), tile(SettingsCategory.SUBTITLES, "On \u00B7 English"), tile(SettingsCategory.AUDIO, "Automatic"),
        tile(SettingsCategory.SOUNDS, "Volume 50%"), tile(SettingsCategory.UPDATES, "Version 0.2.6"), tile(SettingsCategory.PLUS_SETTINGS, "Smart picking on"),
        tile(SettingsCategory.RECOMMENDATIONS, "Only with Plus", locked = true), SettingsTile("privacy", Icons.Filled.PrivacyTip, "Privacy", "How your data is used")
    )

    private fun hub(watcher: Profile?, first: String? = null) = show {
        var place by remember { mutableStateOf(first) }
        SettingsHub(
            watcher?.name ?: "sam@example.com", "ArcTV Plus, yearly \u00B7 31h 20m in the last 30 days", watcher, tiles, leaving = false, place, { place = it }, windowOpen = false,
            onNavigate = { pressed += it }, onSwitch = { pressed += "switch" }, onAccount = { pressed += "account" }, onSignOut = { pressed += "sign out" }, onTile = { pressed += it.title }
        )
    }

    @Test
    fun `the tiles are reached with the arrows, and all of them are on the screen`() {
        hub(Profile("1", "Sam", "raccoon", isDefault = true))
        focusIsOn("Settings")
        save("hub")
        press(Key.DirectionDown)
        focusIsOn("Switch profile")
        press(Key.DirectionRight)
        focusIsOn("Account")
        press(Key.DirectionDown)
        focusIsOn("Arc TV Plus")
        press(Key.DirectionRight, 6)
        focusIsOn("Home Rows")
        press(Key.DirectionDown)
        focusIsOn("Sounds")
        save("hub-tile")
        press(Key.DirectionDown)
        focusIsOn("Privacy")
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        focusIsOn("Privacy")
        press(Key.DirectionCenter)
        press(Key.DirectionLeft)
        focusIsOn("Recommendations, only for ArcTV Plus")
        press(Key.DirectionCenter)
        press(Key.DirectionUp, 3)
        focusIsOn("Account")
        press(Key.DirectionUp)
        focusIsOn("Settings")
        assertEquals(listOf("Privacy", "Recommendations"), pressed)
    }

    @Test
    fun `without profiles, and back from a page`() {
        hub(null, first = SettingsCategory.AUDIO.name)
        focusIsOn("Audio")
        assertFalse(exists("Switch profile"))
        press(Key.DirectionUp, 2)
        focusIsOn("Account")
        save("hub-plain")
    }

    @Test
    fun `what the tiles say`() {
        assertEquals("All rows on", rowsOff(setOf("streaming:netflix", "streaming-on:max")))
        assertEquals("1 row off", rowsOff(setOf("streaming:netflix", "cinemeta:top")))
        assertEquals("2 rows off", rowsOff(setOf("a", "b")))
        assertEquals("Nothing blocked", blockedLine(emptyList()))
        assertEquals("Horror, War", blockedLine(listOf("Horror", "War")))
        assertEquals("Horror, War and 1 more", blockedLine(listOf("Horror", "War", "Music")))
        assertEquals("Free plan", planName(PlusStatus(paywall = true)))
        assertEquals("ArcTV Plus, early access", planName(PlusStatus(active = true)))
        assertEquals("ArcTV Plus, yearly", planName(PlusStatus(active = true, paywall = true, plan = "yearly")))
    }

    private fun settings() = show { SettingsScreen({ pressed += it }, { pressed += "signed out" }, { pressed += "add addon" }, remember { UpdateViewModel(app) }) }

    /** From the tiles (the remote is on the bar at the top): to the tile of this name, and into it. */
    private fun openTile(down: Int, right: Int) {
        press(Key.DirectionDown, down)
        press(Key.DirectionRight, right)
        press(Key.DirectionCenter)
        settle(1500)
    }

    @Test
    fun `Back from a page is the tile it was opened from`() {
        settings()
        openTile(3, 2)
        focusIsOn("Subtitles")
        press(Key.DirectionUp)
        press(Key.DirectionLeft)
        focusIsOn("Subtitles")
        save("page-subtitles")
        press(Key.DirectionDown, 3)
        save("page-subtitles-down")
        back()
        focusIsOn("Subtitles")
        assertTrue(exists("Volume 50%"))
        press(Key.DirectionRight)
        focusIsOn("Audio")
        press(Key.DirectionCenter)
        settle(1500)
        focusIsOn("Audio Passthrough")
        save("page-audio")
        back()
        focusIsOn("Audio")
    }

    @Test
    fun `the text under the plans is wholly on the screen once the remote is on a plan`() {
        // view models are made for the first app there was, which here is an earlier test's
        ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance").apply { isAccessible = true }.set(null, null)
        val plus = app.container.plusRepository
        @Suppress("UNCHECKED_CAST")
        val status = plus.javaClass.getDeclaredField("_status").apply { isAccessible = true }.get(plus) as MutableStateFlow<PlusStatus>
        Thread.sleep(300) // the app reads what it last knew about the account as it starts, and would put that over this
        val before = status.value
        status.value = PlusStatus(paywall = true, prices = PlanPrices(PlanPrice(299, "usd"), PlanPrice(1999, "usd"), PlanPrice(4999, "usd")))
        try {
            settings()
            openTile(2, 0)
            press(Key.DirectionDown, 8)
            focusIsOn("Choose Monthly")
            save("plus-plans")
            fun box(text: String) = rule.onNodeWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNode()
            val footer = box("Arc TV never sees your card")
            assertTrue("${footer.boundsInRoot} of ${footer.size}", footer.boundsInRoot.height >= footer.size.height - 1 && footer.boundsInRoot.bottom < 1040f)
            press(Key.DirectionRight, 2)
            focusIsOn("Get Lifetime")
            press(Key.DirectionDown)
            focusIsOn("Get Lifetime")
            save("plus-lifetime")
            val label = box("Choose Yearly")
            assertTrue("${label.boundsInRoot}", label.boundsInRoot.height >= label.size.height - 1)
            press(Key.DirectionUp)
            save("plus-up")
        } finally {
            status.value = before
        }
    }

    @Test
    fun `the other pages open on their first setting`() {
        settings()
        openTile(2, 0)
        save("page-plus")
        back()
        press(Key.DirectionRight, 3)
        press(Key.DirectionCenter)
        settle(1500)
        focusIsOn("Add Addon")
        save("page-addons")
        back()
        press(Key.DirectionDown)
        press(Key.DirectionLeft, 2)
        press(Key.DirectionCenter)
        settle(1500)
        focusIsOn("VLC engine (recommended)")
        press(Key.DirectionDown)
        save("page-player")
        back()
        press(Key.DirectionRight, 3)
        press(Key.DirectionCenter)
        settle(1500)
        focusIsOn("Navigation Volume")
        back()
        press(Key.DirectionDown)
        press(Key.DirectionLeft, 4)
        press(Key.DirectionCenter)
        settle(1500)
        focusIsOn("Check for updates")
        save("page-updates")
    }

    @Test
    fun `the account's page and the privacy policy`() {
        settings()
        press(Key.DirectionDown)
        focusIsOn("Account")
        press(Key.DirectionCenter)
        settle(1500)
        focusIsOn("Sign Out")
        press(Key.DirectionDown, 2)
        focusIsOn("Privacy policy")
        press(Key.DirectionCenter)
        focusIsOn("Done")
        assertTrue(exists("arctv.org/privacy"))
        save("privacy")
        press(Key.DirectionCenter)
        focusIsOn("Privacy policy")
        save("page-account")
        back()
        focusIsOn("Account")
    }

    @Test
    fun `choosing the other layout stays on the same page and card`() {
        settings()
        openTile(2, 2)
        focusIsOn("Modern")
        save("page-layout")
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        settle(1500)
        assertEquals(LayoutChoice.ORIGINAL, app.container.layoutPreferencesRepository.choice.value)
        assertTrue(exists("PLAYBACK & SOUND"))
        focusIsOn("The classic Arc TV")
        save("original-layout")
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        settle(1500)
        assertFalse(exists("PLAYBACK & SOUND"))
        focusIsOn("Modern")
    }

    @Test
    fun `the numbers of Your stats`() {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        val items = (0 until 70).map { i ->
            val length = if (i % 3 == 0) 6_300_123L else 2_700_321L
            HistoryItem("p", "c$i", isMovie = i % 3 == 0, positionMs = length, durationMs = length, completed = true, watchedAtMs = now - ((i * 7L + (i % 5)) % 80) * day - (i % 4) * 3_600_000L)
        }
        val content = FocusRequester()
        show { SettingsPage("Your stats", "How much you watch, at a glance", avatarTone("penguin"), content) { StatsPanel(computeStats(items, now, ZoneId.systemDefault()), false, content, FocusRequester.Default, Modifier.weight(1f)) } }
        focusIsOn("You've watched")
        save("page-stats")
        press(Key.DirectionLeft)
        press(Key.DirectionUp)
        press(Key.DirectionDown, 3)
        save("page-stats-down")
    }

    @Test
    fun `rows and genres`() {
        settings()
        openTile(2, 4)
        save("page-rows")
        back()
        focusIsOn("Home Rows")
        press(Key.DirectionDown)
        press(Key.DirectionLeft, 4)
        press(Key.DirectionCenter)
        settle(1500)
        save("page-genres")
        back()
        focusIsOn("Blocked Genres")
    }

    @Test
    fun `adding an addon`() {
        var address by mutableStateOf("")
        show { ModernAddAddon(AddAddonUiState.Error("That is not an addon's address"), "http://192.168.1.20:8080/", address, { address = it }, { pressed += "install" }) }
        focusIsOn("https://example.com/manifest.json")
        save("page-add-addon")
        press(Key.DirectionDown)
        focusIsOn("Install")
        press(Key.DirectionCenter)
        press(Key.DirectionUp)
        focusIsOn("https://example.com/manifest.json")
        assertEquals(listOf("install"), pressed)
    }
}
