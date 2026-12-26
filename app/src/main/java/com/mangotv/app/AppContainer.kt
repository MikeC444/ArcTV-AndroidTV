package com.mangotv.app

import com.mangotv.app.data.stats.WatchStatsRepository
import com.mangotv.app.data.torrent.platform.CustomTorrentRepository
import com.mangotv.app.data.torrent.platform.TorrentIntroStore
import com.mangotv.app.data.torrent.platform.TorrentStreamManager
import android.content.Context
import com.mangotv.app.data.addon.AddonRepository
import com.mangotv.app.data.addon.SubtitleFinder
import com.mangotv.app.data.audio.SoundPreferencesRepository
import com.mangotv.app.data.audio.UiSoundPlayer
import com.mangotv.app.data.auth.AuthRepository
import com.mangotv.app.data.auth.GuestGate
import com.mangotv.app.data.feedback.FeedbackRepository
import com.mangotv.app.data.history.ContinueWatchingRepository
import com.mangotv.app.data.plus.PlusNudgeRepository
import com.mangotv.app.data.stats.StatsResetRepository
import com.mangotv.app.data.plus.PlusPromoRepository
import com.mangotv.app.data.plus.PlusWelcomeRepository
import com.mangotv.app.data.plus.PlusRepository
import com.mangotv.app.data.profile.ProfileRepository
import com.mangotv.app.data.recommend.PickedStateRepository
import com.mangotv.app.data.search.SearchHistoryRepository
import com.mangotv.app.data.search.WhereToWatchRepository
import com.mangotv.app.data.network.WhereToWatchApiClient
import com.mangotv.app.data.sync.ProfileSwitcher
import com.mangotv.app.data.recommend.FeatureCacheRepository
import com.mangotv.app.data.player.ExternalPlayerRepository
import com.mangotv.app.data.player.PlaybackOutcomeRepository
import com.mangotv.app.data.player.LastSourceRepository
import com.mangotv.app.data.player.PlayerPreferencesRepository
import com.mangotv.app.data.provider.BlockedGenresRepository
import com.mangotv.app.data.provider.HomeCacheRepository
import com.mangotv.app.data.provider.HomeRowPreferencesRepository
import com.mangotv.app.data.provider.MyListRepository
import com.mangotv.app.data.cast.CastRepository
import com.mangotv.app.data.streaming.StreamingTitlesRepository
import com.mangotv.app.data.similar.SimilarTitlesRepository
import com.mangotv.app.data.network.ServiceGroupsApiClient
import com.mangotv.app.data.network.SimilarTitlesApiClient
import com.mangotv.app.data.streaming.ServiceGroupsRepository
import com.mangotv.app.data.streaming.regionOf
import com.mangotv.app.data.model.ContentType
import java.io.File
import java.util.Locale
import com.mangotv.app.data.releasedate.ReleaseDateRepository
import com.mangotv.app.data.sync.AccountSwitchCoordinator
import com.mangotv.app.data.sync.AddonSyncRepository
import com.mangotv.app.data.sync.ContinueWatchingSyncRepository
import com.mangotv.app.data.sync.FirstLoginMigrationCoordinator
import com.mangotv.app.data.sync.FirstSyncState
import com.mangotv.app.data.sync.SettingsSyncRepository
import com.mangotv.app.data.sync.SyncManager
import com.mangotv.app.data.sync.WatchedBackfillState
import com.mangotv.app.data.sync.WatchlistSyncRepository
import com.mangotv.app.data.layout.LayoutPreferencesRepository
import com.mangotv.app.data.trailer.TrailerPreferencesRepository
import com.mangotv.app.data.trailer.TrailerRepository
import com.mangotv.app.data.update.UpdatePreferencesRepository
import com.mangotv.app.data.update.UpdateRepository

/**
 * A small hand-rolled container instead of a DI framework: this app only has
 * a couple of app-scoped singletons so far, and Hilt/Dagger would be a lot
 * of ceremony for that.
 *
 * addonRepository is constructed eagerly, not lazily: its init block kicks
 * off restoring installed addons from disk back into ProviderRegistry, and
 * Home reads ProviderRegistry directly without ever touching this
 * repository. A lazy property would only construct (and start that
 * restore) the first time something visits Settings > Addons — meaning on
 * a fresh process (e.g. right after a device reboot) Home would show
 * "library is empty" indefinitely even with addons already installed,
 * since nothing ever re-registered them.
 *
 * myListRepository was lazy before Milestone 7 (only Home's hero, Detail's
 * hero, and the My List screen ever touched it) — now eager, for the same
 * reason playerPreferencesRepository/homeRowPreferencesRepository became
 * eager in Milestone 6 (see that paragraph below): watchlistSyncRepository
 * needs a real instance to wire its onLocalChange push hook onto at
 * construction time, and gaining cloud sync means a pull has to be able to
 * replace this cache on every launch regardless of whether My List has
 * been visited yet this session. A lazy property would also be
 * self-defeating here in practice — watchlistSyncRepository (itself eager,
 * for the reason given further below) reads it in its own constructor
 * call, which would force the lazy initializer to run immediately anyway.
 *
 * authRepository is eager like addonRepository, for the same shape of
 * reason: the auth gate is the very first screen the app shows and needs
 * an answer immediately, so its session load gets a head start here
 * rather than waiting for the gate's ViewModel to be constructed. This is
 * safe to do eagerly because SessionManager defers its one genuinely
 * expensive step (TokenCipher's Android Keystore setup) to first actual
 * use on a background dispatcher, never to construction time.
 *
 * playerPreferencesRepository and homeRowPreferencesRepository were lazy
 * before Milestone 6 (only constructed the first time playback started, or
 * Home/Settings > Home Rows was visited) — now eager, because cloud
 * settings sync means both need to be ready the moment syncManager.syncAll()
 * pulls this account's settings from the server on every launch (see
 * AuthGateViewModel): a pull has to write into both local caches
 * regardless of whether the user has touched either screen yet this
 * session, so the previous "only construct when that specific screen is
 * first visited" laziness no longer reflects how these are actually used.
 *
 * settingsSyncRepository and watchlistSyncRepository are both eager so
 * their constructors can wire each domain's onLocalChange push hook before
 * anything has a chance to mutate it.
 *
 * continueWatchingRepository is eager for the same reason myListRepository
 * is (see above) — its own sync repository is constructed eagerly right
 * after it and reads it as a constructor argument, which forces the same
 * lazy-would-be-self-defeating outcome if declared otherwise. It also
 * needs to be ready synchronously the moment PlayerViewModel looks up a
 * resume position for whatever title/episode is about to play — unlike
 * watchlistSyncRepository, continueWatchingSyncRepository has no
 * onLocalChange hook to wire (nothing here is mutated from a local
 * repository call the way My List/Settings are — see its own kdoc), so
 * eagerness here is purely about that resume-position lookup and
 * pull-on-launch being ready immediately, not about hook wiring order.
 *
 * addonSyncRepository is eager for the same onLocalChange-wiring reason
 * as settingsSyncRepository/watchlistSyncRepository — addonRepository
 * itself was already eager well before Milestone 9 for its own,
 * unrelated reason (see its own paragraph above), so this milestone
 * didn't need to change addonRepository's own laziness, only add its
 * sync counterpart alongside it.
 *
 * syncManager (Milestone 10) is eager and constructed last, once every
 * sync repository it orchestrates already exists — its own init{} block
 * registers a device-wide network-connectivity callback that needs to be
 * armed for the whole process lifetime, the same "start this the moment
 * the process starts, not the moment some screen first needs it" reasoning
 * as addonRepository/authRepository above, just for a different kind of
 * side effect (a registered OS callback instead of a disk read).
 *
 * firstLoginMigrationCoordinator (Milestone 11) is lazy, unlike most of
 * the above: nothing else constructs it as an eager constructor argument
 * the way e.g. watchlistSyncRepository forces myListRepository, and it
 * has no init{} side effect of its own to arm early (no hook to wire, no
 * callback to register) -- QrSignInViewModel is its only caller, and only
 * right after a fresh sign-in completes, so there's no reason for it to
 * exist before then.
 *
 * firstSyncState (Milestone 11) is a plain eager val, not lazy: it's a
 * thin DataStore-backed wrapper with no init{} side effect of its own
 * (DataStore's own delegate property is itself lazy about touching disk
 * until something actually collects `.data`), so there's no cost to
 * constructing it eagerly, and doing so lets both
 * firstLoginMigrationCoordinator and accountSwitchCoordinator (Milestone
 * 12) share the exact same instance instead of each constructing their
 * own redundant wrapper around the same underlying DataStore file.
 *
 * watchedBackfillState is a plain eager val for the exact same reason as
 * firstSyncState just above (same kind of thin DataStore wrapper, no
 * init{} side effect) -- eager here also lets watchlistSyncRepository
 * (which reads it in its own constructor call, same
 * lazy-would-be-self-defeating situation as myListRepository below) and
 * accountSwitchCoordinator share one instance.
 *
 * accountSwitchCoordinator (Milestone 12) is lazy for the same reason
 * firstLoginMigrationCoordinator is: nothing constructs it eagerly as a
 * constructor argument, it has no init{} side effect, and its only
 * caller (AccountViewModel.signOut()) only ever needs it the moment a
 * signed-in user actually taps Sign Out.
 *
 * homeCacheRepository stays lazy: only HomeViewModel ever touches it (to
 * paint instantly from the last successful fetch on cold boot instead of
 * a blank skeleton every launch; see its own doc), and nothing here
 * constructs it as an eager constructor argument the way sync
 * repositories force their local caches.
 *
 * soundPreferencesRepository/uiSoundPlayer follow the same lazy pattern
 * once more, even though MangoNavHost ends up touching both on the very
 * first frame (to pick/play the boot chime and provide UiSoundPlayer to
 * the rest of the tree via LocalUiSoundPlayer) -- lazy still costs nothing
 * there since that first access happens immediately either way, and
 * neither is read as a constructor argument by anything else here.
 */
class AppContainer(context: Context) {
    val addonRepository: AddonRepository = AddonRepository(context)
    /** Asks the addons that offer subtitles which files they have for the video being played. */
    val subtitleFinder: SubtitleFinder = SubtitleFinder(addonRepository)
    val authRepository: AuthRepository = AuthRepository(context)
    val guestGate: GuestGate = GuestGate(authRepository)
    val addonSyncRepository: AddonSyncRepository = AddonSyncRepository(context, addonRepository, authRepository)
    val playerPreferencesRepository: PlayerPreferencesRepository = PlayerPreferencesRepository(context)
    val homeRowPreferencesRepository: HomeRowPreferencesRepository = HomeRowPreferencesRepository(context)
    val blockedGenresRepository: BlockedGenresRepository = BlockedGenresRepository(context)
    /** When Your stats was last reset (per profile, mirrored to the account with the other settings). */
    val statsResetRepository: StatsResetRepository = StatsResetRepository(context)
    val settingsSyncRepository: SettingsSyncRepository = SettingsSyncRepository(
        context, homeRowPreferencesRepository, playerPreferencesRepository, blockedGenresRepository, statsResetRepository, authRepository
    )
    val myListRepository: MyListRepository = MyListRepository(context)
    val homeCacheRepository: HomeCacheRepository by lazy { HomeCacheRepository(context) }
    val watchedBackfillState: WatchedBackfillState = WatchedBackfillState(context)
    val watchlistSyncRepository: WatchlistSyncRepository = WatchlistSyncRepository(
        context, myListRepository, authRepository, watchedBackfillState
    )
    val continueWatchingRepository: ContinueWatchingRepository = ContinueWatchingRepository(context)
    val lastSourceRepository: LastSourceRepository = LastSourceRepository(context)
    /** Which episodes of a show the account has finished or part-watched (read when a show's page opens). */
    val episodeHistoryRepository: com.mangotv.app.data.history.EpisodeHistoryRepository = com.mangotv.app.data.history.EpisodeHistoryRepository(authRepository)
    /** Reports each confirmed "Play in external player" to the developer panel. */
    val externalPlayerRepository: ExternalPlayerRepository = ExternalPlayerRepository(authRepository)
    /** Reports how each viewing ended (played, left early, error) to the developer panel's playback health. */
    val playbackOutcomeRepository: PlaybackOutcomeRepository = PlaybackOutcomeRepository(authRepository)
    val continueWatchingSyncRepository: ContinueWatchingSyncRepository = ContinueWatchingSyncRepository(
        context, continueWatchingRepository, authRepository
    )
    val feedbackRepository: FeedbackRepository = FeedbackRepository(context, authRepository)
    val plusRepository: PlusRepository = PlusRepository(context, authRepository)
    // Eager like authRepository: the active profile must be known before any request or cache read (see AuthGateViewModel).
    val profileRepository: ProfileRepository = ProfileRepository(context, authRepository)
    // "Picked for you": titles removed by hand and what the last launch showed, per account and profile (follows both by itself).
    val pickedStateRepository: PickedStateRepository = PickedStateRepository(context, authRepository, profileRepository)
    /** The "Recent searches" under the Search bar (per account on this device). */
    val searchHistoryRepository: SearchHistoryRepository = SearchHistoryRepository(context, authRepository)
    /** What the person said to the Arc TV Plus popup on Home (Close snoozes it, "Don't show me again" ends it). */
    val plusPromoRepository: PlusPromoRepository = PlusPromoRepository(context, authRepository)
    val plusWelcomeRepository: PlusWelcomeRepository = PlusWelcomeRepository(context)
    /** Which unprompted Plus asks each account has been shown (a gap between any two, a cap on each kind). */
    val plusNudgeRepository: PlusNudgeRepository = PlusNudgeRepository(context, authRepository)
    val syncManager: SyncManager = SyncManager(
        context, settingsSyncRepository, watchlistSyncRepository, continueWatchingSyncRepository, addonSyncRepository, feedbackRepository, pickedStateRepository, plusRepository, profileRepository
    )
    // Lazy: only the "Who's watching?" screen and a profile that vanished underneath the device ever need it.
    val profileSwitcher: ProfileSwitcher by lazy {
        ProfileSwitcher(
            profileRepository = profileRepository,
            watchedBackfillState = watchedBackfillState,
            myListRepository = myListRepository,
            continueWatchingRepository = continueWatchingRepository,
            lastSourceRepository = lastSourceRepository,
            addonRepository = addonRepository,
            homeRowPreferencesRepository = homeRowPreferencesRepository,
            playerPreferencesRepository = playerPreferencesRepository,
            blockedGenresRepository = blockedGenresRepository,
            statsResetRepository = statsResetRepository,
            feedbackRepository = feedbackRepository,
            pickedStateRepository = pickedStateRepository,
            homeCacheRepository = homeCacheRepository,
            settingsSyncRepository = settingsSyncRepository,
            watchlistSyncRepository = watchlistSyncRepository,
            continueWatchingSyncRepository = continueWatchingSyncRepository,
            addonSyncRepository = addonSyncRepository,
            syncManager = syncManager
        )
    }
    init {
        // The profile this device was on is gone: forget its caches (nothing is sent anywhere) before the new profile's library is pulled.
        syncManager.onActiveProfileLost = { profileSwitcher.forgetLocalLibrary() }
    }
    val firstSyncState: FirstSyncState = FirstSyncState(context)
    val firstLoginMigrationCoordinator: FirstLoginMigrationCoordinator by lazy {
        FirstLoginMigrationCoordinator(
            firstSyncState = firstSyncState,
            addonRepository = addonRepository,
            myListRepository = myListRepository,
            continueWatchingRepository = continueWatchingRepository,
            homeRowPreferencesRepository = homeRowPreferencesRepository,
            playerPreferencesRepository = playerPreferencesRepository,
            blockedGenresRepository = blockedGenresRepository,
            settingsSyncRepository = settingsSyncRepository,
            watchlistSyncRepository = watchlistSyncRepository,
            continueWatchingSyncRepository = continueWatchingSyncRepository,
            addonSyncRepository = addonSyncRepository,
            syncManager = syncManager
        )
    }
    val accountSwitchCoordinator: AccountSwitchCoordinator by lazy {
        AccountSwitchCoordinator(
            authRepository = authRepository,
            firstSyncState = firstSyncState,
            watchedBackfillState = watchedBackfillState,
            myListRepository = myListRepository,
            continueWatchingRepository = continueWatchingRepository,
            lastSourceRepository = lastSourceRepository,
            addonRepository = addonRepository,
            homeRowPreferencesRepository = homeRowPreferencesRepository,
            playerPreferencesRepository = playerPreferencesRepository,
            blockedGenresRepository = blockedGenresRepository,
            statsResetRepository = statsResetRepository,
            feedbackRepository = feedbackRepository,
            plusRepository = plusRepository,
            profileRepository = profileRepository,
            pickedStateRepository = pickedStateRepository,
            searchHistoryRepository = searchHistoryRepository,
            plusPromoRepository = plusPromoRepository,
            plusNudgeRepository = plusNudgeRepository,
            settingsSyncRepository = settingsSyncRepository,
            watchlistSyncRepository = watchlistSyncRepository,
            continueWatchingSyncRepository = continueWatchingSyncRepository,
            addonSyncRepository = addonSyncRepository
        )
    }
    // Lazy, same reasoning as trailerRepository below: only "Picked for you" (a Plus preview) reads it.
    val featureCacheRepository: FeatureCacheRepository by lazy { FeatureCacheRepository(context) }
    val layoutPreferencesRepository: LayoutPreferencesRepository by lazy { LayoutPreferencesRepository(context) }
    val trailerPreferencesRepository: TrailerPreferencesRepository by lazy { TrailerPreferencesRepository(context) }
    val soundPreferencesRepository: SoundPreferencesRepository by lazy { SoundPreferencesRepository(context) }
    val uiSoundPlayer: UiSoundPlayer by lazy { UiSoundPlayer(context, soundPreferencesRepository) }

    // Lazy: no local state or side effect of its own to arm early (no
    // hook to wire, no callback to register, no DataStore to warm) --
    // nothing needs it before a Detail page for some title is actually
    // opened.
    val trailerRepository: TrailerRepository by lazy { TrailerRepository(authRepository) }

    // Lazy, same reasoning as trailerRepository above: no side effect to
    // arm early, and nothing needs it before a movie's Detail page is
    // actually opened.
    val releaseDateRepository: ReleaseDateRepository by lazy { ReleaseDateRepository(authRepository) }

    // Lazy, same reasoning as releaseDateRepository: no side effect to arm early, and nothing needs it before a
    // Detail page is actually opened.
    val castRepository: CastRepository by lazy { CastRepository(authRepository) }
    val streamingTitlesRepository: StreamingTitlesRepository by lazy { StreamingTitlesRepository(authRepository) }
    /** "More like this", for the title page and "Picked for you". In the cache folder: Android may clear it when space runs out. */
    val similarTitlesRepository: SimilarTitlesRepository by lazy {
        val api = SimilarTitlesApiClient()
        SimilarTitlesRepository(File(context.cacheDir, "similar")) { id, type -> api.similar(id, isTvShow = type == ContentType.TV_SHOW) }
    }
    /** Which titles are on a streaming service: a search such as "stranger things netflix". */
    val whereToWatchRepository: WhereToWatchRepository by lazy {
        val api = WhereToWatchApiClient()
        WhereToWatchRepository(
            region = { regionOf(Locale.getDefault()) },
            popular = { service, type, providerId -> streamingTitlesRepository.page(service, type, 1, providerId).items },
            ask = api::ask
        )
    }
    /** What only one streaming service has: Disney+'s brands, Crunchyroll's week of new episodes. */
    val serviceGroupsRepository: ServiceGroupsRepository by lazy {
        val api = ServiceGroupsApiClient()
        ServiceGroupsRepository(askEpisodes = { service, from -> api.episodes(service, from, regionOf(Locale.getDefault())) }) { service, group, type, page ->
            api.titles(service, group, isTvShow = type == ContentType.TV_SHOW, page = page, region = regionOf(Locale.getDefault()))
        }
    }

    // Both lazy, same reasoning as trailerRepository above: no side effect
    // to arm early, and UpdateViewModel (the only caller of either) isn't
    // constructed until MangoNavHost's very first composition anyway, so
    // laziness here costs nothing.
    val updateRepository: UpdateRepository by lazy { UpdateRepository() }
    val updatePreferencesRepository: UpdatePreferencesRepository by lazy { UpdatePreferencesRepository(context) }

    // Both lazy: nothing torrent-related (no native library load, no socket, no folder) happens until a torrent source is played or added.
    val torrentIntroStore: TorrentIntroStore by lazy { TorrentIntroStore(context, authRepository) }
    val watchStatsRepository: WatchStatsRepository by lazy { WatchStatsRepository(authRepository, statsResetRepository) }
    val customTorrentRepository: CustomTorrentRepository by lazy { CustomTorrentRepository(context) }
    val torrentStreamManager: TorrentStreamManager by lazy {
        TorrentStreamManager(context, okhttp3.OkHttpClient(), customTorrentRepository)
    }
}
