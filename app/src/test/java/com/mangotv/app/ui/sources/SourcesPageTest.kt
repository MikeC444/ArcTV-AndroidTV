package com.mangotv.app.ui.sources

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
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
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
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
import androidx.test.platform.app.InstrumentationRegistry
import coil.Coil
import coil.ImageLoader
import coil.map.Mapper
import com.mangotv.app.MangoTvApplication
import com.mangotv.app.data.addon.StremioMetaResponse
import com.mangotv.app.data.addon.toContent
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.DebridState
import com.mangotv.app.data.model.Episode
import com.mangotv.app.data.model.ResolutionTier
import com.mangotv.app.data.model.Season
import com.mangotv.app.data.model.Stream
import com.mangotv.app.data.model.StreamLookup
import com.mangotv.app.ui.player.AudioChannelMode
import com.mangotv.app.ui.theme.MangoTvTheme
import java.io.File
import java.security.MessageDigest
import java.time.Duration
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The sources of a title in the modern layout, moved around with the keys of a remote. The sources are made up; the title is too, or a real one of a folder given with -PposterDir (then saved with -PscreenshotOut; a desktop render, not a TV's). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-xhdpi", sdk = [34])
class SourcesPageTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val folder = System.getProperty("poster.dir")?.let(::File)?.takeIf { File(it, "tt4574334.json").exists() }
    private val json = Json { ignoreUnknownKeys = true }
    private fun real(id: String): Content? = folder?.let { json.decodeFromString(StremioMetaResponse.serializer(), File(it, "$id.json").readText()).meta!!.toContent("addon") }
    private val show = real("tt4574334") ?: Content("show", ContentType.TV_SHOW, "A Show", "", null, null, seasons = listOf(Season(1, "Season 1", listOf(Episode("e2", 1, 2, "Chapter Two", "", null, 45)))), providerId = "addon")

    private val gb = 1_000_000_000L
    private fun stream(id: String, tier: ResolutionTier, tag: String, size: Double, codec: String, audio: String, channels: Int?, debrid: Boolean? = true, seeders: Int? = null, addon: String = "Torrentio", name: String = "$id.$tag") = Stream(
        id = id, providerId = addon, providerLabel = addon, resolutionTier = tier, qualityBadge = if (tier == ResolutionTier.UHD_4K) "4K" else if (tier == ResolutionTier.FHD_1080P) "1080p" else if (tier == ResolutionTier.HD_720P) "720p" else "SD",
        releaseTitle = name, sourceTag = tag, codec = codec, audioTag = audio, audioChannels = channels, sizeLabel = "$size GB", sizeBytes = (size * gb).toLong(), seeders = seeders, seedersLabel = seeders?.toString(),
        url = if (debrid != null) "https://x.test/$id.mkv" else null, infoHash = if (debrid == null) "hash$id" else null, debrid = debrid?.let { DebridState("RD", it) }
    )
    private val all = listOf(
        stream("a", ResolutionTier.UHD_4K, "WEB-DL", 8.4, "HEVC", "Dolby Digital+ 5.1", 6, seeders = 214, name = "Stranger.Things.S01E02.2160p.NF.WEB-DL.DDP5.1.HDR.HEVC-GROUP.mkv"),
        stream("b", ResolutionTier.UHD_4K, "BluRay", 21.7, "HEVC", "Dolby Atmos 7.1", 8, debrid = false, seeders = 63, name = "Stranger.Things.S01E02.2160p.UHD.BluRay.TrueHD.7.1.Atmos.HEVC.mkv"),
        stream("c", ResolutionTier.UHD_4K, "WEBRip", 6.2, "HEVC", "AAC 5.1", 6, addon = "Comet", seeders = 120, name = "Stranger Things S01E02 2160p WEBRip x265 AAC5.1.mkv"),
        stream("d", ResolutionTier.FHD_1080P, "WEB-DL", 3.1, "H.264", "Dolby Digital+ 5.1", 6, seeders = 480, name = "Stranger.Things.S01E02.1080p.NF.WEB-DL.DDP5.1.x264.mkv"),
        stream("e", ResolutionTier.FHD_1080P, "BluRay", 5.6, "H.264", "DTS 5.1", 6, addon = "Comet", seeders = 97, name = "Stranger.Things.S01E02.1080p.BluRay.x264.DTS.mkv"),
        stream("f", ResolutionTier.FHD_1080P, "WEBRip", 1.4, "HEVC", "AAC", 2, debrid = null, seeders = 31, name = "Stranger.Things.S01E02.1080p.WEBRip.x265.mkv"),
        stream("g", ResolutionTier.HD_720P, "HDTV", 0.9, "H.264", "AAC", 2, debrid = null, seeders = 12, name = "Stranger.Things.S01E02.720p.HDTV.x264.mkv")
    )
    private val addons = listOf(AddonLookupRow("Torrentio", StreamLookup.Ok(5)), AddonLookupRow("Comet", StreamLookup.Ok(2)), AddonLookupRow("Cinemeta", StreamLookup.Unsupported))

    private var state by mutableStateOf(SourcesUiState.Loaded(show, all, null, addons, 1, 2, audioMode = AudioChannelMode.AUTO))
    private var onPage by mutableStateOf(true)
    private var waiting by mutableStateOf(false)
    private val played = ArrayList<String>()
    private val pressed = ArrayList<String>()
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
    fun leaveNothing() = Coil.reset()

    private fun open() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            if (input.inputMode == InputMode.Keyboard) MangoTvTheme {
                Box(Modifier.fillMaxSize()) {
                    val pages = rememberSaveableStateHolder()
                    if (waiting) SourcesPageSkeleton()
                    else if (onPage) pages.SaveableStateProvider("sources") {
                        SourcesPage(state, { played += it.id }, { pressed += "torrent" }, { pressed += "manage" }, { pressed += "guide" }, { pressed += "retry" })
                    }
                }
            }
        }
        settle()
    }

    private fun settle(millis: Long = 900) {
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(millis)
        rule.waitForIdle()
    }
    private fun press(key: Key, times: Int = 1) = repeat(times) {
        rule.onRoot().performKeyInput { pressKey(key) }
        settle()
        settle(300)
    }
    private fun change(what: () -> Unit) {
        rule.runOnUiThread { what() }
        settle()
        settle()
    }

    private fun on(label: String) = hasText(label, substring = true) or hasContentDescription(label)
    private fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.Text) ?: it.config.getOrNull(SemanticsProperties.ContentDescription) }.toString()
    private fun focusIsOn(label: String) {
        rule.onNode(isFocused() and (on(label) or hasAnyDescendant(on(label))), useUnmergedTree = true).assertExists("focus is not on $label but on ${focused()}")
        val at = rule.onNode(isFocused()).getUnclippedBoundsInRoot()
        assertTrue("$label $at", at.top.value >= 20f && at.bottom.value <= 520f && at.left.value >= 48f && at.right.value <= 912f)
    }
    private fun onTile(name: String) = focusIsOn("Play the best $name version")
    private fun exists(label: String) = rule.onAllNodes(on(label), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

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
    fun `the qualities there are, each with the source to play`() {
        val groups = groupByQuality(all, "d")
        assertEquals(listOf(ResolutionTier.UHD_4K, ResolutionTier.FHD_1080P, ResolutionTier.HD_720P), groups.map { it.tier })
        assertEquals("the recommended one is its quality's", "d", groups[1].best.id)
        assertEquals("the one to play first, then the biggest", listOf("d", "e", "f"), versionsOf(groups[1], SourceSort.SIZE).map { it.id })
        assertEquals("one that starts straight away before one that has to be fetched", true, groups[0].best.debrid?.cached)
        assertEquals(emptyList<Any>(), groupByQuality(emptyList(), null).toList())
    }

    @Test
    fun `how soon a source starts`() {
        assertEquals("Starts straight away", startNote(all[0])?.text)
        assertEquals("May take minutes to start", startNote(all[1])?.text)
        assertEquals("31 seeders", startNote(all[5])?.text)
        assertNull(startNote(all[0].copy(debrid = null, seedersLabel = null)))
    }

    @Test
    fun `it starts on the recommended one, and OK plays it`() {
        open()
        assertTrue(exists("How do you want to watch?") && exists("S1 E2") && exists("All 4K versions"))
        onTile("4K")
        save("tiles")
        press(Key.DirectionCenter)
        assertEquals(listOf(recommendedStreamId(all)), played)
        press(Key.DirectionLeft)
        press(Key.DirectionUp)
        onTile("4K")
    }

    @Test
    fun `a tile shows its own versions, and each of them can be played`() {
        open()
        press(Key.DirectionRight)
        onTile("1080p")
        assertTrue(exists("All 1080p versions"))
        press(Key.DirectionRight, 2)
        onTile("720p")
        press(Key.DirectionLeft)
        press(Key.DirectionDown)
        focusIsOn("Biggest")
        press(Key.DirectionDown)
        focusIsOn("NF.WEB-DL")
        press(Key.DirectionDown)
        focusIsOn("BluRay.x264")
        save("list")
        press(Key.DirectionCenter)
        assertEquals(listOf("e"), played)
        // back from the player it is on the same one
        change { onPage = false }
        change { onPage = true }
        focusIsOn("BluRay.x264")
        press(Key.DirectionUp, 3)
        onTile("1080p")
    }

    @Test
    fun `the sort, the sound, a torrent of your own and what is at the bottom`() {
        open()
        press(Key.DirectionDown)
        focusIsOn("Biggest")
        press(Key.DirectionRight, 2)
        focusIsOn("Most seeders")
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        focusIsOn("Add a torrent")
        press(Key.DirectionCenter)
        assertEquals(listOf("torrent"), pressed)
        press(Key.DirectionLeft)
        focusIsOn("Most seeders")
        press(Key.DirectionLeft, 3)
        focusIsOn("Audio: All")
        press(Key.DirectionDown, 9)
        focusIsOn("What each addon answered")
        save("bottom")
        press(Key.DirectionRight)
        focusIsOn("How sources work")
        press(Key.DirectionCenter)
        assertTrue(exists("Got it"))
    }

    @Test
    fun `a better source that comes later is gone to, until the remote is used`() {
        state = state.copy(streams = all.filter { it.id == "g" }, isSearchingMore = true)
        open()
        onTile("720p")
        assertTrue(exists("Looking for more sources\u2026"))
        change { state = state.copy(streams = all.filter { it.id in "dg" }) }
        onTile("1080p")
        press(Key.DirectionRight)
        onTile("720p")
        change { state = state.copy(streams = all, isSearchingMore = false) }
        onTile("720p")
        assertTrue(exists("All 720p versions"))
    }

    @Test
    fun `while it looks, and when there is nothing`() {
        waiting = true
        open()
        assertTrue(exists("Asking your addons for this title\u2026"))
        save("waiting")
        state = state.copy(streams = emptyList(), isSearchingMore = true)
        change { waiting = false }
        assertTrue(exists("Asking your addons for this title\u2026"))
        assertFalse(exists("No sources found"))
        change { state = state.copy(isSearchingMore = false, addons = listOf(AddonLookupRow("Torrentio", StreamLookup.Failed("it took too long to answer")), AddonLookupRow("Cinemeta", StreamLookup.Unsupported))) }
        assertTrue(exists("No sources found"))
        focusIsOn("Try again")
        save("nothing")
        press(Key.DirectionCenter)
        press(Key.DirectionRight, 2)
        focusIsOn("Manage addons")
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("retry", "manage", "guide"), pressed)
    }
}
