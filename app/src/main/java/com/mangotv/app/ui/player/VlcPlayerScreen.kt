package com.mangotv.app.ui.player

import android.net.Uri
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.mangotv.app.data.addon.AddonSubtitle
import com.mangotv.app.data.addon.languageKey
import com.mangotv.app.data.layout.isOriginalLayout
import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.Episode
import com.mangotv.app.data.model.Stream
import com.mangotv.app.data.model.PlayerPreferences
import com.mangotv.app.ui.components.MangoButton
import com.mangotv.app.ui.components.MangoButtonStyle
import com.mangotv.app.ui.player.overlay.EpisodePanel
import com.mangotv.app.ui.player.overlay.MenuOptionRow
import com.mangotv.app.ui.player.overlay.MenuOverlayScaffold
import com.mangotv.app.ui.player.overlay.PlayerChoiceCard
import com.mangotv.app.ui.player.overlay.PlayerChoiceOption
import com.mangotv.app.ui.theme.ArcAccent
import com.mangotv.app.ui.theme.TextPrimary
import com.mangotv.app.ui.theme.TextSecondary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout
import java.util.Locale

internal const val SEEK_STEP_MS = 10_000L
private const val FIRST_REPORT_MS = 4_000L
private const val SEEK_APPLY_DELAY_MS = 350L
private const val OFFER_FOCUS_DELAY_MS = 3_000L
private const val REPORT_INTERVAL_MS = 15_000L
private const val CONTROLS_HIDE_MS = 5_000L
private val SPEEDS = floatArrayOf(0.75f, 1f, 1.25f, 1.5f, 2f)

private enum class VlcMenu { AUDIO, SUBTITLES, EPISODES }

private data class VlcTrack(val id: Int, val name: String)

/** How far subtitles go up while the modern bar is there: from where they are at rest to just over it. */
private val SubtitleLift = 96.dp

/** Menu ids from here up are the addons' subtitle files (VLC's own track ids are small), so one list can hold both. */
private const val ONLINE_SUBTITLE_BASE = 100_000

/**
 * Plays [url] with VLC's own engine (LibVLC), the fallback for a source the built-in player cannot decode: it ships FFmpeg's software
 * decoders for nearly every codec, so it plays formats the device's chips have no decoder for (at the cost of more CPU on big video).
 *
 * A deliberately small player of its own rather than a second engine behind the built-in player's screen: play / pause, 10-second
 * seeks, a timeline, and audio and subtitle track lists. It keeps Continue Watching working through [onReportProgress], and starts at
 * [startPositionMs] so switching over from the built-in player (or resuming) picks up where the person was.
 *
 * Keys with the controls hidden: OK / play-pause toggles playback, LEFT / RIGHT seek 10 s, any other D-pad key shows the controls.
 */
@Composable
fun VlcPlaybackContent(
    content: Content,
    episode: Episode?,
    // The source that plays, for "Source info"; [url] is where it is played from.
    stream: Stream,
    url: String,
    startPositionMs: Long,
    preferences: PlayerPreferences,
    onAutoplayChange: (Boolean) -> Unit,
    onSkipIntroChange: (Boolean) -> Unit,
    onReportProgress: (positionMs: Long, durationMs: Long, completed: Boolean) -> Unit,
    // Reports once, when the viewing ends, how it went (played, left early, error).
    health: PlaybackHealthTracker,
    // Called when the source turns out to be a placeholder (see isPlaceholderVideo): nothing it plays may be saved as progress.
    onPlaceholderVideo: (Boolean) -> Unit,
    // Subtitle files the person's addons offer for this video (given the preferred language, to put it first); empty when there are none.
    findAddonSubtitles: suspend (preferredLanguage: String?) -> List<AddonSubtitle>,
    // The Choose player card's other rows: back to the built-in player from the given position, or another app (true when one opened).
    onPlayWithBuiltIn: (positionMs: Long) -> Unit,
    onOpenExternal: () -> Boolean,
    // Called when the card's built-in or VLC row is played, so the title remembers it.
    onRememberPlayer: (PreferredPlayer) -> Unit,
    // The episode after this one (null for a movie or the last episode) and how to start it: it is offered in the last minute, and counted
    // down to after the end when Auto Play Next Episode is on, exactly as in the built-in player.
    next: NextEpisode?,
    onNextEpisode: (season: Int, episode: Int) -> Unit,
    onChangeSource: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    // True while the picture is waiting for data (a torrent shows its "waiting" note only then).
    onBufferingChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current

    // --aout=audiotrack: without it VLC fell back to its two-channel OpenSL ES output on some Fire TVs, so surround never reached the rear speakers.
    // Subtitle size and colour (Settings > Subtitles) are read as the player starts: VLC takes them when it is created.
    val libVlc = remember {
        LibVLC(
            context,
            arrayListOf("--aout=audiotrack", "--http-reconnect", "--network-caching=2000", "--no-drop-late-frames", "--no-skip-frames") +
                subtitleVlcOptions(DevicePlayerPrefs.subtitleSize(context), DevicePlayerPrefs.subtitleColor(context))
        )
    }
    val mediaPlayer = remember { MediaPlayer(libVlc) }

    var viewReady by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    LaunchedEffect(buffering) { onBufferingChanged(buffering) }
    var failure by remember { mutableStateOf<String?>(null) }
    var lengthMs by remember { mutableLongStateOf(0L) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var controlsVisible by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf<VlcMenu?>(null) }
    var showChoice by remember { mutableStateOf(false) }
    // The modern layout has one floating bar and small panels over it, the same in both players: the menus that are open there, the last on top.
    val modern = !isOriginalLayout()
    var panels by remember { mutableStateOf<List<PlayerOverlay>>(emptyList()) }
    var showRemaining by remember { mutableStateOf(DevicePlayerPrefs.showRemaining(context)) }
    val times = remember { BarTimes() }
    fun menuOpen() = menu != null || showChoice || panels.isNotEmpty()
    // True once the first picture plays: until then the loading screen (backdrop and logo) covers the video.
    var started by remember { mutableStateOf(false) }
    // True for the rest of a confirm press that only revealed the controls, so its repeat / release can't click the button it landed on.
    var revealingKeyHeld by remember { mutableStateOf(false) }
    // The control the cursor was last on: it returns there after a menu closes, but not after the controls hid (then it starts on Play).
    var lastFocus by remember { mutableStateOf<FocusRequester?>(null) }
    var upNext by remember { mutableStateOf<NextEpisode?>(null) }
    var offerNext by remember { mutableStateOf(false) }
    var offerFocused by remember { mutableStateOf(false) }
    val nextOfferFocus = remember { FocusRequester() }
    // Settings > Audio: passthrough, read once when playback starts. The Speakers setting only filters sources; it never limits playback.
    val audioPassthrough = remember { DevicePlayerPrefs.audioPassthrough(context) }
    val audioMode = AudioChannelMode.AUTO
    var audioTracks by remember { mutableStateOf<List<VlcTrack>>(emptyList()) }
    var subtitleTracks by remember { mutableStateOf<List<VlcTrack>>(emptyList()) }
    var selectedAudio by remember { mutableIntStateOf(-1) }
    var selectedSubtitle by remember { mutableIntStateOf(-1) }
    var preferencesApplied by remember { mutableStateOf(false) }
    // Subtitle files from the person's addons, and the VLC track each one became once it was loaded (so choosing it again just switches to it).
    var onlineSubtitles by remember { mutableStateOf<List<AddonSubtitle>>(emptyList()) }
    val onlineTrackIds = remember { mutableStateMapOf<String, Int>() }
    var onlineAutoPicked by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    var speed by remember { mutableFloatStateOf(1f) }
    var seekText by remember { mutableStateOf<String?>(null) }
    var scrubTarget by remember { mutableStateOf<Long?>(null) }
    var scrubOrigin by remember { mutableStateOf<Long?>(null) }
    val rootFocus = remember { FocusRequester() }
    val focus = remember { VlcControlFocus() }
    val barFocus = remember { BarSpot.entries.associateWith { if (it == BarSpot.PLAY) focus.play else FocusRequester() } }
    var videoLayout by remember { mutableStateOf<View?>(null) }

    fun bump() { interactionTick++ }
    fun refreshTracks() {
        audioTracks = mediaPlayer.audioTracks?.map { VlcTrack(it.id, it.name) }.orEmpty().filter { it.id >= 0 }
        subtitleTracks = mediaPlayer.spuTracks?.map { VlcTrack(it.id, it.name) }.orEmpty()
        selectedAudio = mediaPlayer.audioTrack
        selectedSubtitle = mediaPlayer.spuTrack
    }
    /** Loads an addon's subtitle file next to the video and shows it (or, if it was loaded before, just switches back to it). */
    fun showOnlineSubtitle(subtitle: AddonSubtitle) {
        val known = onlineTrackIds[subtitle.url]
        if (known != null) {
            mediaPlayer.setSpuTrack(known)
            refreshTracks()
            return
        }
        if (!mediaPlayer.addSlave(IMedia.Slave.Type.Subtitle, Uri.parse(subtitle.url), true)) return
        scope.launch {
            // VLC attaches the file in the background; once it has, it is the selected subtitle track.
            delay(800)
            val id = mediaPlayer.spuTrack
            if (id >= 0) onlineTrackIds[subtitle.url] = id
            refreshTracks()
        }
    }
    fun togglePlay() {
        if (mediaPlayer.isPlaying) mediaPlayer.pause() else mediaPlayer.play()
        bump()
    }
    // Seeking while a key is held: each press only moves the target (the timeline and the pill follow at once); VLC is asked to jump once,
    // a moment after the last press. Jumping on every press blocked the screen with a backlog of seeks, which left the pill stuck up.
    fun seekBy(deltaMs: Long) {
        val length = lengthMs.takeIf { it > 0 } ?: mediaPlayer.length
        val origin = scrubOrigin ?: mediaPlayer.time.also { scrubOrigin = it }
        val base = scrubTarget ?: origin
        var target = (base + deltaMs).coerceAtLeast(0)
        if (length > 1_000) target = target.coerceAtMost(length - 1_000)
        scrubTarget = target
        positionMs = target
        val moved = target - origin
        val seconds = kotlin.math.abs(moved) / 1000
        seekText = (if (moved < 0) "−" else "+") + (if (seconds >= 60) "${seconds / 60} min ${seconds % 60} s" else "${seconds}s")
        bump()
    }
    fun cycleSpeed() {
        speed = SPEEDS[(SPEEDS.indexOfFirst { it == speed } + 1) % SPEEDS.size]
        mediaPlayer.setRate(speed)
        bump()
    }

    // The first picture: pick up where the person was, and apply the account's audio / subtitle language preferences once tracks are known.
    DisposableEffect(mediaPlayer) {
        mediaPlayer.setEventListener(object : MediaPlayer.EventListener {
            override fun onEvent(event: MediaPlayer.Event) {
            when (event.type) {
                MediaPlayer.Event.Playing -> {
                    playing = true
                    started = true
                    buffering = false
                    health.onPlaying()
                }
                MediaPlayer.Event.Paused -> {
                    playing = false
                    health.onPaused()
                    onReportProgress(mediaPlayer.time, mediaPlayer.length, false)
                }
                MediaPlayer.Event.Buffering -> buffering = event.buffering < 100f
                MediaPlayer.Event.LengthChanged -> {
                    lengthMs = event.lengthChanged
                    // A "not ready yet" slate from a debrid addon: say so instead of playing it, and keep it out of Continue Watching.
                    if (failure == null && isPlaceholderVideo(event.lengthChanged, episode?.runtimeMinutes ?: content.runtimeMinutes)) {
                        onPlaceholderVideo(true)
                        playing = false
                        mediaPlayer.pause()
                        failure = PLACEHOLDER_MESSAGE
                        health.onError("placeholder video (source not ready)")
                    }
                }
                MediaPlayer.Event.ESAdded, MediaPlayer.Event.ESSelected -> refreshTracks()
                MediaPlayer.Event.EndReached -> {
                    playing = false
                    health.onEnded()
                    if (next != null && preferences.autoplayNextEpisode) upNext = next
                    onReportProgress(mediaPlayer.length, mediaPlayer.length, true)
                }
                MediaPlayer.Event.EncounteredError -> {
                    failure = "VLC could not play this source either."
                    health.onError("vlc: could not play this source")
                }
            }
            }
        })
        onDispose {
            mediaPlayer.setEventListener(null)
            if (mediaPlayer.length > 0) onReportProgress(mediaPlayer.time, mediaPlayer.length, false)
            health.finish()
            mediaPlayer.detachViews()
            closeVlcPlayer {
                mediaPlayer.stop()
                mediaPlayer.release()
                libVlc.release()
            }
        }
    }

    fun loadMedia() {
        // Passthrough sends Dolby / DTS to the TV untouched; otherwise surround plays as multichannel PCM (see vlcAudioDevice). The Speakers
        // setting only filters sources, so playback always uses the file's full layout.
        configureVlcAudio(mediaPlayer, context, audioMode, audioPassthrough)
        val media = Media(libVlc, Uri.parse(url))
        // The device's hardware decoder (VLC still falls back to its own software decoder if the hardware one can't take the video).
        media.setHWDecoderEnabled(true, false)
        // Open the file at the spot rather than jumping once it plays: a jump mid-stream can land between key frames and show a broken picture.
        if (startPositionMs > 5_000) media.addOption(":start-time=${startPositionMs / 1000.0}")
        mediaPlayer.setMedia(media)
        media.release()
        mediaPlayer.play()
    }

    LaunchedEffect(viewReady) {
        if (viewReady) {
            // First let the video before this one let go of the sound output, and wake the TV's surround output (see primeSurroundOutput).
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                awaitClosedVlcPlayers()
                primeSurroundOutput()
            }
            loadMedia()
        }
    }

    // Language preferences: match a track's name against the language's English name, the way VLC labels them ("Track 1 - [English]").
    LaunchedEffect(audioTracks, subtitleTracks) {
        if (preferencesApplied || audioTracks.isEmpty()) return@LaunchedEffect
        preferencesApplied = true
        fun matching(tracks: List<VlcTrack>, code: String?): VlcTrack? {
            if (code == null) return null
            val language = Locale(code).getDisplayLanguage(Locale.ENGLISH)
            return tracks.firstOrNull { it.name.contains(language, ignoreCase = true) }
        }
        matching(audioTracks, preferences.defaultAudioLanguage)?.let { mediaPlayer.setAudioTrack(it.id) }
        if (!preferences.subtitlesEnabled) {
            mediaPlayer.setSpuTrack(-1)
        } else {
            matching(subtitleTracks, preferences.defaultSubtitleLanguage)?.let { mediaPlayer.setSpuTrack(it.id) }
        }
        refreshTracks()
    }

    // Ask the addons for subtitle files once per video; the list is ready (or empty) well before anyone opens the menu.
    LaunchedEffect(url) {
        onlineSubtitles = try {
            findAddonSubtitles(preferences.defaultSubtitleLanguage)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    // The preferred subtitle language is wanted but the file has none of its own in it: use the addons' file in that language, once.
    LaunchedEffect(onlineSubtitles, preferencesApplied, started) {
        if (onlineAutoPicked || !preferencesApplied || !started || onlineSubtitles.isEmpty()) return@LaunchedEffect
        if (!preferences.subtitlesEnabled || mediaPlayer.spuTrack >= 0) return@LaunchedEffect
        val wanted = languageKey(preferences.defaultSubtitleLanguage) ?: return@LaunchedEffect
        onlineAutoPicked = true
        onlineSubtitles.firstOrNull { languageKey(it.languageCode) == wanted }?.let { showOnlineSubtitle(it) }
    }

    // The one real seek, SEEK_APPLY_DELAY_MS after the last press (the effect restarts on every new target).
    LaunchedEffect(scrubTarget) {
        val target = scrubTarget ?: return@LaunchedEffect
        delay(SEEK_APPLY_DELAY_MS)
        mediaPlayer.setTime(target)
        scrubTarget = null
        scrubOrigin = null
    }

    LaunchedEffect(seekText) {
        if (seekText != null) {
            delay(900)
            seekText = null
        }
    }

    // Next episode: a few seconds after the button appears (last minute, controls hidden) the cursor lands on it, so one OK plays the next
    // episode. The short wait stops an OK pressed for something else from skipping the episode. LEFT / RIGHT still seek, UP brings up the controls.
    // The button stays up from the last minute until the episode ends (also while the controls are showing, a little higher then), and goes
    // only for the Up next card, a menu or an error.
    fun offerShown() = offerNext && next != null && upNext == null && !menuOpen() && failure == null
    LaunchedEffect(offerNext, controlsVisible, upNext, menuOpen(), failure) {
        if (offerShown() && !controlsVisible) {
            delay(OFFER_FOCUS_DELAY_MS)
            if (offerShown() && !controlsVisible) runCatching { nextOfferFocus.requestFocus() }
        } else {
            offerFocused = false
        }
    }

    // The timeline, and Continue Watching while playing (first after a few seconds, then every 15 s).
    LaunchedEffect(playing) {
        var sinceReport = REPORT_INTERVAL_MS - FIRST_REPORT_MS
        while (true) {
            val reported = mediaPlayer.time.coerceAtLeast(0)
            // VLC reports 0 once playback has stopped at the end: keep the last real position then, so the Next episode button (which needs a
            // position inside the last minute) stays up until the episode is over.
            val stoppedAtEnd = reported == 0L && positionMs > 0 && lengthMs > 0 && positionMs >= lengthMs - 120_000
            positionMs = scrubTarget ?: if (stoppedAtEnd) positionMs else reported
            if (lengthMs <= 0) lengthMs = mediaPlayer.length.coerceAtLeast(0)
            offerNext = offerNextEpisode(positionMs, lengthMs, next != null)
            delay(500)
            if (playing) {
                sinceReport += 500
                if (sinceReport >= REPORT_INTERVAL_MS) {
                    sinceReport = 0
                    onReportProgress(mediaPlayer.time, mediaPlayer.length, false)
                }
            }
        }
    }

    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    // Controls hide a few seconds after the last key, unless a menu is open.
    LaunchedEffect(controlsVisible, interactionTick, menuOpen()) {
        if (controlsVisible && !menuOpen()) {
            delay(CONTROLS_HIDE_MS)
            controlsVisible = false
        }
    }
    LaunchedEffect(controlsVisible, menuOpen()) {
        if (!controlsVisible) {
            // The controls went away (inactivity or BACK): the next time they appear the cursor starts on Play / Pause again.
            lastFocus = null
            if (!menuOpen()) runCatching { rootFocus.requestFocus() }
        } else if (!menuOpen()) {
            // Back from a menu: onto the control that opened it, not Play / Pause.
            val last = lastFocus
            val restored = last != null && runCatching { last.requestFocus() }.isSuccess
            if (!restored) runCatching { focus.play.requestFocus() }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                val isConfirm = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                if (revealingKeyHeld && isConfirm) {
                    if (event.type == KeyEventType.KeyUp) revealingKeyHeld = false
                    return@onPreviewKeyEvent true
                }
                // BACK with the controls showing hides them at once, on the key press itself (not left to the system's back handling, which
                // took a second press); with them hidden BACK goes on to leave the player. Menus, the card and Up next close themselves.
                if (event.key == Key.Back && event.type == KeyEventType.KeyDown && controlsVisible && !menuOpen() && upNext == null && !offerFocused) {
                    controlsVisible = false
                    return@onPreviewKeyEvent true
                }
                // The focused Next episode button: OK plays it, LEFT / RIGHT keep seeking, UP brings up the controls, BACK goes on as usual, and
                // play / pause still pauses.
                if (offerFocused && upNext == null) {
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.key) {
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { next?.let { onNextEpisode(it.season, it.episode) }; return@onPreviewKeyEvent true }
                            Key.DirectionLeft -> { seekBy(-SEEK_STEP_MS); return@onPreviewKeyEvent true }
                            Key.DirectionRight -> { seekBy(SEEK_STEP_MS); return@onPreviewKeyEvent true }
                            Key.DirectionUp -> { offerFocused = false; controlsVisible = true; return@onPreviewKeyEvent true }
                            Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> { togglePlay(); return@onPreviewKeyEvent true }
                            else -> Unit
                        }
                    }
                    return@onPreviewKeyEvent false
                }
                // While the Up next card has focus, it owns the keys.
                if (offerFocused || upNext != null) return@onPreviewKeyEvent false
                if (event.type != KeyEventType.KeyDown || menuOpen() || failure != null) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> { togglePlay(); true }
                    else -> if (!controlsVisible) {
                        when (event.key) {
                            // OK with the controls hidden only brings them up; pausing is a second press, on the Play / Pause button.
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { controlsVisible = true; revealingKeyHeld = true; true }
                            Key.DirectionLeft -> { seekBy(-SEEK_STEP_MS); true }
                            Key.DirectionRight -> { seekBy(SEEK_STEP_MS); true }
                            Key.DirectionDown -> {
                                // Down reaches the Next episode button while it is offered; otherwise it shows the controls.
                                if (offerNext && next != null) runCatching { nextOfferFocus.requestFocus() } else controlsVisible = true
                                true
                            }
                            Key.DirectionUp -> { controlsVisible = true; true }
                            else -> false
                        }
                    } else {
                        bump()
                        false
                    }
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                VLCVideoLayout(ctx).also { layout ->
                    layout.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    mediaPlayer.attachViews(layout, null, true, false)
                    mediaPlayer.setVideoScale(MediaPlayer.ScaleType.SURFACE_BEST_FIT)
                    videoLayout = layout
                    viewReady = true
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (!started && failure == null) {
            PlayerLoadingScreen(content = content, episode = episode, busy = true)
        }

        if (buffering && started && failure == null) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center).size(48.dp), color = Color.White)
        }

        failure?.let { message ->
            Column(modifier = Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Unable to play this source", color = TextPrimary, style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(message, color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MangoButton(text = "Change Source", icon = Icons.Filled.SwapHoriz, onClick = onChangeSource, style = MangoButtonStyle.GLASS, borderColor = Color.White)
                    MangoButton(text = "Back", icon = Icons.Filled.ArrowBack, onClick = onBack, style = MangoButtonStyle.GLASS, borderColor = Color.White)
                }
            }
        }

        // (the modern bar shows it itself while it is up)
        if (!(modern && controlsVisible)) seekText?.let { text ->
            Text(
                text = text,
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            )
        }

        fun openPlayer(option: PlayerChoiceOption) {
            when (option) {
                PlayerChoiceOption.BUILT_IN -> {
                    onRememberPlayer(PreferredPlayer.BUILT_IN)
                    showChoice = false
                    onPlayWithBuiltIn(mediaPlayer.time.coerceAtLeast(0))
                }
                PlayerChoiceOption.VLC -> {
                    onRememberPlayer(PreferredPlayer.VLC)
                    showChoice = false
                    panels = emptyList()
                }
                PlayerChoiceOption.EXTERNAL -> {
                    mediaPlayer.pause()
                    if (onOpenExternal()) {
                        showChoice = false
                        panels = emptyList()
                    }
                }
            }
        }
        // Off and the file's own subtitles first, then the addons' files (their language and addon; a file already loaded counts as its VLC track).
        fun subtitleList(): List<VlcTrack> = subtitleTracks.filter { it.id !in onlineTrackIds.values } +
            onlineSubtitles.mapIndexed { index, s -> VlcTrack(ONLINE_SUBTITLE_BASE + index, "${s.languageName} · ${s.addonName}") }
        fun shownSubtitle(): Int = onlineTrackIds.entries.firstOrNull { it.value == selectedSubtitle }
            ?.let { entry -> onlineSubtitles.indexOfFirst { it.url == entry.key }.takeIf { it >= 0 }?.let { ONLINE_SUBTITLE_BASE + it } }
            ?: selectedSubtitle
        fun chooseSubtitle(id: Int) {
            if (id >= ONLINE_SUBTITLE_BASE) onlineSubtitles.getOrNull(id - ONLINE_SUBTITLE_BASE)?.let { showOnlineSubtitle(it) }
            else { mediaPlayer.setSpuTrack(id); refreshTracks() }
        }
        val withSubtitles = subtitleTracks.size > 1 || onlineSubtitles.isNotEmpty()

        if (modern && controlsVisible && failure == null) {
            fun close() { panels = panels.dropLast(1) }
            SideEffect {
                times.position = positionMs
                times.length = lengthMs
            }
            PlayerBar(
                content = content,
                episode = episode,
                playing = playing,
                times = times,
                showRemaining = showRemaining,
                extras = listOfNotNull(
                    BarSpot.NEXT.takeIf { next != null }, BarSpot.EPISODES.takeIf { episode != null && content.seasons.any { it.episodes.isNotEmpty() } },
                    BarSpot.SUBTITLES.takeIf { withSubtitles }, BarSpot.AUDIO.takeIf { audioTracks.size > 1 }, BarSpot.SETTINGS
                ),
                opened = panels.firstOrNull()?.barSpot,
                menuOpen = menuOpen(),
                focus = barFocus,
                onPress = { spot ->
                    when (spot) {
                        BarSpot.PLAY, BarSpot.TIMELINE -> togglePlay()
                        BarSpot.BACK -> seekBy(-SEEK_STEP_MS)
                        BarSpot.FORWARD -> seekBy(SEEK_STEP_MS)
                        BarSpot.NEXT -> next?.let { onNextEpisode(it.season, it.episode) }
                        BarSpot.EPISODES -> panels = listOf(PlayerOverlay.EPISODES)
                        BarSpot.SUBTITLES -> panels = listOf(PlayerOverlay.SUBTITLES)
                        BarSpot.AUDIO -> panels = listOf(PlayerOverlay.AUDIO)
                        BarSpot.SETTINGS -> panels = listOf(PlayerOverlay.SETTINGS)
                    }
                },
                onSeek = ::seekBy,
                onFocused = { lastFocus = barFocus[it] },
                above = nextOfferFocus
            )
            panels.lastOrNull()?.let { view ->
                PlayerPanel(
                    view,
                    PlayerMenus(
                        subtitles = if (!withSubtitles) emptyList() else {
                            val list = subtitleList()
                            val shown = shownSubtitle()
                            (if (list.any { it.id < 0 }) list else listOf(VlcTrack(-1, "Off")) + list).map { MenuChoice(if (it.id < 0) "Off" else it.name, if (it.id < 0) shown < 0 else it.id == shown) { chooseSubtitle(it.id); close() } }
                        },
                        audio = audioTracks.map { MenuChoice(it.name, it.id == selectedAudio) { mediaPlayer.setAudioTrack(it.id); refreshTracks(); close() } },
                        speed = speed,
                        onSpeed = { speed = it; mediaPlayer.setRate(it); close() },
                        autoplayNext = if (episode != null) preferences.autoplayNextEpisode else null,
                        onAutoplayNext = onAutoplayChange,
                        skipIntro = preferences.skipIntroEnabled,
                        onSkipIntro = onSkipIntroChange,
                        showRemaining = showRemaining,
                        onShowRemaining = { showRemaining = it; DevicePlayerPrefs.setShowRemaining(context, it) },
                        info = sourceInfo(stream, "VLC", audioTracks.size, subtitleTracks.count { it.id >= 0 && it.id !in onlineTrackIds.values } + onlineSubtitles.size),
                        players = playerChoices(PlayerChoiceOption.VLC, vlc = true, other = remember(url) { hasExternalPlayer(context, url) }, play = ::openPlayer),
                        onChangeSource = onChangeSource,
                        seasons = content.seasons,
                        season = episode?.seasonNumber,
                        episode = episode?.episodeNumber,
                        onEpisode = { pickedSeason, pickedEpisode ->
                            panels = emptyList()
                            onNextEpisode(pickedSeason, pickedEpisode)
                        },
                        onOpen = { panels = panels + it }
                    )
                )
            }
        }
        // VLC draws subtitles on a layer of its own: it moves up while the bar is over the bottom of the picture.
        val lift = with(LocalDensity.current) { SubtitleLift.toPx() }
        if (modern) LaunchedEffect(controlsVisible && failure == null, viewReady) {
            videoLayout?.findViewById<View>(org.videolan.R.id.surface_subtitles)?.translationY = if (controlsVisible && failure == null) -lift else 0f
        }

        // Off screen while a popup (Audio, Subtitles, Episodes, the Choose player card) is open: they are focusable, so scrolling past the
        // popup's edge used to land the cursor on a control behind it.
        if (!modern && controlsVisible && failure == null && !menuOpen()) {
            val controls = VlcControlsModel(
                content = content,
                episode = episode,
                playing = playing,
                positionMs = positionMs,
                lengthMs = lengthMs,
                speedLabel = speed.toString().removeSuffix(".0") + "x",
                showAudio = audioTracks.size > 1,
                showSubtitles = withSubtitles,
                hasNextEpisode = next != null,
                hasEpisodes = episode != null && content.seasons.any { it.episodes.isNotEmpty() },
                onPlayPause = ::togglePlay,
                onSeek = ::seekBy,
                onAudio = { menu = VlcMenu.AUDIO },
                onSubtitles = { menu = VlcMenu.SUBTITLES },
                onSpeed = ::cycleSpeed,
                onNextEpisode = { next?.let { onNextEpisode(it.season, it.episode) } },
                onEpisodes = { menu = VlcMenu.EPISODES },
                onChoosePlayer = { showChoice = true },
                onChangeSource = onChangeSource,
                onBack = onBack,
                onFocused = { lastFocus = it }
            )
            if (USE_CLASSIC_VLC_CONTROLS) VlcControlsClassic(controls, focus) else VlcControlsNetflix(controls, focus)
        }

        if (next != null && offerShown()) {
            // Higher while the controls are showing, so it sits clear of the timeline and the pills.
            Box(modifier = Modifier.align(Alignment.BottomEnd).then(if (modern) AboveBar else Modifier.padding(bottom = if (controlsVisible) 70.dp else 0.dp))) {
                NextEpisodeOffer(
                    next = next,
                    onGo = { onNextEpisode(next.season, next.episode) },
                    focusRequester = nextOfferFocus,
                    modifier = Modifier.onFocusChanged { offerFocused = it.hasFocus }
                )
            }
        }
        upNext?.let { target ->
            UpNextCard(next = target, onGo = { onNextEpisode(target.season, target.episode) }, onCancel = { upNext = null }, modifier = if (modern) CardAboveBar else Modifier)
        }

        if (showChoice) {
            PlayerChoiceCard(
                externalAvailable = hasExternalPlayer(context, url),
                initial = PlayerChoiceOption.VLC,
                onPlay = ::openPlayer,
                onCancel = { showChoice = false }
            )
        }

        when (menu) {
            VlcMenu.AUDIO -> VlcTrackMenu("Audio", audioTracks, selectedAudio) { track ->
                mediaPlayer.setAudioTrack(track.id)
                refreshTracks()
                menu = null
            }
            VlcMenu.EPISODES -> EpisodePanel(
                seasons = content.seasons,
                currentSeason = episode?.seasonNumber,
                currentEpisode = episode?.episodeNumber,
                onPick = { pickedSeason, pickedEpisode ->
                    menu = null
                    onNextEpisode(pickedSeason, pickedEpisode)
                }
            )
            VlcMenu.SUBTITLES -> {
                VlcTrackMenu("Subtitles", subtitleList(), shownSubtitle()) { track ->
                    chooseSubtitle(track.id)
                    menu = null
                }
            }
            null -> Unit
        }
    }

    BackHandler {
        when {
            upNext != null -> upNext = null
            showChoice -> showChoice = false
            panels.isNotEmpty() -> panels = panels.dropLast(1)
            menu != null -> menu = null
            controlsVisible -> controlsVisible = false
            else -> onBack()
        }
    }
}

@Composable
private fun VlcTrackMenu(title: String, tracks: List<VlcTrack>, selectedId: Int, onSelect: (VlcTrack) -> Unit) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
    MenuOverlayScaffold(title = title) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
                MenuOptionRow(
                    label = if (track.id < 0) "Off" else track.name,
                    isSelected = track.id == selectedId,
                    onClick = { onSelect(track) },
                    focusRequester = if (index == 0) firstFocus else null
                )
            }
        }
    }
}

/**
 * The timeline. Merely landing on it does not capture LEFT / RIGHT, so the cursor can move past it to the next button; press OK to
 * start scrubbing (the bar turns accent-coloured and shows a knob), then LEFT / RIGHT seek 10 seconds a press (hold to keep going).
 * OK again, UP, DOWN or moving off it ends scrubbing.
 */
@Composable
internal fun VlcTimeline(fraction: Float, focusRequester: FocusRequester, onSeek: (Long) -> Unit, onFocused: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf(false) }
    val barHeight = if (scrubbing) 8.dp else if (focused) 7.dp else 5.dp
    Box(
        modifier = modifier
            .height(24.dp)
            .focusRequester(focusRequester)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused() else scrubbing = false
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { scrubbing = !scrubbing; true }
                    Key.DirectionLeft -> if (scrubbing) { onSeek(-SEEK_STEP_MS); true } else false
                    Key.DirectionRight -> if (scrubbing) { onSeek(SEEK_STEP_MS); true } else false
                    Key.DirectionUp, Key.DirectionDown -> { scrubbing = false; false }
                    else -> false
                }
            }
            .focusable(),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(barHeight).background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(4.dp)))
        Box(modifier = Modifier.fillMaxWidth(fraction).height(barHeight).background(if (scrubbing || focused) ArcAccent else Color.White, RoundedCornerShape(4.dp)))
        if (scrubbing) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .offset(x = maxWidth * fraction - 8.dp)
                        .size(16.dp)
                        .background(Color.White, CircleShape)
                )
            }
        }
    }
}

/**
 * Bottom left of the controls: the title's logo when it has one (its name otherwise), and "S1 E2 • title" for an episode.
 */
@Composable
internal fun VlcTitle(content: Content, episode: Episode?) {
    if (content.logoUrl != null) {
        AsyncImage(
            model = content.logoUrl,
            contentDescription = content.title,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            modifier = Modifier.height(56.dp).widthIn(max = 280.dp)
        )
    } else {
        Text(content.title, color = TextPrimary, style = MaterialTheme.typography.titleLarge)
    }
    if (episode != null) {
        Text(
            text = "S${episode.seasonNumber} E${episode.episodeNumber} • ${episode.title}",
            color = TextSecondary,
            style = MaterialTheme.typography.labelMedium
        )
    }
}
