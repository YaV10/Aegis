package com.thor.silkoverlay

import android.app.Application
import com.thor.silkoverlay.cocoon.GameSessionAndPlaytimeTracker
import com.thor.silkoverlay.cocoon.RecentGamesAndAppsRepository
import com.thor.silkoverlay.music.SquareMusicController
import com.thor.silkoverlay.overlay.SilkOverlayWindowManager
import com.thor.silkoverlay.privileged.SilkPrivilegedClient
import com.thor.silkoverlay.service.HomeInputCoordinator
import com.thor.silkoverlay.system.CocoonSoundEngine
import com.thor.silkoverlay.system.DynamicScreenAccentManager
import com.thor.silkoverlay.system.OverlayPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

class SilkOverlayApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var preferences: OverlayPreferences
        private set

    lateinit var dynamicAccentManager: DynamicScreenAccentManager
        private set

    lateinit var soundEngine: CocoonSoundEngine
        private set

    lateinit var musicController: SquareMusicController
        private set

    lateinit var playtimeTracker: GameSessionAndPlaytimeTracker
        private set

    lateinit var recentRepo: RecentGamesAndAppsRepository
        private set

    lateinit var overlayManager: SilkOverlayWindowManager
        private set

    lateinit var homeCoordinator: HomeInputCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        preferences = OverlayPreferences(this)
        playtimeTracker = GameSessionAndPlaytimeTracker(this)
        playtimeTracker.mediaResolver.configureFrontend(
            preferences.config.value.frontendType,
            preferences.config.value.cocoonFolderPath
        )
        recentRepo = RecentGamesAndAppsRepository(this, preferences, playtimeTracker)
        dynamicAccentManager = DynamicScreenAccentManager(this)
        soundEngine = CocoonSoundEngine(this)
        soundEngine.configure(
            enabled = preferences.config.value.uiSoundsEnabled,
            packId = preferences.config.value.soundPackId
        )
        musicController = SquareMusicController(this)
        musicController.configurePreferredPackage(preferences.config.value.preferredMusicPackage)
        overlayManager = SilkOverlayWindowManager(
            this,
            preferences,
            dynamicAccentManager,
            playtimeTracker,
            recentRepo,
            soundEngine,
            musicController
        )
        homeCoordinator = HomeInputCoordinator(this, preferences, overlayManager)
        SilkPrivilegedClient.ensureStarted(this)

        preferences.config
            .onEach { cfg ->
                playtimeTracker.mediaResolver.configureFrontend(cfg.frontendType, cfg.cocoonFolderPath)
                soundEngine.configure(cfg.uiSoundsEnabled, cfg.soundPackId)
                musicController.configurePreferredPackage(cfg.preferredMusicPackage)
                overlayManager.applyConfigLive(cfg)
            }
            .launchIn(appScope)

        dynamicAccentManager.currentAccent
            .onEach { accent ->
                overlayManager.applyDynamicAccentLive(accent)
            }
            .launchIn(appScope)

        musicController.state
            .onEach { musicState ->
                overlayManager.applyMusicStateLive(
                    musicState = musicState,
                    artwork = musicController.currentArtwork.value,
                    browseArtworks = musicController.browseArtworks.value
                )
            }
            .launchIn(appScope)

        musicController.currentArtwork
            .onEach { art ->
                overlayManager.applyMusicStateLive(
                    musicState = musicController.state.value,
                    artwork = art,
                    browseArtworks = musicController.browseArtworks.value
                )
            }
            .launchIn(appScope)

        musicController.browseArtworks
            .onEach { map ->
                overlayManager.applyMusicStateLive(
                    musicState = musicController.state.value,
                    artwork = musicController.currentArtwork.value,
                    browseArtworks = map
                )
            }
            .launchIn(appScope)
    }

    override fun onTerminate() {
        homeCoordinator.stop()
        overlayManager.release()
        musicController.release()
        soundEngine.release()
        super.onTerminate()
    }
}
