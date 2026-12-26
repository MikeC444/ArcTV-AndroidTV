package com.mangotv.app.ui.player

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.test.platform.app.InstrumentationRegistry
import coil.Coil
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.map.Mapper
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.addon.StremioMetaResponse
import com.mangotv.app.data.addon.toContent
import com.mangotv.app.data.layout.LayoutChoice
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.DebridState
import com.mangotv.app.data.model.Episode
import com.mangotv.app.data.model.ResolutionTier
import com.mangotv.app.data.model.Season
import com.mangotv.app.data.model.Stream
import com.mangotv.app.data.model.PlayerPreferences
import com.mangotv.app.ui.player.overlay.PlayerChoiceOption
import com.mangotv.app.ui.theme.MangoTvTheme
import java.io.File
import java.security.MessageDigest
import java.time.Duration
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The modern player's bar and panels, moved around with the keys of a remote: in the built-in player's own screen (with no video: a desktop has none), and by
 * themselves over a still picture, as that screen shows them. Pictures with -PposterDir and -PscreenshotOut (a desktop render, not a TV's).
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class PlayerBarTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val folder = System.getProperty("poster.dir")?.let(::File)?.takeIf { File(it, "tt4574334.json").exists() }
    private val json = Json { ignoreUnknownKeys = true }
    private fun season(number: Int, count: Int) = Season(number, "Season $number", List(count) { Episode("s$number-e${it + 1}", number, it + 1, "Name $number-${it + 1}", "", null, 45) })
    private val show = folder?.let { json.decodeFromString(StremioMetaResponse.serializer(), File(it, "tt4574334.json").readText()).meta!!.toContent("addon") }
        ?: Content("show", ContentType.TV_SHOW, "Stranger Things", "", null, null, seasons = listOf(season(1, 8), season(2, 9)), providerId = "addon")
    private val second = show.seasons.first { it.seasonNumber == 1 }.episodes[1]
    private val film = Content("film", ContentType.MOVIE, "A Film", "", null, null, year = 1995, ageRating = "PG", runtimeMinutes = 81, providerId = "addon")
    private val stream = Stream(
        "a", "addon", "Torrentio", ResolutionTier.UHD_4K, "4K", "Stranger.Things.S01E02.mkv", "WEB-DL", "HEVC", "Dolby Digital+ 5.1", 6, sizeLabel = "8.4 GB", sizeBytes = 8_400_000_000, url = "https://x.test/a.mkv", debrid = DebridState("RD", true)
    )
    private val group = TrackGroup(Format.Builder().build())
    private val sounds = listOf(AudioTrackOption(group, 0, "English \u2014 5.1", true), AudioTrackOption(group, 1, "Spanish \u2014 5.1", false))
    private val texts = listOf(SubtitleTrackOption(null, null, "Off", false), SubtitleTrackOption(group, 0, "English", true), SubtitleTrackOption(group, 1, "Spanish", false), SubtitleTrackOption(group, 2, "French", false))

    private var phase by mutableStateOf<PlaybackPhase>(PlaybackPhase.Playing)
    private var preferences by mutableStateOf(PlayerPreferences())
    private var left = 0
    private var changed = 0
    private var next: Pair<Int, Int>? = null
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MangoTvApplication

    @Before
    fun clockAndPictures() {
        // The lists' look ahead weighs the test's clock against the real one, and spins until the first has caught up with the second
        SystemClock.setCurrentTimeMillis(System.nanoTime() / 1_000_000 + 600_000)
        if (folder != null) Coil.setImageLoader(
            ImageLoader.Builder(app).components {
                add(Mapper<String, File> { url, _ -> if (url.startsWith("https://")) File(folder, "img/" + MessageDigest.getInstance("MD5").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }) else null })
            }.build()
        )
    }

    @After
    fun leaveNothing() {
        Coil.reset()
        app.container.layoutPreferencesRepository.set(LayoutChoice.MODERN)
    }

    private fun show(page: @androidx.compose.runtime.Composable () -> Unit) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            if (input.inputMode == InputMode.Keyboard) MangoTvTheme { Box(Modifier.fillMaxSize()) { page() } }
        }
        settle()
    }

    /** The built-in player's screen as it is, but for the video. */
    private fun play(content: Content = show, episode: Episode? = second) = show {
        PlaybackContent(
            content = content, episode = episode, stream = stream, resumePositionMs = null, phase = phase, audioTracks = sounds, subtitleTracks = texts, qualityOptions = emptyList(), preferences = preferences,
            onPhaseChanged = {}, onTracksChanged = {}, onAutoplayChange = { preferences = preferences.copy(autoplayNextEpisode = it) }, onSkipIntroChange = { preferences = preferences.copy(skipIntroEnabled = it) },
            onReportProgress = { _, _, _ -> }, health = PlaybackHealthTracker("builtin", null, null, null, null, 1, {}), onPlaceholderVideo = {}, onExternalPlayerChosen = { _, _, _, _ -> },
            onBack = { left++ }, onChangeSource = { changed++ }, onNextEpisode = { s, e -> next = s to e }, onUseVlcEngine = {}, vlcAvailable = true, onRememberPlayer = {}
        )
    }

    private var panels by mutableStateOf<List<PlayerOverlay>>(emptyList())
    private var chosen by mutableStateOf("English")
    private val pressed = ArrayList<String>()

    /** The bar and its panels by themselves. */
    private fun bar() = show {
        val focus = androidx.compose.runtime.remember { BarSpot.entries.associateWith { FocusRequester() } }
        val times = androidx.compose.runtime.remember { BarTimes().apply { position = 1_104_000; length = 3_322_000; buffered = 1_400_000 } }
        AsyncImage(show.backdropUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        LaunchedEffect(panels.isEmpty()) { if (panels.isEmpty()) runCatching { focus.getValue(if (pressed.isEmpty()) BarSpot.PLAY else BarSpot.valueOf(pressed.last())).requestFocus() } }
        PlayerBar(
            show, second, true, times, true, listOf(BarSpot.NEXT, BarSpot.EPISODES, BarSpot.SUBTITLES, BarSpot.AUDIO, BarSpot.SETTINGS), panels.firstOrNull()?.barSpot, panels.isNotEmpty(), focus,
            onPress = {
                pressed += it.name
                panels = when (it) {
                    BarSpot.EPISODES -> listOf(PlayerOverlay.EPISODES)
                    BarSpot.SUBTITLES -> listOf(PlayerOverlay.SUBTITLES)
                    BarSpot.AUDIO -> listOf(PlayerOverlay.AUDIO)
                    BarSpot.SETTINGS -> listOf(PlayerOverlay.SETTINGS)
                    else -> emptyList()
                }
            },
            onSeek = { times.position += it }, onFocused = {}
        )
        panels.lastOrNull()?.let { view ->
            PlayerPanel(
                view,
                PlayerMenus(
                    quality = listOf(MenuChoice("Auto", true) {}, MenuChoice("1080p", false) {}), subtitles = (listOf("Off", "English", "Spanish") + List(24) { "Language $it \u00B7 OpenSubtitles" }).map { MenuChoice(it, it == chosen) { chosen = it; panels = panels.dropLast(1) } },
                    audio = listOf(MenuChoice("English \u2014 5.1", true) {}, MenuChoice("Spanish \u2014 5.1", false) {}), speed = 1f, onSpeed = {}, autoplayNext = true, onAutoplayNext = {}, skipIntro = false, onSkipIntro = {}, passthrough = true, onPassthrough = {},
                    showRemaining = true, onShowRemaining = {}, info = sourceInfo(stream, "Built-in", 2, 3), players = playerChoices(vlc = true, other = true) { pressed += it.name },
                    onChangeSource = { changed++ }, seasons = show.seasons, season = 1, episode = 2, onEpisode = { s, e -> next = s to e }, onOpen = { panels = panels + it }
                )
            )
        }
        BackHandler(panels.isNotEmpty()) { panels = panels.dropLast(1) }
    }

    private fun settle(millis: Long = 900) {
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(millis)
        rule.waitForIdle()
    }
    private fun press(key: Key, times: Int = 1) = repeat(times) {
        rule.onRoot().performKeyInput { pressKey(key) }
        settle(500)
    }
    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle(500)
    }

    private fun on(label: String) = hasText(label, substring = true) or hasContentDescription(label)
    private fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.Text) ?: it.config.getOrNull(SemanticsProperties.ContentDescription) }.toString()
    private fun focusIsOn(label: String) {
        rule.onNode(isFocused() and (on(label) or hasAnyDescendant(on(label))), useUnmergedTree = true).assertExists("focus is not on $label but on ${focused()}")
        val at = rule.onNode(isFocused()).getUnclippedBoundsInRoot()
        assertTrue("$label $at", at.top.value >= 20f && at.bottom.value <= 520f && at.left.value >= 48f && at.right.value <= 912f)
    }
    private fun exists(label: String) = rule.onAllNodes(on(label), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun barIsUp() = exists("Timeline")

    private fun save(name: String) {
        val base = System.getProperty("screenshot.out") ?: return
        val looper = shadowOf(Looper.getMainLooper())
        repeat(14) { Thread.sleep(60); looper.idleFor(Duration.ofMillis(60)); settle(60) }
        settle(2500)
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        repeat(3) {
            rule.runOnUiThread { view.invalidate(); view.draw(Canvas(bitmap)) }
            looper.idleFor(Duration.ofMillis(400)); settle(100)
        }
        bitmap.eraseColor(0)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        File("${base.removeSuffix(".png")}-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `the bar comes up on Play, and Back hides it before it leaves`() {
        play()
        assertFalse(barIsUp())
        press(Key.DirectionCenter)
        assertTrue(barIsUp() && exists("S1 E2"))
        focusIsOn("Pause")
        press(Key.DirectionRight, 2)
        focusIsOn("Next episode")
        back()
        assertFalse(barIsUp())
        assertEquals(0, left)
        press(Key.DirectionUp)
        focusIsOn("Pause")
        back()
        back()
        assertEquals(1, left)
    }

    @Test
    fun `it goes by itself, but not while a menu is open`() {
        play()
        press(Key.DirectionUp)
        press(Key.DirectionRight, 6)
        focusIsOn("Settings")
        press(Key.DirectionCenter)
        focusIsOn("Subtitles")
        settle(12_000)
        assertTrue(barIsUp())
        focusIsOn("Subtitles")
        back()
        focusIsOn("Settings")
        settle(6_000)
        assertFalse(barIsUp())
    }

    @Test
    fun `hidden, left and right move through the video at once`() {
        play()
        press(Key.DirectionRight)
        assertFalse(barIsUp())
        assertTrue(exists("10 seconds \u00BB\u00BB"))
    }

    @Test
    fun `along the bar, and up to the timeline`() {
        play()
        press(Key.DirectionDown)
        press(Key.DirectionLeft, 3)
        focusIsOn("Back 10 seconds")
        press(Key.DirectionUp)
        focusIsOn("Timeline")
        press(Key.DirectionRight)
        focusIsOn("Timeline")
        press(Key.DirectionDown)
        focusIsOn("Back 10 seconds")
        for (name in listOf("Pause", "Forward 10 seconds", "Next episode", "Episodes", "Subtitles", "Audio", "Settings", "Settings")) {
            press(Key.DirectionRight)
            focusIsOn(name)
        }
        press(Key.DirectionLeft, 4)
        press(Key.DirectionCenter)
        assertEquals(1 to 3, next)
    }

    @Test
    fun `settings, what they open and the way back`() {
        play()
        press(Key.DirectionUp)
        press(Key.DirectionRight, 6)
        press(Key.DirectionCenter)
        focusIsOn("Subtitles")
        press(Key.DirectionUp)
        press(Key.DirectionLeft)
        focusIsOn("Subtitles")
        press(Key.DirectionDown, 2)
        focusIsOn("Playback speed")
        press(Key.DirectionCenter)
        focusIsOn("Normal")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        focusIsOn("Playback speed")
        focusIsOn("1.25x")
        press(Key.DirectionDown)
        focusIsOn("Autoplay next episode")
        val before = preferences.autoplayNextEpisode
        press(Key.DirectionCenter)
        assertEquals(!before, preferences.autoplayNextEpisode)
        press(Key.DirectionDown, 4)
        focusIsOn("Source info")
        press(Key.DirectionCenter)
        assertTrue(exists("8.4 GB") && exists("Built-in"))
        back()
        focusIsOn("Source info")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        focusIsOn("Built-in")
        back()
        focusIsOn("Choose player")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(1, changed)
        back()
        focusIsOn("Settings")
    }

    @Test
    fun `a film has no next episode`() {
        play(film, null)
        press(Key.DirectionUp)
        assertTrue(exists("1995 \u2022 PG \u2022 1h 21m"))
        assertFalse(exists("Next episode") || exists("Episodes"))
        press(Key.DirectionRight, 4)
        focusIsOn("Settings")
        press(Key.DirectionCenter)
        assertFalse(exists("Autoplay next episode"))
    }

    @Test
    fun `the error page has the remote`() {
        play()
        press(Key.DirectionUp)
        phase = PlaybackPhase.Error(PlaybackErrorType.NETWORK, "It didn't load.")
        settle()
        assertFalse(barIsUp())
        focusIsOn("Try Again")
        press(Key.DirectionRight)
        focusIsOn("Change Source")
        phase = PlaybackPhase.Playing
        settle()
        press(Key.DirectionUp)
        focusIsOn("Pause")
    }

    @Test
    fun `the original layout keeps its own controls`() {
        app.container.layoutPreferencesRepository.set(LayoutChoice.ORIGINAL)
        play()
        press(Key.DirectionRight)
        assertTrue(exists("Play") || exists("Pause"))
        assertFalse("the new bar", barIsUp())
    }

    @Test
    fun `the panels over the bar`() {
        bar()
        focusIsOn("Pause")
        save("bar")
        press(Key.DirectionUp)
        press(Key.DirectionRight, 3)
        save("timeline")
        press(Key.DirectionDown)
        press(Key.DirectionRight, 4)
        focusIsOn("Subtitles")
        press(Key.DirectionCenter)
        focusIsOn("English")
        save("subtitles")
        press(Key.DirectionDown, 25)
        focusIsOn("Language 23")
        press(Key.DirectionUp, 26)
        focusIsOn("Off")
        press(Key.DirectionCenter)
        assertEquals("Off", chosen)
        focusIsOn("Subtitles")
        press(Key.DirectionRight, 2)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        save("settings")
        press(Key.DirectionDown, 8)
        press(Key.DirectionCenter)
        focusIsOn("Built-in")
        save("players")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals("VLC", pressed.removeAt(pressed.lastIndex))
        back()
        focusIsOn("Choose player")
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        save("info")
        back()
        back()
        focusIsOn("Settings")
    }

    @Test
    fun `the episodes`() {
        bar()
        press(Key.DirectionRight, 3)
        press(Key.DirectionCenter)
        focusIsOn("2. ${second.title}")
        save("episodes")
        press(Key.DirectionUp, 2)
        focusIsOn("Season 1")
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        focusIsOn("1. ${show.seasons.first { it.seasonNumber == 2 }.episodes[0].title}")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(2 to 2, next)
        back()
        focusIsOn("Episodes")
    }
}
