package com.thor.silkoverlay.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.thor.silkoverlay.R
import com.thor.silkoverlay.MainActivity
import com.thor.silkoverlay.SilkOverlayApp
import com.thor.silkoverlay.cocoon.CocoonBitmapLoader
import com.thor.silkoverlay.cocoon.GameOverlayMetadata
import com.thor.silkoverlay.cocoon.GameSessionAndPlaytimeTracker
import com.thor.silkoverlay.cocoon.RecentGameUiItem
import com.thor.silkoverlay.cocoon.RecentGamesAndAppsRepository
import com.thor.silkoverlay.cocoon.RunningTaskUiItem
import com.thor.silkoverlay.music.MusicBrowseItem
import com.thor.silkoverlay.music.MusicPlaybackState
import com.thor.silkoverlay.music.MusicTabNav
import com.thor.silkoverlay.music.SquareMusicController
import com.thor.silkoverlay.privileged.SilkPrivilegedClient
import com.thor.silkoverlay.service.SilkAccessibilityService
import com.thor.silkoverlay.system.ActiveAppInfo
import com.thor.silkoverlay.system.AegisLocaleManager
import com.thor.silkoverlay.system.AppCloser
import com.thor.silkoverlay.system.AynDisplayBrightnessController
import com.thor.silkoverlay.system.CocoonAccentPalette
import com.thor.silkoverlay.system.CocoonSoundEngine
import com.thor.silkoverlay.system.DeviceCapabilitiesDetector
import com.thor.silkoverlay.system.DualVolumeController
import com.thor.silkoverlay.system.DynamicAccentColors
import com.thor.silkoverlay.system.DynamicScreenAccentManager
import com.thor.silkoverlay.system.ForegroundAppTracker
import com.thor.silkoverlay.system.GlobalShortcutAction
import com.thor.silkoverlay.system.OverlayConfig
import com.thor.silkoverlay.system.OverlayPreferences
import com.thor.silkoverlay.system.QuitHoldController
import com.thor.silkoverlay.system.ScreenshotController
import com.thor.silkoverlay.system.ShoulderButton
import com.thor.silkoverlay.system.ThorHardwareSettingsController
import com.thor.silkoverlay.system.TriggerHoldController
import com.thor.silkoverlay.system.UiSoundEvent
import com.thor.silkoverlay.ui.overlay.CocoonBottomHubScreen
import com.thor.silkoverlay.ui.overlay.CocoonOverlayScreen
import com.thor.silkoverlay.ui.overlay.CocoonTopShowcaseScreen
import com.thor.silkoverlay.ui.overlay.DualScreenHubNav
import com.thor.silkoverlay.ui.overlay.ExitTargetScope
import com.thor.silkoverlay.ui.overlay.OverlayAction
import com.thor.silkoverlay.ui.overlay.OverlayTab
import com.thor.silkoverlay.ui.overlay.OverlayUiState
import com.thor.silkoverlay.ui.overlay.PendingExitConfirmation
import com.thor.silkoverlay.ui.overlay.ShoulderHudKind
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

private class OverlayLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun onCreate() {
        savedStateController.performRestore(Bundle())
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    fun onResume() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun onPause() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
    }

    fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}

/**
 * Hosts the full-screen Cocoon 3.0 multi-tab overlay in a WindowManager window on display 0
 * with native hardware blur-behind (API 31+), customizable button pairs (L1/R1 • L2/R2 • Select/Start),
 * combined Home/Quit button (Y) with confirmation modal, direct L3/R3/X shortcuts, in-overlay
 * detailed Audio & Per-Screen Display panel, dual-screen swap, quick launch, and task manager.
 */
class SilkOverlayWindowManager(
    private val appContext: Context,
    private val preferences: OverlayPreferences,
    private val dynamicAccentManager: DynamicScreenAccentManager,
    private val playtimeTracker: GameSessionAndPlaytimeTracker,
    private val recentRepo: RecentGamesAndAppsRepository,
    private val soundEngine: CocoonSoundEngine,
    private val musicController: SquareMusicController
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mediaExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "SilkCocoonMedia").apply { isDaemon = true }
    }
    private val brightnessController = AynDisplayBrightnessController(appContext)
    private val volumeController = DualVolumeController(appContext)
    private val hardwareController = ThorHardwareSettingsController(appContext)
    private val shortcutHud = ShortcutHudOverlay(appContext)
    private val timeFormatter24 = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val timeFormatter12 = SimpleDateFormat("h:mm a", Locale.getDefault())

    private fun formatClock(config: OverlayConfig = preferences.config.value): String =
        (if (config.use24HourClock) timeFormatter24 else timeFormatter12).format(Date())

    private val uiState = MutableStateFlow(OverlayUiState())
    private var rootView: FrameLayout? = null
    private var windowManager: WindowManager? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null

    private var bottomRootView: FrameLayout? = null
    private var bottomWindowManager: WindowManager? = null
    private var bottomLayoutParams: WindowManager.LayoutParams? = null
    private var bottomLifecycleOwner: OverlayLifecycleOwner? = null

    private val previewMediaCache = LinkedHashMap<String, Triple<ImageBitmap?, ImageBitmap?, ImageBitmap?>>()

    private var statusReceiver: BroadcastReceiver? = null
    private var isHiding = false
    private var isPreparingShow = false

    private var lastStickNavDirX = 0
    private var lastStickNavDirY = 0
    private var lastStickNavTimeXMs = 0L
    private var lastStickNavTimeYMs = 0L

    private var isThumbLPressed = false
    private var isThumbRPressed = false
    private var thumbChordConsumed = false

    private var quitHoldRunnable: Runnable? = null
    private val shoulderHudHideRunnable = Runnable {
        uiState.value = uiState.value.copy(activeShoulderHudKind = null)
    }

    private val appIconCache = mutableMapOf<String, ImageBitmap>()

    private val homeQuitHoldController = QuitHoldController(
        holdDurationMs = QuitHoldController.DEFAULT_HOLD_DURATION_MS,
        schedule = { delayMs, action ->
            quitHoldRunnable?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable { action() }
            quitHoldRunnable = r
            mainHandler.postDelayed(r, delayMs)
        },
        cancelScheduled = {
            quitHoldRunnable?.let { mainHandler.removeCallbacks(it) }
            quitHoldRunnable = null
        },
        nowMs = { SystemClock.uptimeMillis() },
        onHoldingChanged = { holding ->
            uiState.value = uiState.value.copy(isHoldingQuit = holding)
        },
        onShortPress = {
            // Short Y / tap -> ask confirmation before returning to Cocoon Home
            openExitConfirmation(PendingExitConfirmation.GO_HOME)
        },
        onHoldCompleted = {
            // Hold Y (650 ms) -> haptic + ask confirmation before force-stopping the game
            performConfirmHaptic()
            val canQuitAny = !uiState.value.activeApp.isLauncher || uiState.value.bottomActiveTask != null
            val target = if (canQuitAny) {
                PendingExitConfirmation.QUIT_GAME
            } else {
                PendingExitConfirmation.GO_HOME
            }
            openExitConfirmation(target)
        }
    )

    private val shoulderRunnables = mutableMapOf<ShoulderButton, Runnable>()
    private val triggerController = TriggerHoldController(
        schedule = { button, delayMs, action ->
            shoulderRunnables.remove(button)?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable { action() }
            shoulderRunnables[button] = r
            mainHandler.postDelayed(r, delayMs)
        },
        cancel = { button ->
            shoulderRunnables.remove(button)?.let { mainHandler.removeCallbacks(it) }
        },
        onStep = { button -> handleAssignedPairButtonStep(button) },
        onPressedStateChanged = { pressed ->
            uiState.value = uiState.value.copy(pressedShoulders = pressed)
        }
    )

    private val clockTickRunnable = object : Runnable {
        override fun run() {
            if (!isShowing) return
            refreshSystemStatus()
            val curMeta = uiState.value.gameMeta
            if (curMeta != null && curMeta.isLiveGame) {
                val updatedSession = playtimeTracker.getCurrentSessionDurationMs(curMeta.gameKey)
                val updatedTotal = maxOf(curMeta.totalPlaytimeMs, updatedSession)
                uiState.value = uiState.value.copy(
                    gameMeta = curMeta.copy(
                        currentSessionMs = updatedSession,
                        totalPlaytimeMs = updatedTotal
                    )
                )
            }
            musicController.pollPosition()
            mainHandler.postDelayed(this, 1_000L)
        }
    }

    val isShowing: Boolean
        get() = rootView != null && !isHiding

    fun toggle(overlayContext: Context = appContext, useAccessibilityType: Boolean = false) {
        mainHandler.post {
            if (isShowing || isPreparingShow) {
                hide()
            } else {
                show(overlayContext, useAccessibilityType)
            }
        }
    }

    fun show(overlayContext: Context = appContext, useAccessibilityType: Boolean = false) {
        mainHandler.post {
            if ((rootView != null && !isHiding) || isPreparingShow) return@post
            if (rootView != null) forceRemoveImmediate()
            shortcutHud.hideImmediate()

            val windowType = if (useAccessibilityType) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            } else if (Settings.canDrawOverlays(appContext)) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                Log.w(TAG, "Cannot show overlay: neither accessibility overlay nor SYSTEM_ALERT_WINDOW available")
                return@post
            }

            val config = preferences.config.value
            val activeApp = ForegroundAppTracker.resolveActiveAppInfo(appContext)
            val gameMeta = playtimeTracker.resolveMetadata(activeApp, allowPrivilegedIpc = false)
            val svc = overlayContext as? SilkAccessibilityService

            if (config.accentPalette == CocoonAccentPalette.DYNAMIC) {
                isPreparingShow = true
                dynamicAccentManager.captureBeforeOverlayShow(svc, activeApp, gameMeta.media) { accent ->
                    mainHandler.post {
                        if (!isPreparingShow) return@post
                        isPreparingShow = false
                        attachOverlayWindow(overlayContext, windowType, config, activeApp, gameMeta, accent)
                    }
                }
            } else {
                attachOverlayWindow(
                    overlayContext,
                    windowType,
                    config,
                    activeApp,
                    gameMeta,
                    dynamicAccentManager.currentAccent.value
                )
            }
        }
    }

    private fun attachOverlayWindow(
        overlayContext: Context,
        windowType: Int,
        config: OverlayConfig,
        initialActiveApp: ActiveAppInfo,
        initialGameMeta: GameOverlayMetadata,
        initialDynamicAccent: DynamicAccentColors
    ) {
        if (rootView != null && !isHiding) return
        if (rootView != null) forceRemoveImmediate()

        val displayManager = appContext.getSystemService(DisplayManager::class.java)
        val topDisplay = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        val baseDisplayContext = if (topDisplay != null && windowType != WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) {
            overlayContext.createDisplayContext(topDisplay)
        } else {
            overlayContext
        }
        val displayContext = AegisLocaleManager.wrapContext(baseDisplayContext, config.appLanguage)
        val wm = displayContext.getSystemService(WindowManager::class.java) ?: return
        windowManager = wm

        val caps = DeviceCapabilitiesDetector.detect(appContext)
        val secondaryId = RecentGamesAndAppsRepository.resolveSecondaryDisplayId(appContext)
        val hasSecondary = secondaryId != null
        val secondaryDisplay = secondaryId?.let { displayManager?.getDisplay(it) }
        val wantsDualScreen = config.dualScreenOverlayEnabled &&
            secondaryDisplay != null &&
            secondaryDisplay.state != Display.STATE_OFF

        homeQuitHoldController.reset()
        resetThumbChordState()
        mainHandler.removeCallbacks(shoulderHudHideRunnable)

        val hwState = hardwareController.readState(brightnessController, volumeController)
        val avgBright = if (hasSecondary) {
            ((hwState.topBrightnessPercent + hwState.bottomBrightnessPercent) / 2f).roundToInt().coerceIn(0, 100)
        } else {
            hwState.topBrightnessPercent
        }
        val avgVol = if (hasSecondary) {
            ((hwState.mediaVolumePercent + hwState.secondaryVolumePercent) / 2f).roundToInt().coerceIn(0, 100)
        } else {
            hwState.mediaVolumePercent
        }

        // Always open on primary tab (NOW_PLAYING) with no modals open
        uiState.value = OverlayUiState(
            config = config,
            dynamicAccent = initialDynamicAccent,
            activeApp = initialActiveApp,
            gameMeta = initialGameMeta,
            heroBitmap = null,
            logoBitmap = null,
            cocoonIconBitmap = null,
            brightnessPercent = avgBright,
            volumePercent = avgVol,
            selectedTab = OverlayTab.NOW_PLAYING,
            isTabBarFocused = false,
            selectedAction = OverlayAction.RESUME,
            isHoldingQuit = false,
            pressedShoulders = emptySet(),
            activeShoulderHudKind = null,
            batteryPercent = readBatteryPercent(),
            isCharging = readIsCharging(),
            isWifiConnected = readWifiConnected(),
            clockText = formatClock(config),
            isClosing = false,
            hasBottomDisplay = hasSecondary,
            supports120Hz = caps.supports120Hz,
            supportsJoystickLed = caps.supportsJoystickLed,
            secondaryDisplayId = secondaryId,
            pendingExitConfirmation = null,
            confirmationFocusIndex = 0,
            isQuickSettingsOpen = false,
            quickSettingsIndex = 0,
            isEditingQuickSettingSlider = false,
            detailedHardware = hwState,
            quickLaunchRow = 0,
            quickLaunchCol = 0,
            isAppPickerOpen = false,
            appPickerIndex = 0,
            taskManagerInToolbar = false,
            taskManagerIndex = 0,
            isDualScreenActive = wantsDualScreen,
            bottomHubIndex = DualScreenHubNav.IDX_RESUME,
            bottomHubLastCol = 0,
            isEditingBottomHubSlider = false,
            previewGameKey = null,
            previewHeroBitmap = null,
            previewLogoBitmap = null,
            previewIconBitmap = null,
            music = musicController.state.value,
            musicArtworkBitmap = musicController.currentArtwork.value,
            musicBrowseArtworks = musicController.browseArtworks.value,
            musicSection = MusicTabNav.SECTION_TRANSPORT,
            musicTransportIndex = MusicTabNav.TRANSPORT_PLAY_PAUSE,
            musicLastTransportIndex = MusicTabNav.TRANSPORT_PLAY_PAUSE,
            musicBrowseIndex = 0
        )
        if (config.showMusicTab) {
            musicController.onOverlayOpened()
        }

        // Async: refine Display-0 active app, shortcut/ROM metadata, tasks, RAM, recent games & pinned apps
        mediaExecutor.execute {
            val rawTasks = recentRepo.loadRunningTasks()
            val topScreenTask = rawTasks.firstOrNull { it.displayId == Display.DEFAULT_DISPLAY && it.isVisible }
            val resolvedActiveApp = if (topScreenTask != null && topScreenTask.packageName != initialActiveApp.packageName) {
                buildActiveAppInfo(topScreenTask.packageName)
            } else {
                initialActiveApp
            }

            val refinedMeta = if (!resolvedActiveApp.isLauncher) {
                playtimeTracker.resolveMetadata(resolvedActiveApp, allowPrivilegedIpc = true)
            } else {
                playtimeTracker.resolveMetadata(resolvedActiveApp, allowPrivilegedIpc = false)
            }
            val refinedMedia = refinedMeta.media
            val hero = CocoonBitmapLoader.loadImageBitmap(refinedMedia.heroFile, maxWidth = 960, maxHeight = 540)
            val logo = CocoonBitmapLoader.loadImageBitmap(refinedMedia.logoFile, maxWidth = 520, maxHeight = 220)
            val icon = CocoonBitmapLoader.loadImageBitmap(refinedMedia.iconFile, maxWidth = 192, maxHeight = 192)

            mainHandler.post {
                if (isShowing) {
                    uiState.value = uiState.value.copy(
                        activeApp = resolvedActiveApp,
                        gameMeta = refinedMeta,
                        heroBitmap = hero,
                        logoBitmap = logo,
                        cocoonIconBitmap = icon
                    )
                }
            }

            val tasks = rawTasks.map { t ->
                if (refinedMeta.isLiveGame && t.packageName == resolvedActiveApp.packageName && t.title != refinedMeta.title) {
                    t.copy(subtitle = refinedMeta.title)
                } else {
                    t
                }
            }
            val ram = recentRepo.readRamStatus()
            val taskIcons = loadAppIconsForPackages(tasks.map { it.packageName })
            val bottomTask = resolveBottomActiveTask(tasks, secondaryId)
            mainHandler.post {
                if (isShowing) {
                    uiState.value = uiState.value.copy(
                        runningTasks = tasks,
                        bottomActiveTask = bottomTask,
                        ramStatus = ram,
                        appIconBitmaps = uiState.value.appIconBitmaps + taskIcons
                    )
                }
            }

            val recentGames = recentRepo.loadRecentGames(maxItems = 18, allowPrivilegedIpc = true)
            var syncedMeta: GameOverlayMetadata? = null
            var syncedHero: ImageBitmap? = null
            var syncedLogo: ImageBitmap? = null
            var syncedIcon: ImageBitmap? = null
            if (resolvedActiveApp.isLauncher && recentGames.isNotEmpty()) {
                val topRecent = recentGames.first()
                playtimeTracker.syncLastPlayedFromRecentItem(topRecent)
                if (topRecent.gameKey != refinedMeta.gameKey ||
                    !refinedMeta.isLastPlayedPreview ||
                    topRecent.totalPlaytimeMs > refinedMeta.totalPlaytimeMs
                ) {
                    syncedMeta = GameOverlayMetadata(
                        gameKey = topRecent.gameKey,
                        title = topRecent.title,
                        subtitle = topRecent.subtitle,
                        platformBadge = topRecent.platformBadge,
                        isLiveGame = false,
                        isLastPlayedPreview = true,
                        media = topRecent.media,
                        currentSessionMs = 0L,
                        totalPlaytimeMs = topRecent.totalPlaytimeMs
                    )
                    syncedHero = CocoonBitmapLoader.loadImageBitmap(topRecent.media.heroFile, maxWidth = 960, maxHeight = 540)
                    syncedLogo = CocoonBitmapLoader.loadImageBitmap(topRecent.media.logoFile, maxWidth = 520, maxHeight = 220)
                    syncedIcon = CocoonBitmapLoader.loadImageBitmap(topRecent.media.iconFile, maxWidth = 192, maxHeight = 192)
                }
            }
            val pinnedApps = recentRepo.loadPinnedApps()
            val recentThumbs = mutableMapOf<String, ImageBitmap>()
            recentGames.forEach { item ->
                val file = item.media.heroFile ?: item.media.iconFile
                val bmp = CocoonBitmapLoader.loadImageBitmap(file, maxWidth = 360, maxHeight = 200)
                if (bmp != null) recentThumbs[item.gameKey] = bmp
            }
            val appIcons = loadAppIconsForPackages(
                pinnedApps.map { it.packageName } + recentGames.mapNotNull { it.fallbackPackage }
            )
            mainHandler.post {
                if (isShowing) {
                    val cur = uiState.value
                    uiState.value = cur.copy(
                        recentGames = recentGames,
                        recentGameBitmaps = recentThumbs,
                        pinnedApps = pinnedApps,
                        appIconBitmaps = cur.appIconBitmaps + appIcons,
                        gameMeta = syncedMeta ?: cur.gameMeta,
                        heroBitmap = if (syncedMeta != null) syncedHero else cur.heroBitmap,
                        logoBitmap = if (syncedMeta != null) syncedLogo else cur.logoBitmap,
                        cocoonIconBitmap = if (syncedMeta != null) syncedIcon else cur.cocoonIconBitmap
                    )
                }
            }
        }

        val owner = OverlayLifecycleOwner()
        owner.onCreate()
        lifecycleOwner = owner

        val container = object : FrameLayout(displayContext) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (handleOverlayKeyEvent(event)) return true
                return super.dispatchKeyEvent(event)
            }

            override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
                if (handleOverlayMotionEvent(event)) return true
                return super.dispatchGenericMotionEvent(event)
            }

            override fun onAttachedToWindow() {
                super.onAttachedToWindow()
                applyImmersiveMode(this)
                requestFocus()
            }

            override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
                super.onWindowFocusChanged(hasWindowFocus)
                if (hasWindowFocus) applyImmersiveMode(this)
            }
        }.apply {
            isFocusable = true
            isFocusableInTouchMode = true
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
        }

        val composeView = ComposeView(displayContext).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                val state by uiState.collectAsState()
                if (state.isDualScreenActive) {
                    CocoonTopShowcaseScreen(
                        state = state,
                        onSelectTab = { tab -> selectTab(tab, fromTouch = true) },
                        onResume = { hide() },
                        onSelectExitScope = { scope -> selectExitScope(scope) },
                        onConfirmExit = { executeConfirmedExit() },
                        onCancelExit = { cancelExitConfirmation() },
                        onMusicTogglePlayPause = { performMusicTogglePlayPause() },
                        onMusicPrevious = { performMusicPrevious() },
                        onMusicNext = { performMusicNext() }
                    )
                } else {
                    CocoonOverlayScreen(
                        state = state,
                        onSelectTab = { tab -> selectTab(tab, fromTouch = true) },
                        onResume = { hide() },
                        onHomeQuitPressStart = { homeQuitHoldController.onPressDown() },
                        onHomeQuitPressEnd = { homeQuitHoldController.onPressUp() },
                        onTakeScreenshot = { performTakeScreenshot(Display.DEFAULT_DISPLAY) },
                        onTakeBottomScreenshot = {
                            performTakeScreenshot(uiState.value.secondaryDisplayId ?: Display.DEFAULT_DISPLAY)
                        },
                        onSwapScreens = { performSwapScreens() },
                        onOpenAndroidRecents = { performOpenAndroidRecents() },
                        onOpenQuickSettings = { openQuickSettings() },
                        onCloseQuickSettings = { closeQuickSettings() },
                        onOpenFullAppSettings = { performOpenFullAppSettings() },
                        onSelectExitScope = { scope -> selectExitScope(scope) },
                        onConfirmExit = { executeConfirmedExit() },
                        onCancelExit = { cancelExitConfirmation() },
                        onSetTopBrightness = { pct -> setTopBrightnessPercent(pct) },
                        onSetBottomBrightness = { pct -> setBottomBrightnessPercent(pct) },
                        onSyncBrightness = { syncBrightnessToTop() },
                        onSetRefresh120Hz = { hz120 -> setRefreshRate120Hz(hz120) },
                        onSetNightLight = { on -> setNightLight(on) },
                        onSetJoystickLed = { pct -> setJoystickLed(pct) },
                        onSetTopVolume = { pct -> setTopVolumePercent(pct) },
                        onSetSecondaryVolume = { pct -> setSecondaryVolumePercent(pct) },
                        onSyncVolume = { syncVolumeToTop() },
                        onSetNotifVolume = { pct -> setNotificationVolumePercent(pct) },
                        onSetHaptics = { on -> setHapticsEnabled(on) },
                        onStepVolume = { dir -> applyVolumeStep(dir) },
                        onSetVolume = { pct -> setVolumePercent(pct) },
                        onStepBrightness = { dir -> applyBrightnessStep(dir) },
                        onSetBrightness = { pct -> setBothBrightnessPercent(pct) },
                        onLaunchRecentGame = { item, displayId -> performLaunchRecentGame(item, displayId) },
                        onLaunchApp = { pkg, displayId -> performLaunchApp(pkg, displayId) },
                        onOpenAppPicker = { openAppPicker() },
                        onCloseAppPicker = { closeAppPicker() },
                        onTogglePinApp = { pkg -> togglePinApp(pkg) },
                        onCloseAllTasks = { performCloseAllTasks() },
                        onFocusTask = { task -> performFocusTask(task) },
                        onMoveTaskOtherDisplay = { task -> performMoveTaskOtherDisplay(task) },
                        onCloseTask = { task -> performCloseTask(task) },
                        onMusicTogglePlayPause = { performMusicTogglePlayPause() },
                        onMusicPrevious = { performMusicPrevious() },
                        onMusicNext = { performMusicNext() },
                        onMusicToggleShuffle = { performMusicToggleShuffle() },
                        onMusicCycleRepeat = { performMusicCycleRepeat() },
                        onMusicSeekTo = { pos -> musicController.seekTo(pos) },
                        onMusicOpenSquare = { performOpenSquareApp() },
                        onMusicBrowseInto = { item -> performMusicBrowseInto(item) },
                        onMusicPlayBrowseItem = { item -> performMusicPlayBrowseItem(item) },
                        onMusicPlayAllFolder = { performMusicPlayAllFolder() },
                        onMusicNavigateUp = { performMusicNavigateUp() },
                        onMusicRefreshLibrary = { performMusicRefreshLibrary() }
                    )
                }
            }
        }
        container.addView(
            composeView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val lp = buildLayoutParams(windowType, config)
        layoutParams = lp
        rootView = container
        isHiding = false

        var dualAttached = false
        if (wantsDualScreen && secondaryDisplay != null) {
            dualAttached = attachBottomOverlayWindow(
                overlayContext = overlayContext,
                fallbackWindowType = windowType,
                secondaryDisplay = secondaryDisplay,
                config = config
            )
            if (!dualAttached) {
                uiState.value = uiState.value.copy(isDualScreenActive = false)
            }
        }

        try {
            wm.addView(container, lp)
            owner.onResume()
            registerStatusReceiver()
            soundEngine.play(UiSoundEvent.OPEN_OVERLAY)
            mainHandler.removeCallbacks(clockTickRunnable)
            mainHandler.postDelayed(clockTickRunnable, 1_000L)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to add overlay window", t)
            forceRemoveImmediate()
        }
    }

    private fun attachBottomOverlayWindow(
        overlayContext: Context,
        fallbackWindowType: Int,
        secondaryDisplay: Display,
        config: OverlayConfig
    ): Boolean {
        val displayCtx = try {
            overlayContext.createDisplayContext(secondaryDisplay)
        } catch (t: Throwable) {
            Log.w(TAG, "createDisplayContext(display=${secondaryDisplay.displayId}) failed", t)
            return false
        }
        val localizedDisplayCtx = AegisLocaleManager.wrapContext(displayCtx, config.appLanguage)

        val typeCandidates = buildList {
            if (Settings.canDrawOverlays(appContext)) add(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
            if (fallbackWindowType != WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) add(fallbackWindowType)
        }
        for (bType in typeCandidates) {
            val windowCtx = try {
                localizedDisplayCtx.createWindowContext(bType, null)
            } catch (t: Throwable) {
                Log.d(TAG, "createWindowContext(display=${secondaryDisplay.displayId}, type=$bType) fallback", t)
                localizedDisplayCtx
            }
            val bWm = windowCtx.getSystemService(WindowManager::class.java) ?: continue

            val bOwner = OverlayLifecycleOwner()
            bOwner.onCreate()

            val bContainer = object : FrameLayout(windowCtx) {
                override fun onAttachedToWindow() {
                    super.onAttachedToWindow()
                    applyImmersiveMode(this)
                    requestApplyInsets()
                }
            }.apply {
                setViewTreeLifecycleOwner(bOwner)
                setViewTreeViewModelStoreOwner(bOwner)
                setViewTreeSavedStateRegistryOwner(bOwner)
            }

            val bComposeView = ComposeView(windowCtx).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setContent {
                    val state by uiState.collectAsState()
                    CocoonBottomHubScreen(
                        state = state,
                        onSelectTab = { tab -> selectTab(tab, fromTouch = true) },
                        onResume = { hide() },
                        onHomeQuitPressStart = { homeQuitHoldController.onPressDown() },
                        onHomeQuitPressEnd = { homeQuitHoldController.onPressUp() },
                        onTakeScreenshot = { performTakeScreenshot(Display.DEFAULT_DISPLAY) },
                        onTakeBottomScreenshot = {
                            performTakeScreenshot(uiState.value.secondaryDisplayId ?: Display.DEFAULT_DISPLAY)
                        },
                        onSwapScreens = { performSwapScreens() },
                        onOpenAndroidRecents = { performOpenAndroidRecents() },
                        onOpenQuickSettings = { openQuickSettings() },
                        onCloseQuickSettings = { closeQuickSettings() },
                        onOpenFullAppSettings = { performOpenFullAppSettings() },
                        onSetTopBrightness = { pct -> setTopBrightnessPercent(pct) },
                        onSetBottomBrightness = { pct -> setBottomBrightnessPercent(pct) },
                        onSyncBrightness = { syncBrightnessToTop() },
                        onSetRefresh120Hz = { hz120 -> setRefreshRate120Hz(hz120) },
                        onSetNightLight = { on -> setNightLight(on) },
                        onSetJoystickLed = { pct -> setJoystickLed(pct) },
                        onSetTopVolume = { pct -> setTopVolumePercent(pct) },
                        onSetSecondaryVolume = { pct -> setSecondaryVolumePercent(pct) },
                        onSyncVolume = { syncVolumeToTop() },
                        onSetNotifVolume = { pct -> setNotificationVolumePercent(pct) },
                        onSetHaptics = { on -> setHapticsEnabled(on) },
                        onStepVolume = { dir -> applyVolumeStep(dir) },
                        onSetVolume = { pct -> setVolumePercent(pct) },
                        onStepBrightness = { dir -> applyBrightnessStep(dir) },
                        onSetBrightness = { pct -> setBothBrightnessPercent(pct) },
                        onLaunchRecentGame = { item, displayId -> performLaunchRecentGame(item, displayId) },
                        onLaunchApp = { pkg, displayId -> performLaunchApp(pkg, displayId) },
                        onOpenAppPicker = { openAppPicker() },
                        onCloseAppPicker = { closeAppPicker() },
                        onTogglePinApp = { pkg -> togglePinApp(pkg) },
                        onCloseAllTasks = { performCloseAllTasks() },
                        onFocusTask = { task -> performFocusTask(task) },
                        onMoveTaskOtherDisplay = { task -> performMoveTaskOtherDisplay(task) },
                        onCloseTask = { task -> performCloseTask(task) },
                        onMusicTogglePlayPause = { performMusicTogglePlayPause() },
                        onMusicPrevious = { performMusicPrevious() },
                        onMusicNext = { performMusicNext() },
                        onMusicToggleShuffle = { performMusicToggleShuffle() },
                        onMusicCycleRepeat = { performMusicCycleRepeat() },
                        onMusicSeekTo = { pos -> musicController.seekTo(pos) },
                        onMusicOpenSquare = { performOpenSquareApp() },
                        onMusicBrowseInto = { item -> performMusicBrowseInto(item) },
                        onMusicPlayBrowseItem = { item -> performMusicPlayBrowseItem(item) },
                        onMusicPlayAllFolder = { performMusicPlayAllFolder() },
                        onMusicNavigateUp = { performMusicNavigateUp() },
                        onMusicRefreshLibrary = { performMusicRefreshLibrary() }
                    )
                }
            }
            bContainer.addView(
                bComposeView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )

            val bLp = buildBottomLayoutParams(bType, config)
            try {
                bWm.addView(bContainer, bLp)
                bOwner.onResume()
                bottomWindowManager = bWm
                bottomRootView = bContainer
                bottomLayoutParams = bLp
                bottomLifecycleOwner = bOwner
                Log.i(TAG, "Attached bottom control hub on display ${secondaryDisplay.displayId} (type=$bType)")
                return true
            } catch (t: Throwable) {
                Log.w(TAG, "Bottom overlay addView failed on display ${secondaryDisplay.displayId} type=$bType", t)
                try {
                    bOwner.onDestroy()
                } catch (_: Throwable) {
                }
            }
        }
        return false
    }

    private fun buildActiveAppInfo(packageName: String): ActiveAppInfo {
        val launcherPkg = ForegroundAppTracker.resolveHomeLauncherPackage(appContext)
        val isLauncher = (launcherPkg != null && packageName == launcherPkg) ||
            AppCloser.isProtectedPackage(packageName, launcherPkg)
        val pm = appContext.packageManager
        val label = try {
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
        } catch (_: Throwable) {
            packageName
        }
        val icon = try {
            pm.getApplicationIcon(packageName)
        } catch (_: Throwable) {
            null
        }
        return ActiveAppInfo(packageName, label, icon, isLauncher)
    }

    fun applyDynamicAccentLive(accent: DynamicAccentColors) {
        mainHandler.post {
            uiState.value = uiState.value.copy(dynamicAccent = accent)
        }
    }

    fun applyMusicStateLive(
        musicState: MusicPlaybackState,
        artwork: ImageBitmap?,
        browseArtworks: Map<String, ImageBitmap>
    ) {
        mainHandler.post {
            val cur = uiState.value
            val maxBrowse = (musicState.browseItems.size - 1).coerceAtLeast(0)
            uiState.value = cur.copy(
                music = musicState,
                musicArtworkBitmap = artwork,
                musicBrowseArtworks = browseArtworks,
                musicBrowseIndex = cur.musicBrowseIndex.coerceIn(0, maxBrowse)
            )
        }
    }

    fun applyConfigLive(config: OverlayConfig) {
        mainHandler.post {
            if (!isShowing) return@post
            val cur = uiState.value
            val validTabs = config.enabledOverlayTabs()
            val safeTab = if (cur.selectedTab in validTabs) cur.selectedTab else OverlayTab.NOW_PLAYING
            uiState.value = cur.copy(
                config = config,
                selectedTab = safeTab,
                clockText = formatClock(config)
            )
            updateWindowBlurAndDim(windowManager, rootView, layoutParams, config)
            updateWindowBlurAndDim(bottomWindowManager, bottomRootView, bottomLayoutParams, config)
        }
    }

    private fun updateWindowBlurAndDim(
        wm: WindowManager?,
        view: FrameLayout?,
        lp: WindowManager.LayoutParams?,
        config: OverlayConfig
    ) {
        if (wm == null || view == null || lp == null) return
        val wantsBlur = config.blurRadiusPx > 0 && config.backdropMode != com.thor.silkoverlay.system.OverlayBackdropMode.OLED_BLACK
        lp.blurBehindRadius = if (wantsBlur) config.blurRadiusPx else 0
        lp.dimAmount = if (config.backdropMode == com.thor.silkoverlay.system.OverlayBackdropMode.OLED_BLACK) 0f else (config.dimPercent / 100f).coerceIn(0f, 0.75f)
        if (wantsBlur) {
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        } else {
            lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
        }
        try {
            wm.updateViewLayout(view, lp)
        } catch (_: Throwable) {
        }
    }

    fun hide() {
        mainHandler.post {
            isPreparingShow = false
            if (rootView == null || isHiding) return@post
            isHiding = true
            soundEngine.play(UiSoundEvent.BACK)
            homeQuitHoldController.reset()
            resetThumbChordState()
            triggerController.releaseAll()
            uiState.value = uiState.value.copy(isClosing = true)
            mainHandler.postDelayed({
                forceRemoveImmediate()
            }, 140L)
        }
    }

    fun forceRemoveImmediate() {
        isPreparingShow = false
        mainHandler.removeCallbacks(clockTickRunnable)
        mainHandler.removeCallbacks(shoulderHudHideRunnable)
        homeQuitHoldController.reset()
        resetThumbChordState()
        triggerController.releaseAll()
        unregisterStatusReceiver()
        musicController.onOverlayClosed()
        val bView = bottomRootView
        val bWm = bottomWindowManager
        val bOwner = bottomLifecycleOwner
        bottomRootView = null
        bottomWindowManager = null
        bottomLayoutParams = null
        bottomLifecycleOwner = null

        val view = rootView
        val wm = windowManager
        val owner = lifecycleOwner
        rootView = null
        windowManager = null
        layoutParams = null
        lifecycleOwner = null
        isHiding = false

        if (bView != null && bWm != null) {
            try {
                bWm.removeViewImmediate(bView)
            } catch (_: Throwable) {
            }
        }
        if (bOwner != null) {
            try {
                bOwner.onPause()
                bOwner.onDestroy()
            } catch (_: Throwable) {
            }
        }

        if (view != null && wm != null) {
            try {
                wm.removeViewImmediate(view)
            } catch (_: Throwable) {
            }
        }
        if (owner != null) {
            try {
                owner.onPause()
                owner.onDestroy()
            } catch (_: Throwable) {
            }
        }
    }

    fun release() {
        forceRemoveImmediate()
        shortcutHud.hideImmediate()
        mediaExecutor.shutdownNow()
        brightnessController.release()
        volumeController.release()
        hardwareController.release()
    }

    fun executeGlobalShortcut(
        action: GlobalShortcutAction,
        overlayContext: Context = appContext,
        useAccessibilityType: Boolean = false
    ) {
        val config = preferences.config.value
        val step = config.stepPercent
        val accentArgb = if (config.accentPalette == CocoonAccentPalette.DYNAMIC) {
            dynamicAccentManager.currentAccent.value.startArgb
        } else {
            config.accentPalette.startHex.toInt()
        }
        val secondaryId = RecentGamesAndAppsRepository.resolveSecondaryDisplayId(appContext)

        val resCtx = AegisLocaleManager.localizedResourcesContext(appContext)
        when (action) {
            GlobalShortcutAction.VOLUME_DOWN -> {
                val avg = volumeController.stepGlobalVolume(-1, step)
                soundEngine.play(UiSoundEvent.SLIDER_DOWN)
                shortcutHud.showSlider(overlayContext, useAccessibilityType, resCtx.getString(R.string.pair_volume), avg, accentArgb)
            }
            GlobalShortcutAction.VOLUME_UP -> {
                val avg = volumeController.stepGlobalVolume(1, step)
                soundEngine.play(UiSoundEvent.SLIDER_UP)
                shortcutHud.showSlider(overlayContext, useAccessibilityType, resCtx.getString(R.string.pair_volume), avg, accentArgb)
            }
            GlobalShortcutAction.BRIGHTNESS_DOWN -> {
                val avg = brightnessController.stepBothScreens(-1, step)
                soundEngine.play(UiSoundEvent.SLIDER_DOWN)
                shortcutHud.showSlider(overlayContext, useAccessibilityType, resCtx.getString(R.string.pair_brightness), avg, accentArgb)
            }
            GlobalShortcutAction.BRIGHTNESS_UP -> {
                val avg = brightnessController.stepBothScreens(1, step)
                soundEngine.play(UiSoundEvent.SLIDER_UP)
                shortcutHud.showSlider(overlayContext, useAccessibilityType, resCtx.getString(R.string.pair_brightness), avg, accentArgb)
            }
            GlobalShortcutAction.SCREENSHOT_TOP -> {
                soundEngine.play(UiSoundEvent.POP)
                ScreenshotController.captureScreenAfterOverlayDismiss(appContext, Display.DEFAULT_DISPLAY)
            }
            GlobalShortcutAction.SCREENSHOT_BOTTOM -> {
                soundEngine.play(UiSoundEvent.POP)
                ScreenshotController.captureScreenAfterOverlayDismiss(
                    appContext,
                    secondaryId ?: Display.DEFAULT_DISPLAY
                )
            }
            GlobalShortcutAction.SWAP_SCREENS -> {
                if (secondaryId == null) {
                    shortcutHud.showMessage(overlayContext, useAccessibilityType, resCtx.getString(R.string.hud_bottom_unavailable), accentArgb)
                    return
                }
                soundEngine.play(UiSoundEvent.SWAP_SCREENS)
                shortcutHud.showMessage(overlayContext, useAccessibilityType, resCtx.getString(R.string.hud_screens_swapped), accentArgb)
                val launcherPkg = ForegroundAppTracker.resolveHomeLauncherPackage(appContext).orEmpty()
                mediaExecutor.execute {
                    SilkPrivilegedClient.swapDisplays(appContext, Display.DEFAULT_DISPLAY, secondaryId, launcherPkg)
                }
            }
            GlobalShortcutAction.TOGGLE_SCREEN_FOCUS -> {
                if (secondaryId == null) {
                    shortcutHud.showMessage(overlayContext, useAccessibilityType, resCtx.getString(R.string.hud_bottom_unavailable), accentArgb)
                    return
                }
                mediaExecutor.execute {
                    val focused = SilkPrivilegedClient.toggleDisplayFocus(
                        appContext,
                        Display.DEFAULT_DISPLAY,
                        secondaryId
                    )
                    mainHandler.post {
                        soundEngine.play(UiSoundEvent.POP)
                        val label = when (focused) {
                            secondaryId -> resCtx.getString(R.string.hud_focus_bottom)
                            Display.DEFAULT_DISPLAY -> resCtx.getString(R.string.hud_focus_top)
                            else -> resCtx.getString(R.string.hud_focus_unavailable)
                        }
                        shortcutHud.showMessage(overlayContext, useAccessibilityType, label, accentArgb)
                    }
                }
            }
            GlobalShortcutAction.ANDROID_RECENTS -> {
                soundEngine.play(UiSoundEvent.SELECT)
                performOpenAndroidRecents()
            }
            GlobalShortcutAction.MUSIC_PLAY_PAUSE -> {
                soundEngine.play(UiSoundEvent.SELECT)
                if (config.showMusicTab) {
            musicController.onOverlayOpened()
        }
                musicController.togglePlayPause()
                shortcutHud.showMessage(overlayContext, useAccessibilityType, resCtx.getString(R.string.hud_music_toggle), accentArgb)
            }
            GlobalShortcutAction.HOME_TOP -> {
                soundEngine.play(UiSoundEvent.SELECT)
                AppCloser.goToHomeLauncher(appContext)
                shortcutHud.showMessage(overlayContext, useAccessibilityType, resCtx.getString(R.string.hud_home_top), accentArgb)
            }
            GlobalShortcutAction.HOME_BOTTOM -> {
                if (secondaryId != null) {
                    soundEngine.play(UiSoundEvent.SELECT)
                    AppCloser.goToHomeOnDisplay(appContext, secondaryId)
                    shortcutHud.showMessage(overlayContext, useAccessibilityType, resCtx.getString(R.string.hud_home_bottom), accentArgb)
                }
            }
            GlobalShortcutAction.HOME_BOTH -> {
                soundEngine.play(UiSoundEvent.SELECT)
                AppCloser.goToHomeBothScreens(appContext, secondaryId)
                shortcutHud.showMessage(overlayContext, useAccessibilityType, resCtx.getString(R.string.hud_home_both), accentArgb)
            }
            GlobalShortcutAction.QUIT_TOP -> {
                executeDirectQuit(ExitTargetScope.TOP_SCREEN, secondaryId, overlayContext, useAccessibilityType, accentArgb)
            }
            GlobalShortcutAction.QUIT_BOTTOM -> {
                executeDirectQuit(ExitTargetScope.BOTTOM_SCREEN, secondaryId, overlayContext, useAccessibilityType, accentArgb)
            }
            GlobalShortcutAction.QUIT_BOTH -> {
                executeDirectQuit(ExitTargetScope.BOTH_SCREENS, secondaryId, overlayContext, useAccessibilityType, accentArgb)
            }
        }
    }

    private fun executeDirectQuit(
        scope: ExitTargetScope,
        secondaryId: Int?,
        overlayContext: Context,
        useAccessibilityType: Boolean,
        accentArgb: Int
    ) {
        val resCtx = AegisLocaleManager.localizedResourcesContext(appContext)
        soundEngine.play(UiSoundEvent.CONFIRM_DANGER)
        val label = when (scope) {
            ExitTargetScope.TOP_SCREEN -> resCtx.getString(R.string.hud_quit_top)
            ExitTargetScope.BOTTOM_SCREEN -> resCtx.getString(R.string.hud_quit_bottom)
            ExitTargetScope.BOTH_SCREENS -> resCtx.getString(R.string.hud_quit_both)
        }
        shortcutHud.showMessage(overlayContext, useAccessibilityType, label, accentArgb)
        mediaExecutor.execute {
            val tasks = recentRepo.loadRunningTasks()
            val topTask = tasks.firstOrNull {
                it.displayId == Display.DEFAULT_DISPLAY && it.isVisible && !it.isProtected
            }
            val bottomTask = resolveBottomActiveTask(tasks, secondaryId)
            val fallbackTopPkg = if (topTask == null) {
                val launcherPkg = ForegroundAppTracker.resolveHomeLauncherPackage(appContext)
                val activeInfo = ForegroundAppTracker.resolveActiveAppInfo(appContext)
                activeInfo.packageName.takeIf {
                    !activeInfo.isLauncher && !AppCloser.isProtectedPackage(it, launcherPkg)
                }
            } else {
                null
            }
            when (scope) {
                ExitTargetScope.TOP_SCREEN -> {
                    if (topTask != null) {
                        AppCloser.goToHomeLauncher(appContext)
                        playtimeTracker.onAppClosed(topTask.packageName)
                        val sharedPkg = bottomTask != null && bottomTask.packageName == topTask.packageName
                        if (sharedPkg) {
                            SilkPrivilegedClient.closeSingleTask(appContext, topTask.taskId, topTask.packageName, protectDisplay0 = false)
                        } else {
                            AppCloser.closeApp(appContext, topTask.packageName)
                        }
                    } else if (fallbackTopPkg != null) {
                        playtimeTracker.onAppClosed(fallbackTopPkg)
                        AppCloser.closeApp(appContext, fallbackTopPkg)
                    } else {
                        AppCloser.goToHomeLauncher(appContext)
                    }
                }
                ExitTargetScope.BOTTOM_SCREEN -> {
                    if (secondaryId != null) AppCloser.goToHomeOnDisplay(appContext, secondaryId)
                    if (bottomTask != null) {
                        playtimeTracker.onAppClosed(bottomTask.packageName)
                        SilkPrivilegedClient.closeSingleTask(appContext, bottomTask.taskId, bottomTask.packageName)
                    }
                }
                ExitTargetScope.BOTH_SCREENS -> {
                    AppCloser.goToHomeBothScreensSync(appContext, secondaryId)
                    if (topTask != null) {
                        playtimeTracker.onAppClosed(topTask.packageName)
                        SilkPrivilegedClient.closeSingleTask(appContext, topTask.taskId, topTask.packageName, protectDisplay0 = false)
                    } else if (fallbackTopPkg != null) {
                        playtimeTracker.onAppClosed(fallbackTopPkg)
                        SilkPrivilegedClient.closePackageAndRemoveTasks(appContext, fallbackTopPkg)
                    }
                    if (bottomTask != null && bottomTask.taskId != topTask?.taskId) {
                        playtimeTracker.onAppClosed(bottomTask.packageName)
                        SilkPrivilegedClient.closeSingleTask(appContext, bottomTask.taskId, bottomTask.packageName, protectDisplay0 = false)
                    }
                }
            }
        }
    }

    private fun buildLayoutParams(windowType: Int, config: OverlayConfig): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_DIM_BEHIND or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        val wantsBlur = config.blurRadiusPx > 0 && config.backdropMode != com.thor.silkoverlay.system.OverlayBackdropMode.OLED_BLACK
        if (wantsBlur) {
            flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        }

        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            title = "SilkCocoonOverlay"
            dimAmount = if (config.backdropMode == com.thor.silkoverlay.system.OverlayBackdropMode.OLED_BLACK) 0f else (config.dimPercent / 100f).coerceIn(0f, 0.75f)
            blurBehindRadius = if (wantsBlur) config.blurRadiusPx else 0
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun buildBottomLayoutParams(windowType: Int, config: OverlayConfig): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_DIM_BEHIND or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        val wantsBlur = config.blurRadiusPx > 0 && config.backdropMode != com.thor.silkoverlay.system.OverlayBackdropMode.OLED_BLACK
        if (wantsBlur) {
            flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        }

        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            title = "SilkCocoonOverlayBottom"
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            dimAmount = if (config.backdropMode == com.thor.silkoverlay.system.OverlayBackdropMode.OLED_BLACK) 0f else (config.dimPercent / 100f).coerceIn(0f, 0.75f)
            blurBehindRadius = if (wantsBlur) config.blurRadiusPx else 0
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun applyImmersiveMode(view: View) {
        try {
            val controller = view.windowInsetsController ?: return
            controller.systemBarsBehavior =
                WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(
                WindowInsets.Type.statusBars() or
                    WindowInsets.Type.navigationBars() or
                    WindowInsets.Type.systemBars()
            )
        } catch (_: Throwable) {
        }
    }

    private fun mapKeyToPairButton(keyCode: Int): ShoulderButton? = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_L1 -> ShoulderButton.L1
        KeyEvent.KEYCODE_BUTTON_R1 -> ShoulderButton.R1
        KeyEvent.KEYCODE_BUTTON_L2 -> ShoulderButton.L2
        KeyEvent.KEYCODE_BUTTON_R2 -> ShoulderButton.R2
        KeyEvent.KEYCODE_BUTTON_SELECT -> ShoulderButton.SELECT
        KeyEvent.KEYCODE_BUTTON_START -> ShoulderButton.START
        else -> null
    }

    private fun handlePairButtonEvent(button: ShoulderButton, isDown: Boolean, repeatCount: Int): Boolean {
        val state = uiState.value
        val config = state.config
        val modalOpen = state.isAppPickerOpen || state.isQuickSettingsOpen || state.pendingExitConfirmation != null

        return when (button) {
            config.volumePair.leftButton,
            config.volumePair.rightButton,
            config.brightnessPair.leftButton,
            config.brightnessPair.rightButton -> {
                triggerController.onDigitalInput(button, isDown)
                true
            }
            config.tabsPair.leftButton -> {
                if (isDown && repeatCount == 0 && !modalOpen) cycleTab(-1)
                true
            }
            config.tabsPair.rightButton -> {
                if (isDown && repeatCount == 0 && !modalOpen) cycleTab(1)
                true
            }
            else -> false
        }
    }

    private fun handleAssignedPairButtonStep(button: ShoulderButton) {
        val config = uiState.value.config
        when (button) {
            config.volumePair.leftButton -> applyVolumeStep(-1)
            config.volumePair.rightButton -> applyVolumeStep(1)
            config.brightnessPair.leftButton -> applyBrightnessStep(-1)
            config.brightnessPair.rightButton -> applyBrightnessStep(1)
            else -> Unit
        }
    }

    private fun handleOverlayKeyEvent(event: KeyEvent): Boolean {
        val isDown = event.action == KeyEvent.ACTION_DOWN
        val isUp = event.action == KeyEvent.ACTION_UP
        if (!isDown && !isUp) return false

        val keyCode = event.keyCode
        val state = uiState.value
        val config = state.config
        val confirmKey = if (config.swapConfirmCancel) KeyEvent.KEYCODE_BUTTON_B else KeyEvent.KEYCODE_BUTTON_A
        val cancelKey = if (config.swapConfirmCancel) KeyEvent.KEYCODE_BUTTON_A else KeyEvent.KEYCODE_BUTTON_B

        // 1. Dynamic button pairs (L1/R1, L2/R2, Select/Start) active everywhere
        mapKeyToPairButton(keyCode)?.let { btn ->
            return handlePairButtonEvent(btn, isDown, event.repeatCount)
        }

        // 2. Exit Confirmation Modal intercepts all other keys
        if (state.pendingExitConfirmation != null) {
            if (!isDown) return true
            return handleExitConfirmationKey(keyCode, event.repeatCount, confirmKey, cancelKey)
        }

        // 2b. Global screenshot hardware keys & L3 + R3 chord (single L3/R3 fire on key-up)
        if (keyCode == KeyEvent.KEYCODE_SYSRQ || keyCode == KeyEvent.KEYCODE_CAMERA) {
            if (isDown && event.repeatCount == 0) {
                performTakeScreenshot(Display.DEFAULT_DISPLAY)
            }
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BUTTON_THUMBL || keyCode == KeyEvent.KEYCODE_BUTTON_THUMBR) {
            if (isDown) {
                if (event.repeatCount == 0) {
                    if (keyCode == KeyEvent.KEYCODE_BUTTON_THUMBL) isThumbLPressed = true
                    else isThumbRPressed = true
                    if (isThumbLPressed && isThumbRPressed && !thumbChordConsumed) {
                        thumbChordConsumed = true
                        performTakeScreenshot(Display.DEFAULT_DISPLAY)
                    }
                }
            } else {
                val chordWasConsumed = thumbChordConsumed
                if (keyCode == KeyEvent.KEYCODE_BUTTON_THUMBL) isThumbLPressed = false
                else isThumbRPressed = false
                if (!chordWasConsumed && !state.isQuickSettingsOpen && !state.isAppPickerOpen) {
                    val onShortcutTab = state.selectedTab == OverlayTab.NOW_PLAYING ||
                        state.selectedTab == OverlayTab.TASK_MANAGER
                    if (onShortcutTab) {
                        if (keyCode == KeyEvent.KEYCODE_BUTTON_THUMBL && state.hasBottomDisplay) {
                            performSwapScreens()
                        } else if (keyCode == KeyEvent.KEYCODE_BUTTON_THUMBR) {
                            performOpenAndroidRecents()
                        }
                    }
                }
                if (!isThumbLPressed && !isThumbRPressed) {
                    thumbChordConsumed = false
                }
            }
            return true
        }

        // 3. Detailed Quick Settings Modal intercepts all other keys
        if (state.isQuickSettingsOpen) {
            if (!isDown) return true
            return handleQuickSettingsKey(keyCode, confirmKey, cancelKey)
        }

        // 4. Combined Home (short Y) / Quit (hold Y 650 ms) on NOW_PLAYING
        if (state.selectedTab == OverlayTab.NOW_PLAYING && !state.isAppPickerOpen) {
            val isYShortcut = keyCode == KeyEvent.KEYCODE_BUTTON_Y
            val isOnHomeQuitTile = if (state.isDualScreenActive) {
                state.bottomHubIndex == DualScreenHubNav.IDX_HOME_QUIT && !state.isEditingBottomHubSlider
            } else {
                state.selectedAction == OverlayAction.HOME_OR_QUIT
            }
            val isConfirmOnHomeQuit = !state.isTabBarFocused &&
                isOnHomeQuitTile &&
                (keyCode == confirmKey || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)

            if (isYShortcut || isConfirmOnHomeQuit) {
                if (isDown) {
                    if (event.repeatCount == 0) {
                        if (isYShortcut) {
                            uiState.value = uiState.value.copy(
                                isTabBarFocused = false,
                                selectedAction = OverlayAction.HOME_OR_QUIT,
                                bottomHubIndex = if (state.isDualScreenActive) DualScreenHubNav.IDX_HOME_QUIT else state.bottomHubIndex,
                                isEditingBottomHubSlider = false
                            )
                        }
                        homeQuitHoldController.onPressDown()
                    }
                } else {
                    homeQuitHoldController.onPressUp()
                }
                return true
            }
        }

        if (!isDown) return false
        val isNavRepeat = event.repeatCount > 0 && keyCode in setOf(
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN
        )
        if (event.repeatCount > 0 && !isNavRepeat) return true

        // Global overlay close keys
        if (keyCode == KeyEvent.KEYCODE_HOME || keyCode == KeyEvent.KEYCODE_BUTTON_MODE) {
            hide()
            return true
        }

        // Secondary Tab fallback via keyboard TAB
        if (!state.isAppPickerOpen && keyCode == KeyEvent.KEYCODE_TAB) {
            cycleTab(1)
            return true
        }

        // App Picker modal
        if (state.isAppPickerOpen) {
            return handleAppPickerKey(keyCode, confirmKey, cancelKey)
        }

        // Tab bar focus mode
        if (state.isTabBarFocused) {
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    cycleTab(-1, keepTabBarFocus = true)
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    cycleTab(1, keepTabBarFocus = true)
                    true
                }
                KeyEvent.KEYCODE_DPAD_DOWN,
                confirmKey,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    uiState.value = uiState.value.copy(isTabBarFocused = false)
                    true
                }
                cancelKey,
                KeyEvent.KEYCODE_BACK,
                KeyEvent.KEYCODE_ESCAPE -> {
                    hide()
                    true
                }
                else -> false
            }
        }

        // When editing a slider inside the Bottom Control Hub, B/confirm exits edit mode instead of closing
        if (state.isDualScreenActive &&
            state.selectedTab == OverlayTab.NOW_PLAYING &&
            !state.isTabBarFocused &&
            !state.isAppPickerOpen &&
            state.isEditingBottomHubSlider
        ) {
            return handleDualScreenControlsKey(keyCode, confirmKey, cancelKey)
        }

        // Inside Music tab subfolders, B / Back navigates up a folder instead of closing overlay
        if (state.selectedTab == OverlayTab.MUSIC &&
            !state.isTabBarFocused &&
            !state.isAppPickerOpen &&
            (keyCode == cancelKey || keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) &&
            state.music.breadcrumbs.size > 1
        ) {
            performMusicNavigateUp()
            return true
        }

        if (keyCode == cancelKey || keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            hide()
            return true
        }

        return when (state.selectedTab) {
            OverlayTab.NOW_PLAYING -> if (state.isDualScreenActive) {
                handleDualScreenControlsKey(keyCode, confirmKey, cancelKey)
            } else {
                handleNowPlayingKey(keyCode, confirmKey)
            }
            OverlayTab.MUSIC -> handleMusicTabKey(keyCode, confirmKey)
            OverlayTab.QUICK_LAUNCH -> handleQuickLaunchKey(keyCode, confirmKey)
            OverlayTab.TASK_MANAGER -> handleTaskManagerKey(keyCode, confirmKey)
        }
    }

    private fun handleExitConfirmationKey(
        keyCode: Int,
        repeatCount: Int,
        confirmKey: Int,
        cancelKey: Int
    ): Boolean {
        val state = uiState.value
        val hasBottom = state.hasBottomDisplay
        return when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_X -> {
                if (hasBottom && repeatCount == 0) {
                    selectExitScope(state.exitTargetScope.next())
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (hasBottom && state.exitModalRow != 0) {
                    soundEngine.play(UiSoundEvent.NAVIGATE)
                    uiState.value = state.copy(exitModalRow = 0)
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (state.exitModalRow != 1) {
                    soundEngine.play(UiSoundEvent.NAVIGATE)
                    uiState.value = state.copy(exitModalRow = 1)
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (hasBottom && state.exitModalRow == 0) {
                    val scopes = ExitTargetScope.entries
                    val nextIdx = (scopes.indexOf(state.exitTargetScope) - 1).coerceAtLeast(0)
                    selectExitScope(scopes[nextIdx])
                } else {
                    if (state.confirmationFocusIndex != 0) soundEngine.play(UiSoundEvent.NAVIGATE)
                    uiState.value = state.copy(confirmationFocusIndex = 0)
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (hasBottom && state.exitModalRow == 0) {
                    val scopes = ExitTargetScope.entries
                    val nextIdx = (scopes.indexOf(state.exitTargetScope) + 1).coerceAtMost(scopes.lastIndex)
                    selectExitScope(scopes[nextIdx])
                } else {
                    if (state.confirmationFocusIndex != 1) soundEngine.play(UiSoundEvent.NAVIGATE)
                    uiState.value = state.copy(confirmationFocusIndex = 1)
                }
                true
            }
            confirmKey,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (hasBottom && state.exitModalRow == 0) {
                    soundEngine.play(UiSoundEvent.SELECT)
                    uiState.value = state.copy(exitModalRow = 1, confirmationFocusIndex = 0)
                } else if (state.confirmationFocusIndex == 0) {
                    executeConfirmedExit()
                } else {
                    cancelExitConfirmation()
                }
                true
            }
            cancelKey,
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_ESCAPE,
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_BUTTON_MODE -> {
                cancelExitConfirmation()
                true
            }
            else -> true
        }
    }

    private fun visibleQuickSettingsColumns(state: OverlayUiState): Pair<List<Int>, List<Int>> {
        val left = buildList {
            add(0)
            if (state.hasBottomDisplay) add(1)
            if (state.supports120Hz) add(2)
            add(3)
            if (state.supportsJoystickLed) add(4)
        }
        val right = buildList {
            add(5)
            if (state.hasBottomDisplay) add(6)
            add(7)
            add(8)
            add(9)
        }
        return left to right
    }

    private fun handleQuickSettingsKey(keyCode: Int, confirmKey: Int, cancelKey: Int): Boolean {
        val state = uiState.value
        val (leftCol, rightCol) = visibleQuickSettingsColumns(state)
        val rawIdx = state.quickSettingsIndex.coerceIn(0, 9)
        val inLeft = rawIdx in leftCol
        val inRight = rawIdx in rightCol
        val idx = when {
            inLeft || inRight -> rawIdx
            else -> leftCol.first()
        }
        val hw = state.detailedHardware
        val step = state.config.stepPercent
        val isSlider = idx in setOf(0, 1, 4, 5, 6, 7)

        if (state.isEditingQuickSettingSlider && isSlider) {
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    adjustQuickSettingSlider(idx, -step)
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    adjustQuickSettingSlider(idx, step)
                    true
                }
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    // Absorb vertical drift while editing a slider
                    true
                }
                confirmKey,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    soundEngine.play(UiSoundEvent.SELECT)
                    uiState.value = state.copy(isEditingQuickSettingSlider = false)
                    true
                }
                cancelKey,
                KeyEvent.KEYCODE_BACK,
                KeyEvent.KEYCODE_ESCAPE -> {
                    soundEngine.play(UiSoundEvent.BACK)
                    uiState.value = state.copy(isEditingQuickSettingSlider = false)
                    true
                }
                KeyEvent.KEYCODE_BUTTON_X -> {
                    closeQuickSettings()
                    true
                }
                KeyEvent.KEYCODE_HOME,
                KeyEvent.KEYCODE_BUTTON_MODE -> {
                    hide()
                    true
                }
                else -> true
            }
        }

        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> {
                val col = if (idx in leftCol) leftCol else rightCol
                val pos = col.indexOf(idx).coerceAtLeast(0)
                val next = col[(pos - 1).coerceAtLeast(0)]
                if (next != idx) soundEngine.play(UiSoundEvent.NAVIGATE)
                uiState.value = state.copy(quickSettingsIndex = next, isEditingQuickSettingSlider = false)
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                val col = if (idx in leftCol) leftCol else rightCol
                val pos = col.indexOf(idx).coerceAtLeast(0)
                val next = col[(pos + 1).coerceAtMost(col.lastIndex)]
                if (next != idx) soundEngine.play(UiSoundEvent.NAVIGATE)
                uiState.value = state.copy(quickSettingsIndex = next, isEditingQuickSettingSlider = false)
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (idx in rightCol) {
                    val pos = rightCol.indexOf(idx).coerceAtLeast(0)
                    val next = leftCol[pos.coerceIn(0, leftCol.lastIndex)]
                    soundEngine.play(UiSoundEvent.NAVIGATE)
                    uiState.value = state.copy(
                        quickSettingsIndex = next,
                        isEditingQuickSettingSlider = false
                    )
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (idx in leftCol) {
                    val pos = leftCol.indexOf(idx).coerceAtLeast(0)
                    val next = rightCol[pos.coerceIn(0, rightCol.lastIndex)]
                    soundEngine.play(UiSoundEvent.NAVIGATE)
                    uiState.value = state.copy(
                        quickSettingsIndex = next,
                        isEditingQuickSettingSlider = false
                    )
                }
                true
            }
            confirmKey,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (isSlider) {
                    performConfirmHaptic()
                    soundEngine.play(UiSoundEvent.SELECT)
                    uiState.value = state.copy(isEditingQuickSettingSlider = true)
                } else {
                    when (idx) {
                        2 -> setRefreshRate120Hz(!hw.is120Hz)
                        3 -> setNightLight(!hw.nightLightEnabled)
                        8 -> setHapticsEnabled(!hw.hapticsEnabled)
                        9 -> {
                            soundEngine.play(UiSoundEvent.SELECT)
                            performOpenFullAppSettings()
                        }
                    }
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_Y -> {
                when (idx) {
                    1 -> syncBrightnessToTop()
                    6 -> syncVolumeToTop()
                }
                true
            }
            cancelKey,
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_ESCAPE,
            KeyEvent.KEYCODE_BUTTON_X -> {
                closeQuickSettings()
                true
            }
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_BUTTON_MODE -> {
                hide()
                true
            }
            else -> true
        }
    }

    private fun adjustQuickSettingSlider(index: Int, delta: Int) {
        val hw = uiState.value.detailedHardware
        when (index) {
            0 -> setTopBrightnessPercent(hw.topBrightnessPercent + delta)
            1 -> setBottomBrightnessPercent(hw.bottomBrightnessPercent + delta)
            4 -> setJoystickLed(hw.joystickLedPercent + delta)
            5 -> setTopVolumePercent(hw.mediaVolumePercent + delta)
            6 -> setSecondaryVolumePercent(hw.secondaryVolumePercent + delta)
            7 -> setNotificationVolumePercent(hw.notificationVolumePercent + delta)
        }
    }

    private fun handleDualScreenControlsKey(keyCode: Int, confirmKey: Int, cancelKey: Int): Boolean {
        val state = uiState.value
        val idx = state.bottomHubIndex.coerceIn(DualScreenHubNav.IDX_RESUME, DualScreenHubNav.IDX_BRIGHTNESS_SLIDER)

        if (state.isEditingBottomHubSlider && DualScreenHubNav.isSliderIndex(idx)) {
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (idx == DualScreenHubNav.IDX_VOLUME_SLIDER) applyVolumeStep(-1)
                    else applyBrightnessStep(-1)
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (idx == DualScreenHubNav.IDX_VOLUME_SLIDER) applyVolumeStep(1)
                    else applyBrightnessStep(1)
                    true
                }
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN -> true
                confirmKey,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    soundEngine.play(UiSoundEvent.SELECT)
                    uiState.value = state.copy(isEditingBottomHubSlider = false)
                    true
                }
                cancelKey,
                KeyEvent.KEYCODE_BACK,
                KeyEvent.KEYCODE_ESCAPE -> {
                    soundEngine.play(UiSoundEvent.BACK)
                    uiState.value = state.copy(isEditingBottomHubSlider = false)
                    true
                }
                KeyEvent.KEYCODE_BUTTON_X -> {
                    openQuickSettings()
                    true
                }
                else -> true
            }
        }

        val navDelta = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -1 to 0
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1 to 0
            KeyEvent.KEYCODE_DPAD_UP -> 0 to -1
            KeyEvent.KEYCODE_DPAD_DOWN -> 0 to 1
            else -> null
        }
        if (navDelta != null) {
            val res = DualScreenHubNav.move(idx, state.bottomHubLastCol, navDelta.first, navDelta.second)
            if (res.focusTabBar) {
                soundEngine.play(UiSoundEvent.NAVIGATE)
                uiState.value = state.copy(isTabBarFocused = true, bottomHubLastCol = res.lastCol)
            } else if (res.index != idx || res.lastCol != state.bottomHubLastCol) {
                if (res.index != idx) soundEngine.play(UiSoundEvent.NAVIGATE)
                uiState.value = state.copy(
                    bottomHubIndex = res.index,
                    bottomHubLastCol = res.lastCol,
                    isEditingBottomHubSlider = false
                )
            }
            return true
        }

        return when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_X -> {
                openQuickSettings()
                true
            }
            confirmKey,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                when (idx) {
                    DualScreenHubNav.IDX_RESUME -> hide()
                    DualScreenHubNav.IDX_HOME_QUIT -> openExitConfirmation(PendingExitConfirmation.GO_HOME)
                    DualScreenHubNav.IDX_CAPTURE_TOP -> performTakeScreenshot(Display.DEFAULT_DISPLAY)
                    DualScreenHubNav.IDX_SWAP -> performSwapScreens()
                    DualScreenHubNav.IDX_RECENTS -> performOpenAndroidRecents()
                    DualScreenHubNav.IDX_SETTINGS -> openQuickSettings()
                    DualScreenHubNav.IDX_REFRESH_HZ -> setRefreshRate120Hz(!state.detailedHardware.is120Hz)
                    DualScreenHubNav.IDX_NIGHT_LIGHT -> setNightLight(!state.detailedHardware.nightLightEnabled)
                    DualScreenHubNav.IDX_CAPTURE_BOTTOM ->
                        performTakeScreenshot(state.secondaryDisplayId ?: Display.DEFAULT_DISPLAY)
                    DualScreenHubNav.IDX_VOLUME_SLIDER,
                    DualScreenHubNav.IDX_BRIGHTNESS_SLIDER -> {
                        performConfirmHaptic()
                        soundEngine.play(UiSoundEvent.SELECT)
                        uiState.value = state.copy(isEditingBottomHubSlider = true)
                    }
                }
                true
            }
            cancelKey,
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_ESCAPE -> {
                hide()
                true
            }
            else -> false
        }
    }

    private fun handleMusicTabKey(keyCode: Int, confirmKey: Int): Boolean {
        val state = uiState.value
        val music = state.music
        val gridCols = if (state.isDualScreenActive) 2 else 3

        if (state.musicSection == MusicTabNav.SECTION_SEEK &&
            (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
        ) {
            val deltaMs = if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -10_000L else 10_000L
            musicController.seekBy(deltaMs)
            soundEngine.play(if (deltaMs < 0L) UiSoundEvent.SLIDER_DOWN else UiSoundEvent.SLIDER_UP)
            return true
        }

        val navDelta = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -1 to 0
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1 to 0
            KeyEvent.KEYCODE_DPAD_UP -> 0 to -1
            KeyEvent.KEYCODE_DPAD_DOWN -> 0 to 1
            else -> null
        }
        if (navDelta != null) {
            val res = MusicTabNav.move(
                section = state.musicSection,
                transportIdx = state.musicTransportIndex,
                browseIdx = state.musicBrowseIndex,
                lastTransportIdx = state.musicLastTransportIndex,
                browseCount = music.browseItems.size,
                gridCols = gridCols,
                hasSeekBar = music.hasActiveTrack,
                dx = navDelta.first,
                dy = navDelta.second
            )
            if (res.focusTabBar) {
                soundEngine.play(UiSoundEvent.NAVIGATE)
                uiState.value = state.copy(isTabBarFocused = true)
            } else if (res.section != state.musicSection ||
                res.transportIndex != state.musicTransportIndex ||
                res.browseIndex != state.musicBrowseIndex
            ) {
                soundEngine.play(UiSoundEvent.NAVIGATE)
                uiState.value = state.copy(
                    musicSection = res.section,
                    musicTransportIndex = res.transportIndex,
                    musicBrowseIndex = res.browseIndex,
                    musicLastTransportIndex = res.lastTransportIndex
                )
            }
            return true
        }

        return when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_X -> {
                performMusicTogglePlayPause()
                true
            }
            KeyEvent.KEYCODE_BUTTON_Y -> {
                val focusedItem = if (state.musicSection == MusicTabNav.SECTION_LIBRARY) {
                    music.browseItems.getOrNull(state.musicBrowseIndex)
                } else null
                if (focusedItem != null && focusedItem.isBrowsable && focusedItem.isPlayable) {
                    performMusicPlayBrowseItem(focusedItem)
                } else {
                    performOpenSquareApp()
                }
                true
            }
            confirmKey,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                when (state.musicSection) {
                    MusicTabNav.SECTION_TRANSPORT -> when (state.musicTransportIndex) {
                        MusicTabNav.TRANSPORT_SHUFFLE -> performMusicToggleShuffle()
                        MusicTabNav.TRANSPORT_PREV -> performMusicPrevious()
                        MusicTabNav.TRANSPORT_PLAY_PAUSE -> performMusicTogglePlayPause()
                        MusicTabNav.TRANSPORT_NEXT -> performMusicNext()
                        MusicTabNav.TRANSPORT_REPEAT -> performMusicCycleRepeat()
                        MusicTabNav.TRANSPORT_OPEN_SQUARE -> performOpenSquareApp()
                    }
                    MusicTabNav.SECTION_SEEK -> performMusicTogglePlayPause()
                    MusicTabNav.SECTION_LIBRARY -> {
                        val item = music.browseItems.getOrNull(state.musicBrowseIndex)
                        if (item != null) {
                            if (item.isBrowsable) performMusicBrowseInto(item)
                            else performMusicPlayBrowseItem(item)
                        }
                    }
                }
                true
            }
            else -> false
        }
    }

    private fun handleNowPlayingKey(keyCode: Int, confirmKey: Int): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                moveNowPlayingFocus(-1)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                moveNowPlayingFocus(1)
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                soundEngine.play(UiSoundEvent.NAVIGATE)
                uiState.value = uiState.value.copy(isTabBarFocused = true)
                true
            }
            KeyEvent.KEYCODE_BUTTON_X -> {
                openQuickSettings()
                true
            }
            confirmKey,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                activateSelectedAction()
                true
            }
            else -> false
        }
    }

    private fun handleQuickLaunchKey(keyCode: Int, confirmKey: Int): Boolean {
        val state = uiState.value
        val row = state.quickLaunchRow
        val col = state.quickLaunchCol
        val recentCount = state.recentGames.size
        val appTileCount = state.pinnedApps.size + 1

        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (row == 1) {
                    soundEngine.play(UiSoundEvent.NAVIGATE)
                    if (recentCount > 0) {
                        val nextCol = col.coerceIn(0, recentCount - 1)
                        uiState.value = state.copy(
                            quickLaunchRow = 0,
                            quickLaunchCol = nextCol
                        )
                        if (state.isDualScreenActive) loadRecentGamePreviewAsync(state.recentGames[nextCol])
                    } else {
                        uiState.value = state.copy(isTabBarFocused = true)
                    }
                } else {
                    soundEngine.play(UiSoundEvent.NAVIGATE)
                    uiState.value = state.copy(isTabBarFocused = true)
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (row == 0) {
                    soundEngine.play(UiSoundEvent.NAVIGATE)
                    uiState.value = state.copy(
                        quickLaunchRow = 1,
                        quickLaunchCol = col.coerceIn(0, (appTileCount - 1).coerceAtLeast(0))
                    )
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (col > 0) {
                    soundEngine.play(UiSoundEvent.NAVIGATE)
                    val nextCol = col - 1
                    uiState.value = state.copy(quickLaunchCol = nextCol)
                    if (state.isDualScreenActive && row == 0 && nextCol < recentCount) {
                        loadRecentGamePreviewAsync(state.recentGames[nextCol])
                    }
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val maxIdx = if (row == 0) (recentCount - 1).coerceAtLeast(0) else appTileCount - 1
                if (col < maxIdx) {
                    soundEngine.play(UiSoundEvent.NAVIGATE)
                    val nextCol = col + 1
                    uiState.value = state.copy(quickLaunchCol = nextCol)
                    if (state.isDualScreenActive && row == 0 && nextCol < recentCount) {
                        loadRecentGamePreviewAsync(state.recentGames[nextCol])
                    }
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_X -> {
                openAppPicker()
                true
            }
            KeyEvent.KEYCODE_BUTTON_Y -> {
                val targetDisplay = state.secondaryDisplayId ?: Display.DEFAULT_DISPLAY
                if (row == 0 && recentCount > 0) {
                    performLaunchRecentGame(state.recentGames[col.coerceIn(0, recentCount - 1)], targetDisplay)
                } else if (row == 1 && col < state.pinnedApps.size) {
                    performLaunchApp(state.pinnedApps[col].packageName, targetDisplay)
                }
                true
            }
            confirmKey,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (row == 0 && recentCount > 0) {
                    performLaunchRecentGame(state.recentGames[col.coerceIn(0, recentCount - 1)], Display.DEFAULT_DISPLAY)
                } else if (row == 1) {
                    if (col < state.pinnedApps.size) {
                        performLaunchApp(state.pinnedApps[col].packageName, Display.DEFAULT_DISPLAY)
                    } else {
                        openAppPicker()
                    }
                }
                true
            }
            else -> false
        }
    }

    private fun handleAppPickerKey(keyCode: Int, confirmKey: Int, cancelKey: Int): Boolean {
        val state = uiState.value
        val count = state.allApps.size
        if (count == 0) {
            if (keyCode == cancelKey || keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
                closeAppPicker()
                return true
            }
            return false
        }
        val idx = state.appPickerIndex.coerceIn(0, count - 1)
        val cols = if (state.isDualScreenActive) 3 else 4
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                val next = (idx - 1).coerceAtLeast(0)
                if (next != idx) soundEngine.play(UiSoundEvent.NAVIGATE)
                uiState.value = state.copy(appPickerIndex = next)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val next = (idx + 1).coerceAtMost(count - 1)
                if (next != idx) soundEngine.play(UiSoundEvent.NAVIGATE)
                uiState.value = state.copy(appPickerIndex = next)
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                val next = (idx - cols).coerceAtLeast(0)
                if (next != idx) soundEngine.play(UiSoundEvent.NAVIGATE)
                uiState.value = state.copy(appPickerIndex = next)
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                val next = (idx + cols).coerceAtMost(count - 1)
                if (next != idx) soundEngine.play(UiSoundEvent.NAVIGATE)
                uiState.value = state.copy(appPickerIndex = next)
                true
            }
            confirmKey,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                togglePinApp(state.allApps[idx].packageName)
                true
            }
            cancelKey,
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_ESCAPE,
            KeyEvent.KEYCODE_BUTTON_X -> {
                closeAppPicker()
                true
            }
            else -> false
        }
    }

    private fun handleTaskManagerKey(keyCode: Int, confirmKey: Int): Boolean {
        val state = uiState.value
        val taskCount = state.runningTasks.size
        val toolbarCount = if (state.hasBottomDisplay) 3 else 2

        if (state.taskManagerInToolbar) {
            val col = state.taskManagerIndex.coerceIn(0, toolbarCount - 1)
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    soundEngine.play(UiSoundEvent.NAVIGATE)
                    uiState.value = state.copy(isTabBarFocused = true)
                    true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (taskCount > 0) {
                        soundEngine.play(UiSoundEvent.NAVIGATE)
                        uiState.value = state.copy(taskManagerInToolbar = false, taskManagerIndex = 0)
                    }
                    true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    val next = (col - 1).coerceAtLeast(0)
                    if (next != col) soundEngine.play(UiSoundEvent.NAVIGATE)
                    uiState.value = state.copy(taskManagerIndex = next)
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val next = (col + 1).coerceAtMost(toolbarCount - 1)
                    if (next != col) soundEngine.play(UiSoundEvent.NAVIGATE)
                    uiState.value = state.copy(taskManagerIndex = next)
                    true
                }
                confirmKey,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    val recentsCol = if (state.hasBottomDisplay) 1 else 0
                    when {
                        state.hasBottomDisplay && col == 0 -> performSwapScreens()
                        col == recentsCol -> performOpenAndroidRecents()
                        else -> performCloseAllTasks()
                    }
                    true
                }
                else -> false
            }
        }

        if (taskCount == 0) {
            return if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                uiState.value = state.copy(taskManagerInToolbar = true, taskManagerIndex = 0)
                true
            } else {
                false
            }
        }

        val idx = state.taskManagerIndex.coerceIn(0, taskCount - 1)
        val cols = 2
        val currentTask = state.runningTasks[idx]
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                val next = (idx - 1).coerceAtLeast(0)
                if (next != idx) soundEngine.play(UiSoundEvent.NAVIGATE)
                uiState.value = state.copy(taskManagerIndex = next)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val next = (idx + 1).coerceAtMost(taskCount - 1)
                if (next != idx) soundEngine.play(UiSoundEvent.NAVIGATE)
                uiState.value = state.copy(taskManagerIndex = next)
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                soundEngine.play(UiSoundEvent.NAVIGATE)
                if (idx < cols) {
                    uiState.value = state.copy(taskManagerInToolbar = true, taskManagerIndex = 0)
                } else {
                    uiState.value = state.copy(taskManagerIndex = (idx - cols).coerceAtLeast(0))
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                val next = (idx + cols).coerceAtMost(taskCount - 1)
                if (next != idx) soundEngine.play(UiSoundEvent.NAVIGATE)
                uiState.value = state.copy(taskManagerIndex = next)
                true
            }
            confirmKey,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                performFocusTask(currentTask)
                true
            }
            KeyEvent.KEYCODE_BUTTON_Y -> {
                if (state.hasBottomDisplay) performMoveTaskOtherDisplay(currentTask)
                true
            }
            KeyEvent.KEYCODE_BUTTON_X -> {
                performCloseTask(currentTask)
                true
            }
            else -> false
        }
    }

    private fun handleOverlayMotionEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_MOVE) return false

        val leftTrigger = maxOf(
            event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_BRAKE)
        )
        val rightTrigger = maxOf(
            event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_GAS)
        )
        val config = uiState.value.config
        if (config.tabsPair == com.thor.silkoverlay.system.ControlButtonPair.L2_R2) {
            // If user assigned L2/R2 to tabs, handle rising edge cleanly without repeating
            val wasL2 = triggerController.isPressed(ShoulderButton.L2)
            val wasR2 = triggerController.isPressed(ShoulderButton.R2)
            val modalOpen = uiState.value.isAppPickerOpen || uiState.value.isQuickSettingsOpen || uiState.value.pendingExitConfirmation != null
            if (!wasL2 && leftTrigger >= 0.45f && !modalOpen) cycleTab(-1)
            if (!wasR2 && rightTrigger >= 0.45f && !modalOpen) cycleTab(1)
        }
        triggerController.onAnalogValue(ShoulderButton.L2, leftTrigger)
        triggerController.onAnalogValue(ShoulderButton.R2, rightTrigger)

        val stickX = event.getAxisValue(MotionEvent.AXIS_X)
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val rawX = if (abs(hatX) > abs(stickX)) hatX else stickX
        val dirX = when {
            rawX <= -0.55f -> -1
            rawX >= 0.55f -> 1
            abs(rawX) < 0.25f -> 0
            else -> lastStickNavDirX
        }

        val stickY = event.getAxisValue(MotionEvent.AXIS_Y)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val rawY = if (abs(hatY) > abs(stickY)) hatY else stickY
        val dirY = when {
            rawY <= -0.55f -> -1
            rawY >= 0.55f -> 1
            abs(rawY) < 0.25f -> 0
            else -> lastStickNavDirY
        }

        val now = SystemClock.uptimeMillis()
        if (dirX != 0 && (dirX != lastStickNavDirX || now - lastStickNavTimeXMs >= 260L)) {
            val code = if (dirX < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
            handleOverlayKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            lastStickNavTimeXMs = now
        }
        lastStickNavDirX = dirX

        if (dirY != 0 && (dirY != lastStickNavDirY || now - lastStickNavTimeYMs >= 260L)) {
            val code = if (dirY < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN
            handleOverlayKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            lastStickNavTimeYMs = now
        }
        lastStickNavDirY = dirY
        return true
    }

    private fun cycleTab(delta: Int, keepTabBarFocus: Boolean = false) {
        val tabs = uiState.value.config.enabledOverlayTabs()
        if (tabs.size <= 1) return
        val cur = tabs.indexOf(uiState.value.selectedTab).coerceAtLeast(0)
        val next = (cur + delta + tabs.size) % tabs.size
        selectTab(tabs[next], fromTouch = false, keepTabBarFocus = keepTabBarFocus)
    }

    private fun selectTab(tab: OverlayTab, fromTouch: Boolean, keepTabBarFocus: Boolean = false) {
        if (tab !in uiState.value.config.enabledOverlayTabs()) return
        homeQuitHoldController.reset()
        val prev = uiState.value
        if (prev.selectedTab != tab) {
            soundEngine.play(UiSoundEvent.TAB_CHANGE)
        }
        val nextRow = if (tab == OverlayTab.QUICK_LAUNCH && prev.recentGames.isEmpty()) 1 else 0
        uiState.value = prev.copy(
            selectedTab = tab,
            isTabBarFocused = if (fromTouch) false else keepTabBarFocus,
            isAppPickerOpen = false,
            isQuickSettingsOpen = false,
            isEditingQuickSettingSlider = false,
            isEditingBottomHubSlider = false,
            pendingExitConfirmation = null,
            quickLaunchRow = if (tab == OverlayTab.QUICK_LAUNCH) nextRow else prev.quickLaunchRow,
            quickLaunchCol = if (tab == OverlayTab.QUICK_LAUNCH) 0 else prev.quickLaunchCol,
            taskManagerInToolbar = if (tab == OverlayTab.TASK_MANAGER) prev.runningTasks.isEmpty() else prev.taskManagerInToolbar,
            taskManagerIndex = if (tab == OverlayTab.TASK_MANAGER) 0 else prev.taskManagerIndex,
            musicSection = if (tab == OverlayTab.MUSIC) MusicTabNav.SECTION_TRANSPORT else prev.musicSection,
            musicTransportIndex = if (tab == OverlayTab.MUSIC) MusicTabNav.TRANSPORT_PLAY_PAUSE else prev.musicTransportIndex,
            musicLastTransportIndex = if (tab == OverlayTab.MUSIC) MusicTabNav.TRANSPORT_PLAY_PAUSE else prev.musicLastTransportIndex,
            musicBrowseIndex = if (tab == OverlayTab.MUSIC) 0 else prev.musicBrowseIndex
        )

        if (tab == OverlayTab.TASK_MANAGER) {
            refreshTasksAndRamAsync()
        } else if (tab == OverlayTab.QUICK_LAUNCH) {
            if (prev.isDualScreenActive && prev.recentGames.isNotEmpty()) {
                loadRecentGamePreviewAsync(prev.recentGames.first())
            }
            refreshQuickLaunchAsync()
        } else if (tab == OverlayTab.MUSIC) {
            if (prev.music.browseItems.isEmpty()) {
                musicController.refreshLibrary()
            }
        }
    }

    private fun loadRecentGamePreviewAsync(item: RecentGameUiItem) {
        val cached = synchronized(previewMediaCache) { previewMediaCache[item.gameKey] }
        if (cached != null) {
            uiState.value = uiState.value.copy(
                previewGameKey = item.gameKey,
                previewHeroBitmap = cached.first,
                previewLogoBitmap = cached.second,
                previewIconBitmap = cached.third
            )
            return
        }
        val key = item.gameKey
        val media = item.media
        uiState.value = uiState.value.copy(
            previewGameKey = key,
            previewHeroBitmap = uiState.value.recentGameBitmaps[key],
            previewLogoBitmap = null,
            previewIconBitmap = null
        )
        mediaExecutor.execute {
            val hero = CocoonBitmapLoader.loadImageBitmap(media.heroFile, maxWidth = 960, maxHeight = 540)
            val logo = CocoonBitmapLoader.loadImageBitmap(media.logoFile, maxWidth = 520, maxHeight = 220)
            val icon = CocoonBitmapLoader.loadImageBitmap(media.iconFile, maxWidth = 192, maxHeight = 192)
            synchronized(previewMediaCache) {
                if (previewMediaCache.size >= 10) {
                    val oldestKey = previewMediaCache.keys.firstOrNull()
                    if (oldestKey != null) previewMediaCache.remove(oldestKey)
                }
                previewMediaCache[key] = Triple(hero, logo, icon)
            }
            mainHandler.post {
                if (isShowing && uiState.value.previewGameKey == key) {
                    uiState.value = uiState.value.copy(
                        previewHeroBitmap = hero,
                        previewLogoBitmap = logo,
                        previewIconBitmap = icon
                    )
                }
            }
        }
    }

    private fun flashShoulderHud(kind: ShoulderHudKind) {
        if (uiState.value.selectedTab == OverlayTab.NOW_PLAYING || uiState.value.isQuickSettingsOpen) return
        mainHandler.removeCallbacks(shoulderHudHideRunnable)
        uiState.value = uiState.value.copy(activeShoulderHudKind = kind)
        mainHandler.postDelayed(shoulderHudHideRunnable, 900L)
    }

    private fun applyVolumeStep(direction: Int) {
        val avg = volumeController.stepGlobalVolume(direction, uiState.value.config.stepPercent)
        val top = volumeController.getCachedTopPercent()
        val bottom = volumeController.getCachedSecondaryPercent()
        uiState.value = uiState.value.copy(
            volumePercent = avg,
            detailedHardware = uiState.value.detailedHardware.copy(
                mediaVolumePercent = top,
                secondaryVolumePercent = bottom
            )
        )
        soundEngine.play(if (direction >= 0) UiSoundEvent.SLIDER_UP else UiSoundEvent.SLIDER_DOWN)
        flashShoulderHud(ShoulderHudKind.VOLUME)
    }

    private fun setVolumePercent(percent: Int) {
        val prev = uiState.value.volumePercent
        val next = volumeController.setGlobalVolumePercent(percent)
        uiState.value = uiState.value.copy(
            volumePercent = next,
            detailedHardware = uiState.value.detailedHardware.copy(
                mediaVolumePercent = next,
                secondaryVolumePercent = next
            )
        )
        if (next != prev) {
            soundEngine.play(if (next > prev) UiSoundEvent.SLIDER_UP else UiSoundEvent.SLIDER_DOWN)
        }
        flashShoulderHud(ShoulderHudKind.VOLUME)
    }

    private fun setTopVolumePercent(percent: Int) {
        val prev = uiState.value.detailedHardware.mediaVolumePercent
        val next = volumeController.setTopVolumePercent(percent)
        val bottom = uiState.value.detailedHardware.secondaryVolumePercent
        val avg = if (uiState.value.hasBottomDisplay) {
            ((next + bottom) / 2f).roundToInt().coerceIn(0, 100)
        } else {
            next
        }
        uiState.value = uiState.value.copy(
            volumePercent = avg,
            detailedHardware = uiState.value.detailedHardware.copy(mediaVolumePercent = next)
        )
        if (next != prev) {
            soundEngine.play(if (next > prev) UiSoundEvent.SLIDER_UP else UiSoundEvent.SLIDER_DOWN)
        }
    }

    private fun applyBrightnessStep(direction: Int) {
        val avg = brightnessController.stepBothScreens(direction, uiState.value.config.stepPercent)
        val top = brightnessController.getCachedTopPercent()
        val bottom = brightnessController.getCachedBottomPercent()
        uiState.value = uiState.value.copy(
            brightnessPercent = avg,
            detailedHardware = uiState.value.detailedHardware.copy(
                topBrightnessPercent = top,
                bottomBrightnessPercent = bottom
            )
        )
        soundEngine.play(if (direction >= 0) UiSoundEvent.SLIDER_UP else UiSoundEvent.SLIDER_DOWN)
        flashShoulderHud(ShoulderHudKind.BRIGHTNESS)
    }

    private fun setBothBrightnessPercent(percent: Int) {
        val prev = uiState.value.brightnessPercent
        val next = brightnessController.setBothScreensPercent(percent)
        uiState.value = uiState.value.copy(
            brightnessPercent = next,
            detailedHardware = uiState.value.detailedHardware.copy(
                topBrightnessPercent = next,
                bottomBrightnessPercent = next
            )
        )
        if (next != prev) {
            soundEngine.play(if (next > prev) UiSoundEvent.SLIDER_UP else UiSoundEvent.SLIDER_DOWN)
        }
        flashShoulderHud(ShoulderHudKind.BRIGHTNESS)
    }

    private fun setTopBrightnessPercent(percent: Int) {
        val prev = uiState.value.detailedHardware.topBrightnessPercent
        val next = brightnessController.setTopScreenPercent(percent)
        val bottom = uiState.value.detailedHardware.bottomBrightnessPercent
        val avg = ((next + bottom) / 2f).roundToInt().coerceIn(0, 100)
        uiState.value = uiState.value.copy(
            brightnessPercent = avg,
            detailedHardware = uiState.value.detailedHardware.copy(topBrightnessPercent = next)
        )
        if (next != prev) {
            soundEngine.play(if (next > prev) UiSoundEvent.SLIDER_UP else UiSoundEvent.SLIDER_DOWN)
        }
    }

    private fun setBottomBrightnessPercent(percent: Int) {
        val prev = uiState.value.detailedHardware.bottomBrightnessPercent
        val next = brightnessController.setBottomScreenPercent(percent)
        val top = uiState.value.detailedHardware.topBrightnessPercent
        val avg = ((top + next) / 2f).roundToInt().coerceIn(0, 100)
        uiState.value = uiState.value.copy(
            brightnessPercent = avg,
            detailedHardware = uiState.value.detailedHardware.copy(bottomBrightnessPercent = next)
        )
        if (next != prev) {
            soundEngine.play(if (next > prev) UiSoundEvent.SLIDER_UP else UiSoundEvent.SLIDER_DOWN)
        }
    }

    private fun syncBrightnessToTop() {
        val top = uiState.value.detailedHardware.topBrightnessPercent
        soundEngine.play(UiSoundEvent.POP)
        setBothBrightnessPercent(top)
    }

    private fun syncVolumeToTop() {
        val top = uiState.value.detailedHardware.mediaVolumePercent
        soundEngine.play(UiSoundEvent.POP)
        volumeController.setGlobalVolumePercent(top)
        uiState.value = uiState.value.copy(
            volumePercent = top,
            detailedHardware = uiState.value.detailedHardware.copy(
                mediaVolumePercent = top,
                secondaryVolumePercent = top
            )
        )
    }

    private fun setRefreshRate120Hz(enable120: Boolean) {
        soundEngine.play(if (enable120) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
        hardwareController.setRefreshRate120Hz(enable120)
        uiState.value = uiState.value.copy(
            detailedHardware = uiState.value.detailedHardware.copy(is120Hz = enable120)
        )
    }

    private fun setNightLight(enabled: Boolean) {
        soundEngine.play(if (enabled) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
        hardwareController.setNightLight(enabled)
        uiState.value = uiState.value.copy(
            detailedHardware = uiState.value.detailedHardware.copy(nightLightEnabled = enabled)
        )
    }

    private fun setJoystickLed(percent: Int) {
        val prev = uiState.value.detailedHardware.joystickLedPercent
        val clamped = percent.coerceIn(0, 100)
        hardwareController.setJoystickLedPercent(clamped)
        uiState.value = uiState.value.copy(
            detailedHardware = uiState.value.detailedHardware.copy(joystickLedPercent = clamped)
        )
        if (clamped != prev) {
            soundEngine.play(if (clamped > prev) UiSoundEvent.SLIDER_UP else UiSoundEvent.SLIDER_DOWN)
        }
    }

    private fun setSecondaryVolumePercent(percent: Int) {
        val prev = uiState.value.detailedHardware.secondaryVolumePercent
        val next = volumeController.setSecondaryScreenPercent(percent)
        val top = uiState.value.detailedHardware.mediaVolumePercent
        val avg = if (uiState.value.hasBottomDisplay) {
            ((top + next) / 2f).roundToInt().coerceIn(0, 100)
        } else {
            top
        }
        uiState.value = uiState.value.copy(
            volumePercent = avg,
            detailedHardware = uiState.value.detailedHardware.copy(secondaryVolumePercent = next)
        )
        if (next != prev) {
            soundEngine.play(if (next > prev) UiSoundEvent.SLIDER_UP else UiSoundEvent.SLIDER_DOWN)
        }
    }

    private fun setNotificationVolumePercent(percent: Int) {
        val prev = uiState.value.detailedHardware.notificationVolumePercent
        val next = volumeController.setNotificationPercent(percent)
        uiState.value = uiState.value.copy(
            detailedHardware = uiState.value.detailedHardware.copy(notificationVolumePercent = next)
        )
        if (next != prev) {
            soundEngine.play(if (next > prev) UiSoundEvent.SLIDER_UP else UiSoundEvent.SLIDER_DOWN)
        }
    }

    private fun setHapticsEnabled(enabled: Boolean) {
        soundEngine.play(if (enabled) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
        hardwareController.setHapticsEnabled(enabled)
        uiState.value = uiState.value.copy(
            detailedHardware = uiState.value.detailedHardware.copy(hapticsEnabled = enabled)
        )
    }

    private fun openQuickSettings() {
        soundEngine.play(UiSoundEvent.OPEN_MODAL)
        val hw = hardwareController.readState(brightnessController, volumeController)
        val hasSecondary = uiState.value.hasBottomDisplay
        val avgBright = if (hasSecondary) {
            ((hw.topBrightnessPercent + hw.bottomBrightnessPercent) / 2f).roundToInt().coerceIn(0, 100)
        } else {
            hw.topBrightnessPercent
        }
        val avgVol = if (hasSecondary) {
            ((hw.mediaVolumePercent + hw.secondaryVolumePercent) / 2f).roundToInt().coerceIn(0, 100)
        } else {
            hw.mediaVolumePercent
        }
        uiState.value = uiState.value.copy(
            isQuickSettingsOpen = true,
            quickSettingsIndex = 0,
            isEditingQuickSettingSlider = false,
            detailedHardware = hw,
            volumePercent = avgVol,
            brightnessPercent = avgBright,
            activeShoulderHudKind = null
        )
    }

    private fun closeQuickSettings() {
        soundEngine.play(UiSoundEvent.CLOSE_MODAL)
        uiState.value = uiState.value.copy(
            isQuickSettingsOpen = false,
            isEditingQuickSettingSlider = false
        )
    }

    private fun resolveBottomActiveTask(
        tasks: List<RunningTaskUiItem>,
        secondaryId: Int?
    ): RunningTaskUiItem? {
        if (secondaryId == null) return null
        val onSecondary = tasks.filter { it.displayId == secondaryId && !it.isProtected }
        return onSecondary.firstOrNull { it.isVisible } ?: onSecondary.firstOrNull()
    }

    private fun selectExitScope(scope: ExitTargetScope) {
        if (uiState.value.exitTargetScope != scope) {
            soundEngine.play(UiSoundEvent.NAVIGATE)
            uiState.value = uiState.value.copy(exitTargetScope = scope)
        }
    }

    private fun openExitConfirmation(type: PendingExitConfirmation) {
        val cur = uiState.value
        val defaultScope = if (cur.hasBottomDisplay) {
            ExitTargetScope.defaultFor(
                topHasApp = !cur.activeApp.isLauncher,
                bottomHasApp = cur.bottomActiveTask != null
            )
        } else {
            ExitTargetScope.TOP_SCREEN
        }

        if (type == PendingExitConfirmation.GO_HOME && !cur.config.confirmOnGoHome) {
            performGoHome(defaultScope)
            return
        }
        if (type == PendingExitConfirmation.QUIT_GAME && !cur.config.confirmOnQuitGame) {
            val hasClosable = when (defaultScope) {
                ExitTargetScope.TOP_SCREEN -> !cur.activeApp.isLauncher
                ExitTargetScope.BOTTOM_SCREEN -> cur.bottomActiveTask != null
                ExitTargetScope.BOTH_SCREENS -> !cur.activeApp.isLauncher || cur.bottomActiveTask != null
            }
            if (hasClosable) {
                performQuitApp(defaultScope)
                return
            }
        }

        soundEngine.play(
            if (type == PendingExitConfirmation.QUIT_GAME) UiSoundEvent.CONFIRM_DANGER
            else UiSoundEvent.OPEN_MODAL
        )
        uiState.value = cur.copy(
            pendingExitConfirmation = type,
            exitTargetScope = defaultScope,
            exitModalRow = 1,
            confirmationFocusIndex = 0,
            isQuickSettingsOpen = false,
            isEditingQuickSettingSlider = false
        )
    }

    private fun cancelExitConfirmation() {
        soundEngine.play(UiSoundEvent.BACK)
        uiState.value = uiState.value.copy(pendingExitConfirmation = null)
    }

    private fun executeConfirmedExit() {
        val state = uiState.value
        val type = state.pendingExitConfirmation ?: return
        val scope = if (state.hasBottomDisplay) state.exitTargetScope else ExitTargetScope.TOP_SCREEN
        if (type == PendingExitConfirmation.QUIT_GAME) {
            val hasClosable = when (scope) {
                ExitTargetScope.TOP_SCREEN -> !state.activeApp.isLauncher
                ExitTargetScope.BOTTOM_SCREEN -> state.bottomActiveTask != null
                ExitTargetScope.BOTH_SCREENS -> !state.activeApp.isLauncher || state.bottomActiveTask != null
            }
            if (!hasClosable) return
        }
        uiState.value = state.copy(pendingExitConfirmation = null)
        when (type) {
            PendingExitConfirmation.GO_HOME -> performGoHome(scope)
            PendingExitConfirmation.QUIT_GAME -> performQuitApp(scope)
        }
    }

    private fun availableActions(): List<OverlayAction> {
        val hasSwap = uiState.value.hasBottomDisplay
        return buildList {
            add(OverlayAction.RESUME)
            add(OverlayAction.HOME_OR_QUIT)
            add(OverlayAction.SCREENSHOT)
            if (hasSwap) add(OverlayAction.SWAP_SCREENS)
            add(OverlayAction.ANDROID_RECENTS)
            add(OverlayAction.QUICK_SETTINGS)
        }
    }

    private fun moveNowPlayingFocus(delta: Int) {
        val actions = availableActions()
        val currentIdx = actions.indexOf(uiState.value.selectedAction).coerceAtLeast(0)
        val nextIdx = (currentIdx + delta).coerceIn(0, actions.lastIndex)
        if (nextIdx != currentIdx) soundEngine.play(UiSoundEvent.NAVIGATE)
        uiState.value = uiState.value.copy(selectedAction = actions[nextIdx])
    }

    private fun activateSelectedAction() {
        when (uiState.value.selectedAction) {
            OverlayAction.RESUME -> hide()
            OverlayAction.HOME_OR_QUIT -> openExitConfirmation(PendingExitConfirmation.GO_HOME)
            OverlayAction.SCREENSHOT -> performTakeScreenshot(Display.DEFAULT_DISPLAY)
            OverlayAction.SWAP_SCREENS -> performSwapScreens()
            OverlayAction.ANDROID_RECENTS -> performOpenAndroidRecents()
            OverlayAction.QUICK_SETTINGS -> openQuickSettings()
        }
    }

    private fun resetThumbChordState() {
        isThumbLPressed = false
        isThumbRPressed = false
        thumbChordConsumed = false
    }

    private fun performTakeScreenshot(displayId: Int = Display.DEFAULT_DISPLAY) {
        performConfirmHaptic()
        soundEngine.play(UiSoundEvent.POP)
        forceRemoveImmediate()
        ScreenshotController.scheduleCaptureAfterDismiss(
            appContext = appContext,
            handler = mainHandler,
            displayId = displayId,
            delayMs = 160L
        )
    }

    private fun performQuitApp(scope: ExitTargetScope = ExitTargetScope.TOP_SCREEN) {
        val state = uiState.value
        val topPkg = state.activeApp.packageName.takeIf { !state.activeApp.isLauncher }
        val topTask = state.runningTasks.firstOrNull {
            it.displayId == Display.DEFAULT_DISPLAY && it.isVisible && !it.isProtected
        } ?: state.runningTasks.firstOrNull {
            topPkg != null && it.packageName == topPkg && it.displayId == Display.DEFAULT_DISPLAY && !it.isProtected
        }
        val bottomTask = state.bottomActiveTask
        val secondaryId = state.secondaryDisplayId

        soundEngine.play(UiSoundEvent.CONFIRM_DANGER)
        forceRemoveImmediate()

        when (scope) {
            ExitTargetScope.TOP_SCREEN -> {
                if (topPkg != null) playtimeTracker.onAppClosed(topPkg)
                val otherUsesSamePkg = bottomTask != null && topPkg != null && bottomTask.packageName == topPkg
                if (otherUsesSamePkg && topTask != null) {
                    AppCloser.goToHomeLauncher(appContext)
                    mediaExecutor.execute {
                        SilkPrivilegedClient.closeSingleTask(appContext, topTask.taskId, topTask.packageName)
                    }
                } else if (topPkg != null) {
                    AppCloser.closeApp(appContext, topPkg)
                }
            }
            ExitTargetScope.BOTTOM_SCREEN -> {
                if (secondaryId != null) {
                    AppCloser.goToHomeOnDisplay(appContext, secondaryId)
                }
                if (bottomTask != null) {
                    playtimeTracker.onAppClosed(bottomTask.packageName)
                    mediaExecutor.execute {
                        SilkPrivilegedClient.closeSingleTask(appContext, bottomTask.taskId, bottomTask.packageName)
                    }
                }
            }
            ExitTargetScope.BOTH_SCREENS -> {
                if (topPkg != null) playtimeTracker.onAppClosed(topPkg)
                if (bottomTask != null) playtimeTracker.onAppClosed(bottomTask.packageName)
                mediaExecutor.execute {
                    AppCloser.goToHomeBothScreensSync(appContext, secondaryId)
                    if (topTask != null) {
                        SilkPrivilegedClient.closeSingleTask(appContext, topTask.taskId, topTask.packageName, protectDisplay0 = false)
                    } else if (topPkg != null) {
                        SilkPrivilegedClient.closePackageAndRemoveTasks(appContext, topPkg)
                    }
                    if (bottomTask != null && bottomTask.taskId != topTask?.taskId) {
                        SilkPrivilegedClient.closeSingleTask(appContext, bottomTask.taskId, bottomTask.packageName, protectDisplay0 = false)
                    }
                }
            }
        }
    }

    private fun performSwapScreens() {
        val secondaryId = uiState.value.secondaryDisplayId ?: return
        val launcherPkg = ForegroundAppTracker.resolveHomeLauncherPackage(appContext).orEmpty()
        performConfirmHaptic()
        soundEngine.play(UiSoundEvent.SWAP_SCREENS)
        forceRemoveImmediate()
        mediaExecutor.execute {
            SilkPrivilegedClient.swapDisplays(
                appContext,
                Display.DEFAULT_DISPLAY,
                secondaryId,
                launcherPkg
            )
        }
    }

    private fun performOpenAndroidRecents() {
        performConfirmHaptic()
        soundEngine.play(UiSoundEvent.SELECT)
        forceRemoveImmediate()
        mainHandler.postDelayed({
            val app = appContext as? SilkOverlayApp
            val opened = app?.homeCoordinator?.openAndroidRecents() == true
            if (!opened) {
                mediaExecutor.execute {
                    SilkPrivilegedClient.openSystemRecents(appContext)
                }
            }
        }, 55L)
    }

    private fun performGoHome(scope: ExitTargetScope = ExitTargetScope.TOP_SCREEN) {
        val secondaryId = uiState.value.secondaryDisplayId
        soundEngine.play(UiSoundEvent.SELECT)
        forceRemoveImmediate()
        when (scope) {
            ExitTargetScope.TOP_SCREEN -> AppCloser.goToHomeLauncher(appContext)
            ExitTargetScope.BOTTOM_SCREEN -> {
                if (secondaryId != null) AppCloser.goToHomeOnDisplay(appContext, secondaryId)
            }
            ExitTargetScope.BOTH_SCREENS -> {
                AppCloser.goToHomeBothScreens(appContext, secondaryId)
            }
        }
    }

    private fun performOpenFullAppSettings() {
        soundEngine.play(UiSoundEvent.SELECT)
        forceRemoveImmediate()
        try {
            val intent = Intent(appContext, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            appContext.startActivity(intent)
        } catch (_: Throwable) {
        }
    }

    private fun performLaunchRecentGame(item: RecentGameUiItem, displayId: Int) {
        performConfirmHaptic()
        soundEngine.play(UiSoundEvent.LAUNCH)
        forceRemoveImmediate()
        mediaExecutor.execute {
            recentRepo.launchRecentGame(item, displayId)
        }
    }

    private fun performMusicTogglePlayPause() {
        soundEngine.play(UiSoundEvent.SELECT)
        musicController.togglePlayPause()
    }

    private fun performMusicPrevious() {
        soundEngine.play(UiSoundEvent.POP)
        musicController.skipPrevious()
    }

    private fun performMusicNext() {
        soundEngine.play(UiSoundEvent.POP)
        musicController.skipNext()
    }

    private fun performMusicToggleShuffle() {
        soundEngine.play(UiSoundEvent.SELECT)
        musicController.toggleShuffle()
    }

    private fun performMusicCycleRepeat() {
        soundEngine.play(UiSoundEvent.SELECT)
        musicController.cycleRepeatMode()
    }

    private fun performMusicBrowseInto(item: MusicBrowseItem) {
        soundEngine.play(UiSoundEvent.SELECT)
        val initialIdx = if (item.mediaId == SquareMusicController.QUEUE_VIRTUAL_ID) {
            uiState.value.music.queueIndex.coerceAtLeast(0)
        } else 0
        uiState.value = uiState.value.copy(musicBrowseIndex = initialIdx)
        musicController.browseInto(item)
    }

    private fun performMusicPlayBrowseItem(item: MusicBrowseItem) {
        performConfirmHaptic()
        soundEngine.play(UiSoundEvent.LAUNCH)
        musicController.playBrowseItem(item)
    }

    private fun performMusicPlayAllFolder() {
        performConfirmHaptic()
        soundEngine.play(UiSoundEvent.LAUNCH)
        musicController.playAllInCurrentFolder()
    }

    private fun performMusicNavigateUp() {
        if (musicController.navigateUp()) {
            soundEngine.play(UiSoundEvent.BACK)
            uiState.value = uiState.value.copy(musicBrowseIndex = 0)
        }
    }

    private fun performMusicRefreshLibrary() {
        soundEngine.play(UiSoundEvent.POP)
        musicController.refreshLibrary()
    }

    private fun performOpenSquareApp() {
        val targetDisplay = uiState.value.secondaryDisplayId ?: Display.DEFAULT_DISPLAY
        val targetPkg = musicController.activeSourcePackage() ?: SquareMusicController.SQUARE_PACKAGE
        performLaunchApp(targetPkg, targetDisplay)
    }

    private fun performLaunchApp(packageName: String, displayId: Int) {
        performConfirmHaptic()
        soundEngine.play(UiSoundEvent.LAUNCH)
        forceRemoveImmediate()
        mediaExecutor.execute {
            recentRepo.launchAppOnDisplay(packageName, displayId)
        }
    }

    private fun openAppPicker() {
        soundEngine.play(UiSoundEvent.OPEN_MODAL)
        uiState.value = uiState.value.copy(isAppPickerOpen = true, appPickerIndex = 0)
        mediaExecutor.execute {
            val allApps = recentRepo.loadLaunchableApps()
            val icons = loadAppIconsForPackages(allApps.map { it.packageName })
            mainHandler.post {
                if (isShowing) {
                    uiState.value = uiState.value.copy(
                        allApps = allApps,
                        appIconBitmaps = uiState.value.appIconBitmaps + icons
                    )
                }
            }
        }
    }

    private fun closeAppPicker() {
        soundEngine.play(UiSoundEvent.CLOSE_MODAL)
        uiState.value = uiState.value.copy(isAppPickerOpen = false)
    }

    private fun togglePinApp(packageName: String) {
        soundEngine.play(UiSoundEvent.SELECT)
        mediaExecutor.execute {
            recentRepo.togglePinnedApp(packageName)
            val pinned = recentRepo.loadPinnedApps()
            val all = recentRepo.loadLaunchableApps()
            val icons = loadAppIconsForPackages(pinned.map { it.packageName })
            mainHandler.post {
                if (isShowing) {
                    uiState.value = uiState.value.copy(
                        pinnedApps = pinned,
                        allApps = all,
                        appIconBitmaps = uiState.value.appIconBitmaps + icons
                    )
                }
            }
        }
    }

    private fun performFocusTask(task: RunningTaskUiItem) {
        performConfirmHaptic()
        soundEngine.play(UiSoundEvent.SELECT)
        forceRemoveImmediate()
        mediaExecutor.execute {
            SilkPrivilegedClient.focusTask(appContext, task.taskId, task.displayId)
        }
    }

    private fun performMoveTaskOtherDisplay(task: RunningTaskUiItem) {
        val secondaryId = uiState.value.secondaryDisplayId ?: return
        val targetDisplay = if (task.displayId == Display.DEFAULT_DISPLAY) secondaryId else Display.DEFAULT_DISPLAY
        performConfirmHaptic()
        soundEngine.play(UiSoundEvent.SWAP_SCREENS)
        mediaExecutor.execute {
            SilkPrivilegedClient.moveTaskToDisplay(appContext, task.taskId, targetDisplay)
            Thread.sleep(160L)
            refreshTasksAndRamSync()
        }
    }

    private fun performCloseTask(task: RunningTaskUiItem) {
        if (task.isProtected) return
        performConfirmHaptic()
        soundEngine.play(UiSoundEvent.CONFIRM_DANGER)
        playtimeTracker.onAppClosed(task.packageName)
        mediaExecutor.execute {
            SilkPrivilegedClient.closeSingleTask(appContext, task.taskId, task.packageName)
            Thread.sleep(120L)
            refreshTasksAndRamSync()
        }
    }

    private fun performCloseAllTasks() {
        val closable = uiState.value.runningTasks.filterNot { it.isProtected }
        if (closable.isEmpty()) return
        performConfirmHaptic()
        soundEngine.play(UiSoundEvent.CONFIRM_DANGER)
        closable.forEach { playtimeTracker.onAppClosed(it.packageName) }
        mediaExecutor.execute {
            closable.forEach { task ->
                SilkPrivilegedClient.closeSingleTask(appContext, task.taskId, task.packageName)
            }
            Thread.sleep(160L)
            refreshTasksAndRamSync()
        }
    }

    private fun refreshTasksAndRamAsync() {
        mediaExecutor.execute { refreshTasksAndRamSync() }
    }

    private fun refreshTasksAndRamSync() {
        val curMeta = uiState.value.gameMeta
        val curPkg = uiState.value.activeApp.packageName
        val tasks = recentRepo.loadRunningTasks(
            activeLivePkg = if (curMeta?.isLiveGame == true) curPkg else null,
            activeLiveGameTitle = if (curMeta?.isLiveGame == true) curMeta.title else null
        )
        val ram = recentRepo.readRamStatus()
        val icons = loadAppIconsForPackages(tasks.map { it.packageName })
        val bottomTask = resolveBottomActiveTask(tasks, uiState.value.secondaryDisplayId)
        mainHandler.post {
            if (isShowing) {
                val maxIdx = (tasks.size - 1).coerceAtLeast(0)
                uiState.value = uiState.value.copy(
                    runningTasks = tasks,
                    bottomActiveTask = bottomTask,
                    ramStatus = ram,
                    taskManagerIndex = uiState.value.taskManagerIndex.coerceIn(0, maxIdx),
                    taskManagerInToolbar = if (tasks.isEmpty()) true else uiState.value.taskManagerInToolbar,
                    appIconBitmaps = uiState.value.appIconBitmaps + icons
                )
            }
        }
    }

    private fun refreshQuickLaunchAsync() {
        mediaExecutor.execute {
            val recent = recentRepo.loadRecentGames(maxItems = 18, allowPrivilegedIpc = true)
            val pinned = recentRepo.loadPinnedApps()
            val thumbs = mutableMapOf<String, ImageBitmap>()
            recent.forEach { item ->
                val file = item.media.heroFile ?: item.media.iconFile
                val bmp = CocoonBitmapLoader.loadImageBitmap(file, maxWidth = 360, maxHeight = 200)
                if (bmp != null) thumbs[item.gameKey] = bmp
            }
            val icons = loadAppIconsForPackages(
                pinned.map { it.packageName } + recent.mapNotNull { it.fallbackPackage }
            )
            mainHandler.post {
                if (isShowing) {
                    uiState.value = uiState.value.copy(
                        recentGames = recent,
                        recentGameBitmaps = thumbs,
                        pinnedApps = pinned,
                        appIconBitmaps = uiState.value.appIconBitmaps + icons
                    )
                }
            }
        }
    }

    private fun loadAppIconsForPackages(packages: List<String>): Map<String, ImageBitmap> {
        val result = mutableMapOf<String, ImageBitmap>()
        val pm = appContext.packageManager
        for (pkg in packages.distinct()) {
            val cached = synchronized(appIconCache) { appIconCache[pkg] }
            if (cached != null) {
                result[pkg] = cached
                continue
            }
            try {
                val bmp = pm.getApplicationIcon(pkg).toBitmap(width = 96, height = 96).asImageBitmap()
                synchronized(appIconCache) {
                    if (appIconCache.size > 140) appIconCache.clear()
                    appIconCache[pkg] = bmp
                }
                result[pkg] = bmp
            } catch (_: Throwable) {
            }
        }
        return result
    }

    private fun performConfirmHaptic() {
        try {
            val vm = appContext.getSystemService(VibratorManager::class.java)
            vm?.defaultVibrator?.vibrate(
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            )
        } catch (_: Throwable) {
        }
    }

    private fun registerStatusReceiver() {
        if (statusReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                refreshSystemStatus()
            }
        }
        statusReceiver = receiver
        try {
            appContext.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Throwable) {
        }
    }

    private fun unregisterStatusReceiver() {
        val receiver = statusReceiver ?: return
        statusReceiver = null
        try {
            appContext.unregisterReceiver(receiver)
        } catch (_: Throwable) {
        }
    }

    private fun refreshSystemStatus() {
        uiState.value = uiState.value.copy(
            batteryPercent = readBatteryPercent(),
            isCharging = readIsCharging(),
            isWifiConnected = readWifiConnected(),
            clockText = formatClock(uiState.value.config)
        )
    }

    private fun readBatteryPercent(): Int {
        return try {
            val bm = appContext.getSystemService(BatteryManager::class.java)
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: 100
        } catch (_: Throwable) {
            100
        }
    }

    private fun readIsCharging(): Boolean {
        return try {
            val bm = appContext.getSystemService(BatteryManager::class.java)
            bm?.isCharging == true
        } catch (_: Throwable) {
            false
        }
    }

    private fun readWifiConnected(): Boolean {
        return try {
            val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        private const val TAG = "SilkOverlayWM"
    }
}
