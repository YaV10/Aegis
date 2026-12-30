package com.thor.silkoverlay.ui.overlay

import android.graphics.drawable.Drawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.thor.silkoverlay.R
import com.thor.silkoverlay.cocoon.AppShortcutUiItem
import com.thor.silkoverlay.cocoon.DurationFormatter
import com.thor.silkoverlay.cocoon.GameOverlayMetadata
import com.thor.silkoverlay.cocoon.RamStatusInfo
import com.thor.silkoverlay.cocoon.RecentGameUiItem
import com.thor.silkoverlay.cocoon.RunningTaskUiItem
import com.thor.silkoverlay.music.MusicBrowseItem
import com.thor.silkoverlay.music.MusicPlaybackState
import com.thor.silkoverlay.music.MusicTabNav
import com.thor.silkoverlay.system.ActiveAppInfo
import com.thor.silkoverlay.system.DetailedHardwareState
import com.thor.silkoverlay.system.DynamicAccentColors
import com.thor.silkoverlay.system.OverlayConfig
import com.thor.silkoverlay.system.QuitHoldController
import com.thor.silkoverlay.system.ShoulderButton
import com.thor.silkoverlay.ui.components.ControllerPromptItem
import com.thor.silkoverlay.ui.components.cocoonBevelSurface
import com.thor.silkoverlay.ui.theme.CocoonTheme
import com.thor.silkoverlay.ui.theme.CocoonThemeProvider
import com.thor.silkoverlay.ui.theme.PoppinsFamily
import kotlin.math.roundToInt

enum class OverlayAction {
    RESUME,
    HOME_OR_QUIT,
    SCREENSHOT,
    SWAP_SCREENS,
    ANDROID_RECENTS,
    QUICK_SETTINGS
}

data class OverlayUiState(
    val config: OverlayConfig = OverlayConfig(),
    val dynamicAccent: DynamicAccentColors? = null,
    val activeApp: ActiveAppInfo = ActiveAppInfo("android", "", null, true),
    val gameMeta: GameOverlayMetadata? = null,
    val heroBitmap: ImageBitmap? = null,
    val logoBitmap: ImageBitmap? = null,
    val cocoonIconBitmap: ImageBitmap? = null,
    val brightnessPercent: Int = 55,
    val volumePercent: Int = 50,
    val selectedTab: OverlayTab = OverlayTab.NOW_PLAYING,
    val isTabBarFocused: Boolean = false,
    val selectedAction: OverlayAction = OverlayAction.RESUME,
    val isHoldingQuit: Boolean = false,
    val pressedShoulders: Set<ShoulderButton> = emptySet(),
    val activeShoulderHudKind: ShoulderHudKind? = null,
    val batteryPercent: Int = 82,
    val isCharging: Boolean = false,
    val isWifiConnected: Boolean = true,
    val clockText: String = "20:00",
    val isClosing: Boolean = false,
    val hasBottomDisplay: Boolean = true,
    val supports120Hz: Boolean = true,
    val supportsJoystickLed: Boolean = true,
    val secondaryDisplayId: Int? = 4,
    // Modals: Exit confirmation & Detailed Quick Settings
    val pendingExitConfirmation: PendingExitConfirmation? = null,
    val exitTargetScope: ExitTargetScope = ExitTargetScope.TOP_SCREEN,
    val exitModalRow: Int = 1, // 0 = scope selector, 1 = confirm/cancel buttons
    val bottomActiveTask: RunningTaskUiItem? = null,
    val confirmationFocusIndex: Int = 0, // 0 = Confirm, 1 = Cancel
    val isQuickSettingsOpen: Boolean = false,
    val quickSettingsIndex: Int = 0,
    val isEditingQuickSettingSlider: Boolean = false,
    val detailedHardware: DetailedHardwareState = DetailedHardwareState(),
    // Tab 2: Quick Launch (Recent Games + App Shortcuts)
    val recentGames: List<RecentGameUiItem> = emptyList(),
    val recentGameBitmaps: Map<String, ImageBitmap> = emptyMap(),
    val pinnedApps: List<AppShortcutUiItem> = emptyList(),
    val allApps: List<AppShortcutUiItem> = emptyList(),
    val appIconBitmaps: Map<String, ImageBitmap> = emptyMap(),
    val isAppPickerOpen: Boolean = false,
    val quickLaunchRow: Int = 0, // 0 = recent games, 1 = app shortcuts
    val quickLaunchCol: Int = 0,
    val appPickerIndex: Int = 0,
    // Tab 3: Task Manager
    val runningTasks: List<RunningTaskUiItem> = emptyList(),
    val ramStatus: RamStatusInfo = RamStatusInfo(),
    val taskManagerInToolbar: Boolean = false,
    val taskManagerIndex: Int = 0,
    // Dual-screen (Option A: Top Showcase + Bottom Control Hub)
    val isDualScreenActive: Boolean = false,
    val bottomHubIndex: Int = 0, // 0..10
    val bottomHubLastCol: Int = 0, // 0..2
    val isEditingBottomHubSlider: Boolean = false,
    val previewGameKey: String? = null,
    val previewHeroBitmap: ImageBitmap? = null,
    val previewLogoBitmap: ImageBitmap? = null,
    val previewIconBitmap: ImageBitmap? = null,
    // Music player (Square Media3 integration)
    val music: MusicPlaybackState = MusicPlaybackState(),
    val musicArtworkBitmap: ImageBitmap? = null,
    val musicBrowseArtworks: Map<String, ImageBitmap> = emptyMap(),
    val musicSection: Int = MusicTabNav.SECTION_TRANSPORT,
    val musicTransportIndex: Int = MusicTabNav.TRANSPORT_PLAY_PAUSE,
    val musicLastTransportIndex: Int = MusicTabNav.TRANSPORT_PLAY_PAUSE,
    val musicBrowseIndex: Int = 0
)

@Composable
fun CocoonOverlayScreen(
    state: OverlayUiState,
    onSelectTab: (OverlayTab) -> Unit,
    onResume: () -> Unit,
    onHomeQuitPressStart: () -> Unit,
    onHomeQuitPressEnd: () -> Unit,
    onTakeScreenshot: () -> Unit,
    onTakeBottomScreenshot: () -> Unit,
    onSwapScreens: () -> Unit,
    onOpenAndroidRecents: () -> Unit,
    onOpenQuickSettings: () -> Unit,
    onCloseQuickSettings: () -> Unit,
    onOpenFullAppSettings: () -> Unit,
    onSelectExitScope: (ExitTargetScope) -> Unit,
    onConfirmExit: () -> Unit,
    onCancelExit: () -> Unit,
    onSetTopBrightness: (Int) -> Unit,
    onSetBottomBrightness: (Int) -> Unit,
    onSyncBrightness: () -> Unit,
    onSetRefresh120Hz: (Boolean) -> Unit,
    onSetNightLight: (Boolean) -> Unit,
    onSetJoystickLed: (Int) -> Unit,
    onSetTopVolume: (Int) -> Unit,
    onSetSecondaryVolume: (Int) -> Unit,
    onSyncVolume: () -> Unit,
    onSetNotifVolume: (Int) -> Unit,
    onSetHaptics: (Boolean) -> Unit,
    onStepVolume: (Int) -> Unit,
    onSetVolume: (Int) -> Unit,
    onStepBrightness: (Int) -> Unit,
    onSetBrightness: (Int) -> Unit,
    onLaunchRecentGame: (RecentGameUiItem, Int) -> Unit,
    onLaunchApp: (String, Int) -> Unit,
    onOpenAppPicker: () -> Unit,
    onCloseAppPicker: () -> Unit,
    onTogglePinApp: (String) -> Unit,
    onCloseAllTasks: () -> Unit,
    onFocusTask: (RunningTaskUiItem) -> Unit,
    onMoveTaskOtherDisplay: (RunningTaskUiItem) -> Unit,
    onCloseTask: (RunningTaskUiItem) -> Unit,
    onMusicTogglePlayPause: () -> Unit = {},
    onMusicPrevious: () -> Unit = {},
    onMusicNext: () -> Unit = {},
    onMusicToggleShuffle: () -> Unit = {},
    onMusicCycleRepeat: () -> Unit = {},
    onMusicSeekTo: (Long) -> Unit = {},
    onMusicOpenSquare: () -> Unit = {},
    onMusicBrowseInto: (MusicBrowseItem) -> Unit = {},
    onMusicPlayBrowseItem: (MusicBrowseItem) -> Unit = {},
    onMusicPlayAllFolder: () -> Unit = {},
    onMusicNavigateUp: () -> Unit = {},
    onMusicRefreshLibrary: () -> Unit = {}
) {
    val enterAnim = remember { Animatable(0f) }
    LaunchedEffect(state.isClosing, state.config.animationSpeed) {
        val dur = if (state.isClosing) state.config.animationSpeed.exitMs else state.config.animationSpeed.enterMs
        val target = if (state.isClosing) 0f else 1f
        if (dur <= 0) enterAnim.snapTo(target)
        else enterAnim.animateTo(target, tween(dur, easing = FastOutSlowInEasing))
    }

    CocoonThemeProvider(
        themeMode = state.config.themeMode,
        accentPalette = state.config.accentPalette,
        dimPercent = state.config.dimPercent,
        dynamicAccent = state.dynamicAccent,
        customAccentHex = state.config.customAccentHex,
        surfaceMaterial = state.config.surfaceMaterial,
        rimHighlightPercent = state.config.rimHighlightPercent,
        focusCursorStyle = state.config.focusCursorStyle,
        cursorThicknessPercent = state.config.cursorThicknessPercent,
        cornerStyle = state.config.cornerStyle
    ) {
        val palette = CocoonTheme.palette
        val progress = enterAnim.value
        val bgInteraction = remember { MutableInteractionSource() }
        val meta = state.gameMeta
        val backdropMode = state.config.backdropMode

        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(progress)
                .background(
                    when (backdropMode) {
                        com.thor.silkoverlay.system.OverlayBackdropMode.OLED_BLACK ->
                            Brush.verticalGradient(listOf(Color.Black, Color.Black))
                        else -> Brush.verticalGradient(
                            0f to palette.backdropTop.copy(alpha = (palette.backdropTop.alpha * 0.72f).coerceIn(0.28f, 0.72f)),
                            0.55f to palette.backdropTop.copy(alpha = (palette.backdropTop.alpha * 0.85f).coerceIn(0.38f, 0.82f)),
                            1f to palette.backdropBottom
                        )
                    }
                )
                .clickable(
                    interactionSource = bgInteraction,
                    indication = null,
                    onClick = onResume
                )
        ) {
            if (backdropMode == com.thor.silkoverlay.system.OverlayBackdropMode.GAME_HERO && state.heroBitmap != null) {
                Image(
                    bitmap = state.heroBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().blur(22.dp).alpha(0.55f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = (state.config.dimPercent / 100f).coerceIn(0.25f, 0.72f)))
                )
            }
            // Subtle top Cocoon accent aura
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                palette.accentStart.copy(alpha = if (palette.isDark) 0.10f else 0.14f),
                                Color.Transparent
                            )
                        )
                    )
            )

            // Sized carefully for AYN Thor 1920x1080 @ 369dpi (~832x468 dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .scale(0.96f + 0.04f * progress)
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 1. Top floating pills + 3-tab Cocoon switcher (~36dp)
                OverlayTopHeader(
                    statusLabel = when {
                        meta != null && meta.isLiveGame -> meta.platformBadge
                        !state.activeApp.isLauncher -> stringResource(R.string.ov_in_game)
                        else -> stringResource(R.string.common_home)
                    },
                    isInGame = !state.activeApp.isLauncher,
                    selectedTab = state.selectedTab,
                    isTabBarFocused = state.isTabBarFocused,
                    taskCount = state.runningTasks.size,
                    isMusicPlaying = state.music.isPlaying,
                    visibleTabs = state.config.enabledOverlayTabs(),
                    onSelectTab = onSelectTab,
                    batteryPercent = state.batteryPercent,
                    isCharging = state.isCharging,
                    isWifiConnected = state.isWifiConnected,
                    clockText = state.clockText
                )

                // 2. Main Tab Body
                when (state.selectedTab) {
                    OverlayTab.NOW_PLAYING -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            if (state.config.showMusicTab && state.music.hasActiveTrack) {
                                Row(
                                    modifier = Modifier
                                        .widthIn(max = 768.dp)
                                        .fillMaxWidth()
                                        .height(206.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CocoonHeroGameCard(
                                        state = state,
                                        isCompactSplit = true,
                                        modifier = Modifier
                                            .weight(2f)
                                            .fillMaxHeight()
                                    )
                                    ActiveMusicMiniPanel(
                                        music = state.music,
                                        artworkBitmap = state.musicArtworkBitmap,
                                        isCompactSingleScreen = true,
                                        onTogglePlayPause = onMusicTogglePlayPause,
                                        onPrevious = onMusicPrevious,
                                        onNext = onMusicNext,
                                        onOpenMusicTab = { onSelectTab(OverlayTab.MUSIC) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                }
                            } else {
                                CocoonHeroGameCard(
                                    state = state,
                                    isCompactSplit = false,
                                    modifier = Modifier
                                        .widthIn(max = 700.dp)
                                        .fillMaxWidth()
                                        .height(206.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CocoonBottomDock(
                                state = state,
                                onResume = onResume,
                                onHomeQuitPressStart = onHomeQuitPressStart,
                                onHomeQuitPressEnd = onHomeQuitPressEnd,
                                onTakeScreenshot = onTakeScreenshot,
                                onSwapScreens = onSwapScreens,
                                onOpenAndroidRecents = onOpenAndroidRecents,
                                onOpenQuickSettings = onOpenQuickSettings,
                                onStepVolume = onStepVolume,
                                onSetVolume = onSetVolume,
                                onStepBrightness = onStepBrightness,
                                onSetBrightness = onSetBrightness,
                                modifier = Modifier
                                    .widthIn(max = 796.dp)
                                    .fillMaxWidth()
                            )

                            OverlayFooterLegend(
                                tab = state.selectedTab,
                                config = state.config,
                                canQuitApp = !state.activeApp.isLauncher
                            )
                        }
                    }

                    OverlayTab.MUSIC -> {
                        MusicTabContent(
                            state = state,
                            onTogglePlayPause = onMusicTogglePlayPause,
                            onPrevious = onMusicPrevious,
                            onNext = onMusicNext,
                            onToggleShuffle = onMusicToggleShuffle,
                            onCycleRepeat = onMusicCycleRepeat,
                            onSeekTo = onMusicSeekTo,
                            onOpenSquare = onMusicOpenSquare,
                            onBrowseInto = onMusicBrowseInto,
                            onPlayBrowseItem = onMusicPlayBrowseItem,
                            onPlayAllFolder = onMusicPlayAllFolder,
                            onNavigateUp = onMusicNavigateUp,
                            onRefreshLibrary = onMusicRefreshLibrary,
                            isCompactDualScreen = false,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                        OverlayFooterLegend(
                            tab = state.selectedTab,
                            config = state.config,
                            canQuitApp = !state.activeApp.isLauncher
                        )
                    }

                    OverlayTab.QUICK_LAUNCH -> {
                        QuickLaunchTabContent(
                            state = state,
                            onLaunchRecentGame = onLaunchRecentGame,
                            onLaunchApp = onLaunchApp,
                            onOpenAppPicker = onOpenAppPicker,
                            onCloseAppPicker = onCloseAppPicker,
                            onTogglePinApp = onTogglePinApp,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                        OverlayFooterLegend(
                            tab = state.selectedTab,
                            config = state.config,
                            canQuitApp = !state.activeApp.isLauncher
                        )
                    }

                    OverlayTab.TASK_MANAGER -> {
                        TaskManagerTabContent(
                            state = state,
                            onSwapDisplays = onSwapScreens,
                            onOpenAndroidRecents = onOpenAndroidRecents,
                            onCloseAllTasks = onCloseAllTasks,
                            onFocusTask = onFocusTask,
                            onMoveTaskOtherDisplay = onMoveTaskOtherDisplay,
                            onCloseTask = onCloseTask,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                        OverlayFooterLegend(
                            tab = state.selectedTab,
                            config = state.config,
                            canQuitApp = !state.activeApp.isLauncher
                        )
                    }
                }
            }

            // Floating mini shoulder HUD pill when adjusting Volume/Brightness on Tabs 2 or 3
            val hudKind = state.activeShoulderHudKind
            if (state.selectedTab != OverlayTab.NOW_PLAYING && hudKind != null && !state.isQuickSettingsOpen) {
                FloatingShoulderHudPill(
                    kind = hudKind,
                    percent = if (hudKind == ShoulderHudKind.VOLUME) state.volumePercent else state.brightnessPercent,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 56.dp)
                )
            }

            // In-overlay Detailed Audio & Per-Screen Display Settings Modal (X)
            if (state.isQuickSettingsOpen) {
                DetailedSettingsModal(
                    hardware = state.detailedHardware,
                    hasBottomDisplay = state.hasBottomDisplay,
                    supports120Hz = state.supports120Hz,
                    supportsJoystickLed = state.supportsJoystickLed,
                    focusedIndex = state.quickSettingsIndex,
                    isEditingSlider = state.isEditingQuickSettingSlider,
                    swapConfirmCancel = state.config.swapConfirmCancel,
                    onClose = onCloseQuickSettings,
                    onSetTopBrightness = onSetTopBrightness,
                    onSetBottomBrightness = onSetBottomBrightness,
                    onSyncBrightness = onSyncBrightness,
                    onSetRefresh120Hz = onSetRefresh120Hz,
                    onSetNightLight = onSetNightLight,
                    onSetJoystickLed = onSetJoystickLed,
                    onSetTopVolume = onSetTopVolume,
                    onSetSecondaryVolume = onSetSecondaryVolume,
                    onSyncVolume = onSyncVolume,
                    onSetNotifVolume = onSetNotifVolume,
                    onSetHaptics = onSetHaptics,
                    onOpenFullAppSettings = onOpenFullAppSettings,
                    onCaptureBottomScreen = if (state.hasBottomDisplay) onTakeBottomScreenshot else null
                )
            }

            // Anti-misclick Confirmation Modal for Home (short Y) and Quit Game (hold Y)
            val exitConfirm = state.pendingExitConfirmation
            if (exitConfirm != null) {
                ExitConfirmationModal(
                    confirmation = exitConfirm,
                    topAppTitle = if (!state.activeApp.isLauncher) {
                        state.gameMeta?.title ?: state.activeApp.label
                    } else null,
                    bottomAppTitle = state.bottomActiveTask?.let { it.subtitle ?: it.title },
                    hasBottomDisplay = state.hasBottomDisplay,
                    selectedScope = state.exitTargetScope,
                    focusedRow = state.exitModalRow,
                    focusedButtonIndex = state.confirmationFocusIndex,
                    swapConfirmCancel = state.config.swapConfirmCancel,
                    onSelectScope = onSelectExitScope,
                    onConfirm = onConfirmExit,
                    onCancel = onCancelExit
                )
            }
        }
    }
}

@Composable
internal fun OverlayTopHeader(
    statusLabel: String,
    isInGame: Boolean,
    selectedTab: OverlayTab,
    isTabBarFocused: Boolean,
    taskCount: Int,
    onSelectTab: (OverlayTab) -> Unit,
    batteryPercent: Int,
    isCharging: Boolean,
    isWifiConnected: Boolean,
    clockText: String,
    isMusicPlaying: Boolean = false,
    visibleTabs: List<OverlayTab> = OverlayTab.entries
) {
    val palette = CocoonTheme.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .cocoonBevelSurface(
                    cornerRadius = 999.dp,
                    elevation = 6.dp,
                    backgroundBrush = palette.panelBrush
                )
                .padding(start = 7.dp, end = 13.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(palette.accentBrush),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.SportsEsports,
                    contentDescription = "Aegis",
                    tint = palette.onAccent,
                    modifier = Modifier.size(14.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Aegis",
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = palette.textPrimary
            )
            Spacer(modifier = Modifier.width(7.dp))
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (isInGame) palette.accentEnd else palette.textMuted)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = statusLabel,
                style = CocoonTheme.typography.caption,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        CocoonTopTabSwitcher(
            selectedTab = selectedTab,
            isFocused = isTabBarFocused,
            taskCount = taskCount,
            onSelectTab = onSelectTab,
            isMusicPlaying = isMusicPlaying,
            visibleTabs = visibleTabs
        )

        Row(
            modifier = Modifier
                .cocoonBevelSurface(
                    cornerRadius = 999.dp,
                    elevation = 6.dp,
                    backgroundBrush = palette.panelBrush
                )
                .padding(horizontal = 13.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (isWifiConnected) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                contentDescription = "Wi-Fi",
                tint = if (isWifiConnected) palette.textPrimary else palette.textMuted,
                modifier = Modifier.size(15.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val batteryIcon = when {
                    isCharging -> Icons.Rounded.BatteryChargingFull
                    batteryPercent >= 80 -> Icons.Rounded.BatteryFull
                    else -> Icons.Rounded.BatteryStd
                }
                Icon(
                    imageVector = batteryIcon,
                    contentDescription = stringResource(R.string.ov_battery),
                    tint = if (isCharging) palette.accentEnd else palette.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = "$batteryPercent%",
                    style = CocoonTheme.typography.caption,
                    color = palette.textPrimary
                )
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(12.dp)
                    .background(palette.divider)
            )
            Text(
                text = clockText,
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = palette.textPrimary
            )
        }
    }
}

@Composable
private fun CocoonHeroGameCard(
    state: OverlayUiState,
    isCompactSplit: Boolean = false,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val meta = state.gameMeta
    val heroBitmap = state.heroBitmap
    val logoBitmap = state.logoBitmap
    val cardInteraction = remember { MutableInteractionSource() }

    val fallbackAppIcon = remember(state.activeApp.icon) {
        try {
            state.activeApp.icon?.toBitmap(width = 160, height = 160)?.asImageBitmap()
        } catch (_: Throwable) {
            null
        }
    }
    val displayIcon = state.cocoonIconBitmap ?: fallbackAppIcon

    val titleText = meta?.title
        ?: if (state.activeApp.isLauncher) stringResource(R.string.ov_quick_menu_title) else state.activeApp.label
    val subtitleText = meta?.subtitle
        ?: if (state.activeApp.isLauncher) stringResource(R.string.ov_home_screen) else state.activeApp.packageName
    val platformBadge = meta?.platformBadge
        ?: if (state.activeApp.isLauncher) stringResource(R.string.ov_home_badge) else "Android"
    val isLiveGame = meta?.isLiveGame ?: !state.activeApp.isLauncher
    val isLastPlayedPreview = meta?.isLastPlayedPreview ?: false

    val hasHero = heroBitmap != null
    val textOnHero = if (hasHero) Color(0xFFFAFAFA) else palette.textPrimary
    val mutedOnHero = if (hasHero) Color(0xCCFAFAFA) else palette.textMuted

    Box(
        modifier = modifier
            .cocoonBevelSurface(
                cornerRadius = 24.dp,
                elevation = 16.dp,
                backgroundBrush = palette.panelBrush,
                highlightOverride = if (hasHero) Color(0x55FFFFFF) else null,
                shadowOverride = Color(0xAA0A0A0C)
            )
            .clickable(
                interactionSource = cardInteraction,
                indication = null,
                onClick = {}
            )
    ) {
        // Hero background artwork
        if (heroBitmap != null) {
            Image(
                bitmap = heroBitmap,
                contentDescription = titleText,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // Cinematic horizontal vignette (clear art on right, crisp readability on left)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to Color(0xE80C0E12),
                            0.42f to Color(0xB80E1015),
                            0.74f to Color(0x47101218),
                            1f to Color(0x1F101218)
                        )
                    )
            )
            // Bottom vertical vignette to anchor playtime pills
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x280B0D11),
                            0.45f to Color.Transparent,
                            1f to Color(0xCC0A0C10)
                        )
                    )
            )
        } else {
            // Accent radial wash when no Hero artwork exists
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to palette.accentEnd.copy(alpha = if (palette.isDark) 0.16f else 0.18f),
                            0.65f to Color.Transparent
                        )
                    )
            )
        }

        // Foreground content anchored left + bottom
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 15.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top badges row: status + platform
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isLiveGame || isLastPlayedPreview) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x99101217))
                            .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isLiveGame) palette.accentStart else Color(0xCCFFFFFF))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isLiveGame) stringResource(R.string.ov_badge_now_playing) else stringResource(R.string.ov_badge_last_played),
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.5.sp,
                                letterSpacing = 0.6.sp,
                                color = Color(0xFFFAFAFA)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (hasHero) Color(0x80101217) else palette.pillIdleBg
                        )
                        .border(
                            1.dp,
                            if (hasHero) Color(0x2EFFFFFF) else palette.divider,
                            RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = platformBadge,
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        color = if (hasHero) Color(0xFFFAFAFA) else palette.accentStart,
                        maxLines = 1
                    )
                }
            }

            // Center-left: Official Cocoon Logo + Icon medallion + Title
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(if (isCompactSplit) 0.94f else 0.76f)
            ) {
                if (logoBitmap != null) {
                    Image(
                        bitmap = logoBitmap,
                        contentDescription = titleText,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.CenterStart,
                        modifier = Modifier
                            .heightIn(max = if (isCompactSplit) 46.dp else 56.dp)
                            .widthIn(max = if (isCompactSplit) 210.dp else 260.dp)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .cocoonBevelSurface(
                                cornerRadius = 12.dp,
                                elevation = 8.dp,
                                backgroundBrush = if (displayIcon == null) palette.accentBrush else palette.cardBrush
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (displayIcon != null) {
                            Image(
                                bitmap = displayIcon,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.SportsEsports,
                                contentDescription = null,
                                tint = palette.onAccent,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = titleText,
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (logoBitmap != null) 16.sp else 21.sp,
                            lineHeight = if (logoBitmap != null) 20.sp else 25.sp,
                            color = textOnHero,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitleText,
                            style = CocoonTheme.typography.caption,
                            color = mutedOnHero,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Bottom row: Session & Total Playtime pills
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isLiveGame) {
                    HeroPlaytimePill(
                        icon = Icons.Rounded.Timer,
                        label = stringResource(R.string.ov_session_time),
                        value = DurationFormatter.formatSession(meta?.currentSessionMs ?: 0L),
                        accentTint = palette.accentStart,
                        onDarkHero = hasHero
                    )
                }
                if (meta != null && (isLiveGame || isLastPlayedPreview)) {
                    HeroPlaytimePill(
                        icon = Icons.Rounded.History,
                        label = stringResource(R.string.ov_total_time),
                        value = DurationFormatter.formatTotal(meta.totalPlaytimeMs),
                        accentTint = palette.accentEnd,
                        onDarkHero = hasHero
                    )
                }
            }
        }
    }
}

@Composable
internal fun HeroPlaytimePill(
    icon: ImageVector,
    label: String,
    value: String,
    accentTint: Color,
    onDarkHero: Boolean
) {
    val palette = CocoonTheme.palette
    val bg = if (onDarkHero) Color(0xA6101216) else palette.insetFill
    val border = if (onDarkHero) Color(0x33FFFFFF) else palette.divider
    val primaryText = if (onDarkHero) Color(0xFFFAFAFA) else palette.textPrimary
    val labelText = if (onDarkHero) Color(0xB8FAFAFA) else palette.textMuted

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accentTint,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "$label : ",
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            color = labelText
        )
        Text(
            text = value,
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = primaryText
        )
    }
}

@Composable
private fun CocoonBottomDock(
    state: OverlayUiState,
    onResume: () -> Unit,
    onHomeQuitPressStart: () -> Unit,
    onHomeQuitPressEnd: () -> Unit,
    onTakeScreenshot: () -> Unit,
    onSwapScreens: () -> Unit,
    onOpenAndroidRecents: () -> Unit,
    onOpenQuickSettings: () -> Unit,
    onStepVolume: (Int) -> Unit,
    onSetVolume: (Int) -> Unit,
    onStepBrightness: (Int) -> Unit,
    onSetBrightness: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val cardInteraction = remember { MutableInteractionSource() }
    val confirmGlyph = if (state.config.swapConfirmCancel) "B" else "A"
    val showSwapTile = state.hasBottomDisplay
    val tileWidth = if (showSwapTile) 58.dp else 66.dp
    val modalOpen = state.isQuickSettingsOpen || state.pendingExitConfirmation != null
    val volPair = state.config.volumePair
    val brightPair = state.config.brightnessPair

    Row(
        modifier = modifier
            .height(98.dp)
            .cocoonBevelSurface(
                cornerRadius = 24.dp,
                elevation = 16.dp,
                backgroundBrush = palette.panelBrush
            )
            .clickable(
                interactionSource = cardInteraction,
                indication = null,
                onClick = {}
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Left zone: 6 Dock action tiles (D-Pad navigable + direct controller shortcuts)
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DockActionTile(
                icon = Icons.Rounded.PlayArrow,
                label = stringResource(R.string.common_resume),
                keyHint = confirmGlyph,
                isFocused = !state.isTabBarFocused && !modalOpen && state.selectedAction == OverlayAction.RESUME,
                isPrimary = true,
                tileWidth = tileWidth,
                onClick = onResume
            )
            DockHomeQuitHoldTile(
                canQuit = !state.activeApp.isLauncher || state.bottomActiveTask != null,
                isFocused = !state.isTabBarFocused && !modalOpen && state.selectedAction == OverlayAction.HOME_OR_QUIT,
                isHolding = state.isHoldingQuit,
                tileWidth = tileWidth,
                onPressStart = onHomeQuitPressStart,
                onPressEnd = onHomeQuitPressEnd
            )
            DockActionTile(
                icon = Icons.Rounded.PhotoCamera,
                label = stringResource(R.string.ov_action_capture),
                keyHint = "L3+R3",
                isFocused = !state.isTabBarFocused && !modalOpen && state.selectedAction == OverlayAction.SCREENSHOT,
                tileWidth = tileWidth,
                onClick = onTakeScreenshot
            )
            if (showSwapTile) {
                DockActionTile(
                    icon = Icons.Rounded.SwapVert,
                    label = stringResource(R.string.ov_action_swap),
                    keyHint = "L3",
                    isFocused = !state.isTabBarFocused && !modalOpen && state.selectedAction == OverlayAction.SWAP_SCREENS,
                    tileWidth = tileWidth,
                    onClick = onSwapScreens
                )
            }
            DockActionTile(
                icon = Icons.Rounded.Layers,
                label = stringResource(R.string.ov_action_recents),
                keyHint = "R3",
                isFocused = !state.isTabBarFocused && !modalOpen && state.selectedAction == OverlayAction.ANDROID_RECENTS,
                tileWidth = tileWidth,
                onClick = onOpenAndroidRecents
            )
            DockActionTile(
                icon = Icons.Rounded.Tune,
                label = stringResource(R.string.common_settings),
                keyHint = "X",
                isFocused = !state.isTabBarFocused && !modalOpen && state.selectedAction == OverlayAction.QUICK_SETTINGS,
                tileWidth = tileWidth,
                onClick = onOpenQuickSettings
            )
        }

        // Subtle divider between Dock actions and customizable Volume / Brightness gauges
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(60.dp)
                .background(palette.divider)
        )

        // Right zone: Compact customizable Volume + Dual-Screen Brightness bars
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val volIcon = when {
                state.volumePercent <= 0 -> Icons.AutoMirrored.Rounded.VolumeMute
                state.volumePercent < 50 -> Icons.AutoMirrored.Rounded.VolumeDown
                else -> Icons.AutoMirrored.Rounded.VolumeUp
            }
            DockCompactSliderRow(
                icon = volIcon,
                leftLabel = volPair.leftGlyph,
                rightLabel = volPair.rightGlyph,
                percent = state.volumePercent,
                isLeftPressed = volPair.leftButton in state.pressedShoulders,
                isRightPressed = volPair.rightButton in state.pressedShoulders,
                onLeftClick = { onStepVolume(-1) },
                onRightClick = { onStepVolume(1) },
                onValueChange = onSetVolume
            )

            val brightIcon = when {
                state.brightnessPercent < 30 -> Icons.Rounded.BrightnessLow
                state.brightnessPercent < 70 -> Icons.Rounded.BrightnessMedium
                else -> Icons.Rounded.BrightnessHigh
            }
            DockCompactSliderRow(
                icon = brightIcon,
                leftLabel = brightPair.leftGlyph,
                rightLabel = brightPair.rightGlyph,
                percent = state.brightnessPercent,
                isLeftPressed = brightPair.leftButton in state.pressedShoulders,
                isRightPressed = brightPair.rightButton in state.pressedShoulders,
                onLeftClick = { onStepBrightness(-1) },
                onRightClick = { onStepBrightness(1) },
                onValueChange = onSetBrightness
            )
        }
    }
}

@Composable
private fun DockActionTile(
    icon: ImageVector,
    label: String,
    keyHint: String?,
    isFocused: Boolean,
    isPrimary: Boolean = false,
    isDanger: Boolean = false,
    enabled: Boolean = true,
    tileWidth: Dp = 74.dp,
    onClick: () -> Unit
) {
    val palette = CocoonTheme.palette
    val bgBrush = when {
        !enabled -> palette.panelBrush
        isPrimary -> palette.accentBrush
        isDanger && isFocused -> palette.dangerBrush
        else -> palette.cardBrush
    }
    val fg = when {
        !enabled -> palette.textMuted
        isPrimary -> palette.onAccent
        isDanger && isFocused -> Color.White
        isDanger -> palette.dangerStart
        else -> palette.textPrimary
    }
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.42f)
            .width(tileWidth)
            .height(74.dp)
            .cocoonBevelSurface(
                cornerRadius = 18.dp,
                elevation = if (isFocused || isPrimary) 9.dp else 4.dp,
                backgroundBrush = bgBrush,
                isFocused = isFocused && enabled,
                isDanger = isDanger && !isPrimary,
                highlightOverride = if (isPrimary) Color(0x70FFFFFF) else null,
                shadowOverride = if (isPrimary) Color(0x40000000) else null
            )
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
    ) {
        if (!keyHint.isNullOrBlank() && enabled) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp)
                    .height(15.dp)
                    .widthIn(min = 15.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (isPrimary) Color(0x2E000000)
                        else if (isDanger && isFocused) Color(0x38000000)
                        else palette.keyGlyphBg
                    )
                    .border(0.75.dp, Color(0x33FFFFFF), RoundedCornerShape(999.dp))
                    .padding(horizontal = if (keyHint.length > 1) 4.dp else 0.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = keyHint,
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (keyHint.length > 2) 6.8.sp else 8.sp,
                    color = fg,
                    maxLines = 1
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 6.dp, start = 2.dp, end = 2.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(21.dp)
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label,
                fontFamily = PoppinsFamily,
                fontWeight = if (isFocused || isPrimary) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 8.8.sp,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun DockHomeQuitHoldTile(
    canQuit: Boolean,
    isFocused: Boolean,
    isHolding: Boolean,
    tileWidth: Dp,
    onPressStart: () -> Unit,
    onPressEnd: () -> Unit
) {
    val palette = CocoonTheme.palette
    val holdProgress = remember { Animatable(0f) }

    LaunchedEffect(isHolding) {
        if (isHolding) {
            holdProgress.snapTo(0f)
            holdProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = QuitHoldController.DEFAULT_HOLD_DURATION_MS.toInt(),
                    easing = LinearEasing
                )
            )
        } else {
            holdProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)
            )
        }
    }

    val p = holdProgress.value
    val showQuitVisual = canQuit && (isHolding || p > 0.16f)
    val tileScale by animateFloatAsState(
        targetValue = if (isHolding && canQuit) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessHigh),
        label = "homeQuitHoldScale"
    )
    val fg = when {
        p > 0.48f && canQuit -> Color.White
        showQuitVisual -> palette.dangerStart
        else -> palette.textPrimary
    }

    Box(
        modifier = Modifier
            .scale(tileScale)
            .width(tileWidth)
            .height(74.dp)
            .cocoonBevelSurface(
                cornerRadius = 18.dp,
                elevation = if (isFocused || isHolding) 10.dp else 4.dp,
                backgroundBrush = palette.cardBrush,
                isFocused = isFocused || isHolding,
                isDanger = showQuitVisual
            )
            .drawWithContent {
                if (canQuit && p > 0.005f) {
                    val fillHeight = size.height * p
                    drawRect(
                        brush = palette.dangerBrush,
                        topLeft = Offset(0f, size.height - fillHeight),
                        size = Size(size.width, fillHeight)
                    )
                }
                drawContent()
                if (canQuit && p > 0.005f) {
                    val strokePx = 2.6.dp.toPx()
                    drawRoundRect(
                        color = Color(0xCCFFFFFF),
                        topLeft = Offset(strokePx / 2f, strokePx / 2f),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
                        style = Stroke(width = strokePx),
                        alpha = (0.35f + 0.65f * p).coerceIn(0f, 1f)
                    )
                }
            }
            .pointerInput(canQuit) {
                detectTapGestures(
                    onPress = {
                        onPressStart()
                        try {
                            tryAwaitRelease()
                        } finally {
                            onPressEnd()
                        }
                    }
                )
            }
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 4.dp, end = 4.dp)
                .size(15.dp)
                .clip(CircleShape)
                .background(if (p > 0.48f && canQuit) Color(0x38000000) else palette.keyGlyphBg)
                .border(0.75.dp, Color(0x33FFFFFF), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Y",
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 8.sp,
                color = fg
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 4.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = if (showQuitVisual) Icons.Rounded.PowerSettingsNew else Icons.Rounded.Home,
                contentDescription = if (showQuitVisual) stringResource(R.string.ov_quit) else stringResource(R.string.ov_home_badge),
                tint = fg,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (showQuitVisual) stringResource(R.string.ov_quitting_ellipsis) else stringResource(R.string.ov_home_badge),
                fontFamily = PoppinsFamily,
                fontWeight = if (isFocused || isHolding) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 9.5.sp,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (canQuit && !showQuitVisual) {
                Text(
                    text = stringResource(R.string.ov_hold_quit_short),
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 6.8.sp,
                    color = palette.textMuted,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun DockCompactSliderRow(
    icon: ImageVector,
    leftLabel: String,
    rightLabel: String,
    percent: Int,
    isLeftPressed: Boolean,
    isRightPressed: Boolean,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
    onValueChange: (Int) -> Unit
) {
    val palette = CocoonTheme.palette
    val clamped = percent.coerceIn(0, 100)
    val animatedFill by animateFloatAsState(
        targetValue = clamped / 100f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium),
        label = "dockSliderFill"
    )
    var trackWidthPx by remember { mutableIntStateOf(1) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isLeftPressed || isRightPressed) palette.accentEnd else palette.textSecondary,
            modifier = Modifier.size(18.dp)
        )

        CompactBumperKey(leftLabel, isLeftPressed, onLeftClick)

        Box(
            modifier = Modifier
                .weight(1f)
                .height(12.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
                .clip(RoundedCornerShape(999.dp))
                .background(palette.insetFill)
                .border(1.dp, palette.innerShadow.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val pct = ((offset.x / trackWidthPx) * 100f).roundToInt().coerceIn(0, 100)
                        onValueChange(pct)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val pct = ((change.position.x / trackWidthPx) * 100f).roundToInt().coerceIn(0, 100)
                        onValueChange(pct)
                    }
                }
        ) {
            if (animatedFill > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(animatedFill)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.accentBrush)
                        .drawWithContent {
                            drawContent()
                            drawRoundRect(
                                color = Color(0x55FFFFFF),
                                topLeft = Offset(2.dp.toPx(), 1.dp.toPx()),
                                size = Size(
                                    (size.width - 4.dp.toPx()).coerceAtLeast(0f),
                                    size.height * 0.35f
                                ),
                                cornerRadius = CornerRadius(size.height, size.height)
                            )
                        }
                )
            }
        }

        CompactBumperKey(rightLabel, isRightPressed, onRightClick)

        Box(
            modifier = Modifier.width(38.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Text(
                text = "$clamped%",
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                color = palette.textPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CompactBumperKey(
    label: String,
    isPressed: Boolean,
    onClick: () -> Unit
) {
    val palette = CocoonTheme.palette
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessHigh),
        label = "compactBumperScale"
    )
    val fg by animateColorAsState(
        targetValue = if (isPressed) palette.onAccent else palette.textPrimary,
        label = "compactBumperFg"
    )
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .scale(scale)
            .widthIn(min = if (label.length > 3) 44.dp else 30.dp)
            .height(22.dp)
            .clip(shape)
            .background(
                if (isPressed) palette.accentBrush
                else Brush.verticalGradient(listOf(palette.keyGlyphBg, palette.pillIdleBg))
            )
            .border(
                1.dp,
                if (isPressed) palette.accentStart else palette.keyGlyphBorder,
                shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = if (label.length > 3) 5.dp else 0.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 9.5.sp,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
internal fun OverlayFooterLegend(
    tab: OverlayTab,
    config: OverlayConfig,
    canQuitApp: Boolean
) {
    if (!config.showControllerLegend) return
    val palette = CocoonTheme.palette
    val confirm = if (config.swapConfirmCancel) "B" else "A"
    val cancel = if (config.swapConfirmCancel) "A" else "B"
    val vol = config.volumePair.label.replace(" / ", "/")
    val bright = config.brightnessPair.label.replace(" / ", "/")
    val tabs = config.tabsPair.label.replace(" / ", "/")

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(palette.panelTop.copy(alpha = 0.72f))
            .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
            .padding(horizontal = 12.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val showTabsPrompt = config.enabledOverlayTabs().size > 1
        when (tab) {
            OverlayTab.NOW_PLAYING -> {
                ControllerPromptItem(vol, stringResource(R.string.ov_prompt_vol))
                ControllerPromptItem(bright, stringResource(R.string.ov_prompt_bright))
                ControllerPromptItem("Y", if (canQuitApp) stringResource(R.string.ov_action_home_quit) else stringResource(R.string.ov_home_badge))
                ControllerPromptItem("L3", stringResource(R.string.ov_prompt_screens))
                ControllerPromptItem("R3", stringResource(R.string.ov_prompt_recents))
                ControllerPromptItem("X", stringResource(R.string.ov_prompt_settings))
                if (showTabsPrompt) ControllerPromptItem(tabs, stringResource(R.string.ov_prompt_tabs))
                ControllerPromptItem(cancel, stringResource(R.string.ov_prompt_close))
            }
            OverlayTab.MUSIC -> {
                ControllerPromptItem("▲▼◀▶", stringResource(R.string.ov_prompt_navigate))
                ControllerPromptItem(confirm, stringResource(R.string.ov_prompt_select_play))
                ControllerPromptItem("X", stringResource(R.string.ov_prompt_play_pause))
                ControllerPromptItem("Y", stringResource(R.string.ov_tab_music))
                if (showTabsPrompt) ControllerPromptItem(tabs, stringResource(R.string.ov_prompt_tabs))
                ControllerPromptItem(cancel, stringResource(R.string.ov_prompt_back_close))
            }
            OverlayTab.QUICK_LAUNCH -> {
                ControllerPromptItem("▲▼◀▶", stringResource(R.string.ov_prompt_navigate))
                ControllerPromptItem(confirm, stringResource(R.string.ov_top_short))
                ControllerPromptItem("Y", stringResource(R.string.ov_bottom_short))
                ControllerPromptItem("X", stringResource(R.string.ov_prompt_manage_apps))
                if (showTabsPrompt) ControllerPromptItem(tabs, stringResource(R.string.ov_prompt_tabs))
                ControllerPromptItem(cancel, stringResource(R.string.ov_prompt_close))
            }
            OverlayTab.TASK_MANAGER -> {
                ControllerPromptItem("▲▼◀▶", stringResource(R.string.ov_prompt_navigate))
                ControllerPromptItem(confirm, stringResource(R.string.ov_prompt_switch))
                ControllerPromptItem("Y", stringResource(R.string.ov_prompt_other_screen))
                ControllerPromptItem("X", stringResource(R.string.ov_prompt_close_task))
                ControllerPromptItem("R3", stringResource(R.string.ov_prompt_recents))
                if (showTabsPrompt) ControllerPromptItem(tabs, stringResource(R.string.ov_prompt_tabs))
            }
        }
    }
}
