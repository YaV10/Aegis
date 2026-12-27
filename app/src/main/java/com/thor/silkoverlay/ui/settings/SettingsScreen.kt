package com.thor.silkoverlay.ui.settings

import android.view.KeyEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.annotation.StringRes
import com.thor.silkoverlay.R
import com.thor.silkoverlay.music.DiscoveredMusicPlayer
import com.thor.silkoverlay.music.MusicPlayerDiscovery
import com.thor.silkoverlay.system.AppLanguage
import com.thor.silkoverlay.system.CocoonAccentPalette
import com.thor.silkoverlay.system.CocoonSoundEngine
import com.thor.silkoverlay.system.CocoonSoundPack
import com.thor.silkoverlay.system.CocoonThemeMode
import com.thor.silkoverlay.system.ControlButtonPair
import com.thor.silkoverlay.system.DynamicAccentColors
import com.thor.silkoverlay.system.GlobalShortcutAction
import com.thor.silkoverlay.system.GlobalShortcutBinding
import com.thor.silkoverlay.system.HomeActivationMode
import com.thor.silkoverlay.system.OverlayConfig
import com.thor.silkoverlay.system.PairAssignableFunction
import com.thor.silkoverlay.system.ShortcutModifier
import com.thor.silkoverlay.system.ShortcutTrigger
import com.thor.silkoverlay.system.UiSoundEvent
import com.thor.silkoverlay.ui.components.CocoonActionCard
import com.thor.silkoverlay.ui.components.CocoonPillBadge
import com.thor.silkoverlay.ui.components.cocoonBevelSurface
import com.thor.silkoverlay.ui.theme.CocoonTheme
import com.thor.silkoverlay.ui.theme.CocoonThemeProvider
import com.thor.silkoverlay.ui.theme.PoppinsFamily

data class InstalledAppEntry(
    val packageName: String,
    val label: String
)

data class SystemReadinessState(
    val pServerAvailable: Boolean = false,
    val mappingServiceInstalled: Boolean = false,
    val mappingConnected: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val canDrawOverlays: Boolean = false,
    val hasUsageStatsAccess: Boolean = false,
    val canWriteSettings: Boolean = false,
    val hasAllFilesPermission: Boolean = false,
    val cocoonFolderPath: String = "",
    val hasCocoonStorageAccess: Boolean = false,
    val hasSecondaryDisplay: Boolean = true,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val hasMediaSessionAccess: Boolean = false,
    val supports120Hz: Boolean = true,
    val supportsJoystickLed: Boolean = true,
    val statusFeedback: String? = null
)

enum class AegisSettingsTab(val label: String, @StringRes val labelRes: Int) {
    GENERAL("Général", R.string.settings_tab_general),
    CONTROLS("Contrôles", R.string.settings_tab_controls),
    SHORTCUTS("Raccourcis", R.string.settings_tab_shortcuts),
    APPEARANCE("Apparence", R.string.settings_tab_appearance)
}

@Composable
fun SettingsScreen(
    config: OverlayConfig,
    dynamicAccent: DynamicAccentColors? = null,
    readiness: SystemReadinessState,
    soundPacks: List<CocoonSoundPack> = emptyList(),
    installedApps: List<InstalledAppEntry> = emptyList(),
    musicPlayers: List<DiscoveredMusicPlayer> = emptyList(),
    onPreviewSoundPack: (String) -> Unit = {},
    onUpdateConfig: ((OverlayConfig) -> OverlayConfig) -> Unit,
    onChangeLanguage: (AppLanguage) -> Unit = {},
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onOpenUsageAccessSettings: () -> Unit = {},
    onOpenWriteSettings: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onPickCocoonFolder: () -> Unit = {},
    onRequestBatteryOptimization: () -> Unit = {},
    onOpenMediaAccessSettings: () -> Unit = {},
    onPreviewOverlay: () -> Unit,
    onReplayWalkthrough: () -> Unit = {},
    onRegisterKeyHandler: (((KeyEvent) -> Boolean)?) -> Unit = {},
    onPlaySound: (UiSoundEvent) -> Unit = {}
) {
    CocoonThemeProvider(
        themeMode = config.themeMode,
        accentPalette = config.accentPalette,
        dimPercent = config.dimPercent,
        dynamicAccent = dynamicAccent
    ) {
        val palette = CocoonTheme.palette
        var selectedTab by remember { mutableStateOf(AegisSettingsTab.GENERAL) }
        var editingShortcut by remember { mutableStateOf<GlobalShortcutBinding?>(null) }
        var showIgnoredAppsDialog by remember { mutableStateOf(false) }

        val showTccToggle = readiness.mappingServiceInstalled || readiness.pServerAvailable

        // Controller navigation state
        var inTopBar by remember { mutableStateOf(true) }
        var topBarIndex by remember { mutableIntStateOf(0) } // 0..3 tabs, 4 Tester
        var focusedNodeId by remember { mutableStateOf<String?>(null) }
        var isEditingSlider by remember { mutableStateOf(false) }

        val musicPlayerIds = remember(musicPlayers) { musicPlayers.map { it.packageName } }

        val activeGrid = remember(
            selectedTab,
            readiness.accessibilityEnabled,
            readiness.hasSecondaryDisplay,
            showTccToggle,
            config.hasDefaultButtonPairs(),
            config.globalShortcutsEnabled,
            config.hasDefaultGlobalShortcuts(),
            soundPacks,
            musicPlayerIds
        ) {
            AegisSettingsNav.gridForTab(
                tab = selectedTab,
                showPairReset = !config.hasDefaultButtonPairs(),
                globalShortcutsEnabled = config.globalShortcutsEnabled,
                showA11yBanner = !readiness.accessibilityEnabled,
                showShortcutsReset = !config.hasDefaultGlobalShortcuts(),
                soundPackIds = soundPacks.map { it.id },
                hasSecondaryDisplay = readiness.hasSecondaryDisplay,
                showTccToggle = showTccToggle,
                musicPlayerIds = musicPlayerIds
            )
        }

        val currentNodeId = if (!inTopBar && editingShortcut == null && !showIgnoredAppsDialog) {
            val resolved = activeGrid.nodeIdAt(activeGrid.posOf(focusedNodeId))
            resolved
        } else null

        fun switchTab(nextTab: AegisSettingsTab, stayInTopBar: Boolean = false) {
            if (nextTab != selectedTab) {
                onPlaySound(UiSoundEvent.TAB_CHANGE)
                selectedTab = nextTab
                isEditingSlider = false
                topBarIndex = nextTab.ordinal
                inTopBar = stayInTopBar
                focusedNodeId = AegisSettingsNav.gridForTab(
                    tab = nextTab,
                    showPairReset = !config.hasDefaultButtonPairs(),
                    globalShortcutsEnabled = config.globalShortcutsEnabled,
                    showA11yBanner = !readiness.accessibilityEnabled,
                    showShortcutsReset = !config.hasDefaultGlobalShortcuts(),
                    soundPackIds = soundPacks.map { it.id },
                    hasSecondaryDisplay = readiness.hasSecondaryDisplay,
                    showTccToggle = showTccToggle,
                    musicPlayerIds = musicPlayerIds
                ).firstNodeId()
            }
        }

        fun adjustFocusedSlider(deltaStep: Int) {
            when (currentNodeId) {
                AegisSettingsNav.APP_SLIDER_BLUR -> {
                    val next = (config.blurRadiusPx + deltaStep * 2).coerceIn(0, 48)
                    if (next != config.blurRadiusPx) {
                        onUpdateConfig { it.copy(blurRadiusPx = next) }
                        onPlaySound(if (deltaStep > 0) UiSoundEvent.SLIDER_UP else UiSoundEvent.SLIDER_DOWN)
                    }
                }
                AegisSettingsNav.APP_SLIDER_DIM -> {
                    val next = (config.dimPercent + deltaStep * 2).coerceIn(10, 65)
                    if (next != config.dimPercent) {
                        onUpdateConfig { it.copy(dimPercent = next) }
                        onPlaySound(if (deltaStep > 0) UiSoundEvent.SLIDER_UP else UiSoundEvent.SLIDER_DOWN)
                    }
                }
            }
        }

        fun activateNode(nodeId: String) {
            if (activeGrid.isSlider(nodeId)) {
                onPlaySound(UiSoundEvent.SELECT)
                isEditingSlider = !isEditingSlider
                return
            }
            when (nodeId) {
                AegisSettingsNav.GEN_PERM_A11Y -> onOpenAccessibilitySettings()
                AegisSettingsNav.GEN_PERM_OVERLAY -> onOpenOverlayPermission()
                AegisSettingsNav.GEN_PERM_USAGE -> onOpenUsageAccessSettings()
                AegisSettingsNav.GEN_PERM_WRITE -> onOpenWriteSettings()
                AegisSettingsNav.GEN_PERM_FILES -> onOpenStorageSettings()
                AegisSettingsNav.GEN_COCOON_FOLDER -> onPickCocoonFolder()
                AegisSettingsNav.GEN_PERM_BATTERY -> onRequestBatteryOptimization()
                AegisSettingsNav.GEN_PERM_MEDIA -> onOpenMediaAccessSettings()
                AegisSettingsNav.GEN_DUAL_SCREEN -> {
                    onPlaySound(if (!config.dualScreenOverlayEnabled) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
                    onUpdateConfig { it.copy(dualScreenOverlayEnabled = !it.dualScreenOverlayEnabled) }
                }
                AegisSettingsNav.GEN_CONFIRM_HOME -> {
                    onPlaySound(if (!config.confirmOnGoHome) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
                    onUpdateConfig { it.copy(confirmOnGoHome = !it.confirmOnGoHome) }
                }
                AegisSettingsNav.GEN_CONFIRM_QUIT -> {
                    onPlaySound(if (!config.confirmOnQuitGame) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
                    onUpdateConfig { it.copy(confirmOnQuitGame = !it.confirmOnQuitGame) }
                }
                AegisSettingsNav.GEN_REPLAY_GUIDE -> {
                    onPlaySound(UiSoundEvent.SELECT)
                    onReplayWalkthrough()
                }
                AegisSettingsNav.CTL_LAUNCHER -> {
                    onPlaySound(if (!config.interceptOnLauncher) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
                    onUpdateConfig { it.copy(interceptOnLauncher = !it.interceptOnLauncher) }
                }
                AegisSettingsNav.CTL_TCC -> {
                    onPlaySound(if (!config.listenAynTccButton) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
                    onUpdateConfig { it.copy(listenAynTccButton = !it.listenAynTccButton) }
                }
                AegisSettingsNav.CTL_SWAP_AB -> {
                    onPlaySound(if (!config.swapConfirmCancel) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
                    onUpdateConfig { it.copy(swapConfirmCancel = !it.swapConfirmCancel) }
                }
                AegisSettingsNav.CTL_PAIR_RESET -> {
                    onPlaySound(UiSoundEvent.POP)
                    onUpdateConfig { it.resetButtonPairs() }
                }
                AegisSettingsNav.SC_MASTER -> {
                    onPlaySound(if (!config.globalShortcutsEnabled) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
                    onUpdateConfig { it.copy(globalShortcutsEnabled = !it.globalShortcutsEnabled) }
                }
                AegisSettingsNav.SC_ENABLE_A11Y -> {
                    onPlaySound(UiSoundEvent.SELECT)
                    onOpenAccessibilitySettings()
                }
                AegisSettingsNav.SC_IGNORED_APPS -> {
                    onPlaySound(UiSoundEvent.OPEN_MODAL)
                    showIgnoredAppsDialog = true
                }
                AegisSettingsNav.SC_RESET -> {
                    onPlaySound(UiSoundEvent.POP)
                    onUpdateConfig { it.resetGlobalShortcuts() }
                }
                AegisSettingsNav.APP_ACCENT_DYNAMIC -> {
                    onPlaySound(UiSoundEvent.SELECT)
                    onUpdateConfig { it.copy(accentPalette = CocoonAccentPalette.DYNAMIC) }
                }
                AegisSettingsNav.APP_SFX_TOGGLE -> {
                    onPlaySound(if (!config.uiSoundsEnabled) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
                    onUpdateConfig { it.copy(uiSoundsEnabled = !it.uiSoundsEnabled) }
                }
                AegisSettingsNav.APP_SFX_TEST -> onPreviewSoundPack(config.soundPackId)
                else -> when {
                    nodeId.startsWith(AegisSettingsNav.GEN_LANG_PREFIX) -> {
                        val nextLang = AppLanguage.fromId(nodeId.removePrefix(AegisSettingsNav.GEN_LANG_PREFIX))
                        onPlaySound(UiSoundEvent.SELECT)
                        onChangeLanguage(nextLang)
                    }
                    nodeId.startsWith(AegisSettingsNav.GEN_MUSIC_PREFIX) -> {
                        val pkg = nodeId.removePrefix(AegisSettingsNav.GEN_MUSIC_PREFIX)
                        onPlaySound(UiSoundEvent.SELECT)
                        onUpdateConfig { it.copy(preferredMusicPackage = pkg) }
                    }
                    nodeId.startsWith(AegisSettingsNav.CTL_MODE_PREFIX) -> {
                        val mode = HomeActivationMode.fromId(nodeId.removePrefix(AegisSettingsNav.CTL_MODE_PREFIX))
                        onPlaySound(UiSoundEvent.SELECT)
                        onUpdateConfig { it.copy(activationMode = mode) }
                    }
                    nodeId.startsWith(AegisSettingsNav.CTL_STEP_PREFIX) -> {
                        val step = nodeId.removePrefix(AegisSettingsNav.CTL_STEP_PREFIX).toIntOrNull() ?: 5
                        onPlaySound(UiSoundEvent.SELECT)
                        onUpdateConfig { it.copy(stepPercent = step) }
                    }
                    nodeId.startsWith(AegisSettingsNav.CTL_PAIR_PREFIX) -> {
                        val rest = nodeId.removePrefix(AegisSettingsNav.CTL_PAIR_PREFIX)
                        val sep = rest.indexOf('_')
                        if (sep > 0) {
                            val fn = PairAssignableFunction.entries.firstOrNull { it.name == rest.substring(0, sep) }
                            val pair = ControlButtonPair.fromId(rest.substring(sep + 1))
                            if (fn != null && pair != null) {
                                onPlaySound(UiSoundEvent.SELECT)
                                onUpdateConfig { it.withAssignedPair(fn, pair) }
                            }
                        }
                    }
                    nodeId.startsWith(AegisSettingsNav.SC_ACTION_PREFIX) -> {
                        val act = GlobalShortcutAction.fromId(nodeId.removePrefix(AegisSettingsNav.SC_ACTION_PREFIX))
                        if (act != null) {
                            onPlaySound(UiSoundEvent.OPEN_MODAL)
                            editingShortcut = config.bindingFor(act)
                        }
                    }
                    nodeId.startsWith(AegisSettingsNav.APP_THEME_PREFIX) -> {
                        val mode = CocoonThemeMode.fromId(nodeId.removePrefix(AegisSettingsNav.APP_THEME_PREFIX))
                        onPlaySound(UiSoundEvent.SELECT)
                        onUpdateConfig { it.copy(themeMode = mode) }
                    }
                    nodeId.startsWith(AegisSettingsNav.APP_ACCENT_PREFIX) -> {
                        val acc = CocoonAccentPalette.fromId(nodeId.removePrefix(AegisSettingsNav.APP_ACCENT_PREFIX))
                        onPlaySound(UiSoundEvent.SELECT)
                        onUpdateConfig { it.copy(accentPalette = acc) }
                    }
                    nodeId.startsWith(AegisSettingsNav.APP_SFX_PACK_PREFIX) -> {
                        val packId = nodeId.removePrefix(AegisSettingsNav.APP_SFX_PACK_PREFIX)
                        onUpdateConfig { it.copy(soundPackId = packId) }
                        onPreviewSoundPack(packId)
                    }
                }
            }
        }

        DisposableEffect(Unit) {
            onDispose { onRegisterKeyHandler(null) }
        }

        onRegisterKeyHandler { event ->
            if (editingShortcut != null || showIgnoredAppsDialog) return@onRegisterKeyHandler false
            val isDown = event.action == KeyEvent.ACTION_DOWN
            if (!isDown) return@onRegisterKeyHandler false

            val keyCode = event.keyCode
            val confirmKey = if (config.swapConfirmCancel) KeyEvent.KEYCODE_BUTTON_B else KeyEvent.KEYCODE_BUTTON_A
            val cancelKey = if (config.swapConfirmCancel) KeyEvent.KEYCODE_BUTTON_A else KeyEvent.KEYCODE_BUTTON_B

            // Click-to-edit slider mode
            if (isEditingSlider && currentNodeId != null && activeGrid.isSlider(currentNodeId)) {
                return@onRegisterKeyHandler when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        adjustFocusedSlider(-1)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        adjustFocusedSlider(1)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> true
                    confirmKey, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        onPlaySound(UiSoundEvent.SELECT)
                        isEditingSlider = false
                        true
                    }
                    cancelKey, KeyEvent.KEYCODE_BACK -> {
                        onPlaySound(UiSoundEvent.BACK)
                        isEditingSlider = false
                        true
                    }
                    else -> true
                }
            }

            // Global L1/R1 (or Select/Start) tab cycling
            if (keyCode == KeyEvent.KEYCODE_BUTTON_L1 || keyCode == KeyEvent.KEYCODE_BUTTON_SELECT) {
                val tabs = AegisSettingsTab.entries
                val nextIdx = (selectedTab.ordinal - 1 + tabs.size) % tabs.size
                switchTab(tabs[nextIdx], stayInTopBar = inTopBar)
                return@onRegisterKeyHandler true
            }
            if (keyCode == KeyEvent.KEYCODE_BUTTON_R1 || keyCode == KeyEvent.KEYCODE_BUTTON_START) {
                val tabs = AegisSettingsTab.entries
                val nextIdx = (selectedTab.ordinal + 1) % tabs.size
                switchTab(tabs[nextIdx], stayInTopBar = inTopBar)
                return@onRegisterKeyHandler true
            }

            // Instant Y overlay preview
            if (keyCode == KeyEvent.KEYCODE_BUTTON_Y) {
                onPlaySound(UiSoundEvent.OPEN_OVERLAY)
                onPreviewOverlay()
                return@onRegisterKeyHandler true
            }

            // Top Bar focus navigation
            if (inTopBar) {
                return@onRegisterKeyHandler when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        val next = (topBarIndex - 1).coerceAtLeast(0)
                        if (next != topBarIndex) {
                            topBarIndex = next
                            if (next in 0..3) {
                                switchTab(AegisSettingsTab.entries[next], stayInTopBar = true)
                            } else {
                                onPlaySound(UiSoundEvent.NAVIGATE)
                            }
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        val next = (topBarIndex + 1).coerceAtMost(AegisSettingsNav.TOP_BAR_TESTER)
                        if (next != topBarIndex) {
                            topBarIndex = next
                            if (next in 0..3) {
                                switchTab(AegisSettingsTab.entries[next], stayInTopBar = true)
                            } else {
                                onPlaySound(UiSoundEvent.NAVIGATE)
                            }
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        onPlaySound(UiSoundEvent.NAVIGATE)
                        inTopBar = false
                        focusedNodeId = activeGrid.firstNodeId()
                        true
                    }
                    confirmKey, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        if (topBarIndex == AegisSettingsNav.TOP_BAR_TESTER) {
                            onPlaySound(UiSoundEvent.OPEN_OVERLAY)
                            onPreviewOverlay()
                        } else {
                            onPlaySound(UiSoundEvent.NAVIGATE)
                            inTopBar = false
                            focusedNodeId = activeGrid.firstNodeId()
                        }
                        true
                    }
                    cancelKey, KeyEvent.KEYCODE_BACK -> false
                    else -> false
                }
            }

            // Inside active tab grid
            val pos = activeGrid.posOf(currentNodeId)
            return@onRegisterKeyHandler when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    val res = activeGrid.move(pos, 0, -1)
                    onPlaySound(UiSoundEvent.NAVIGATE)
                    if (res.focusTopBar) {
                        inTopBar = true
                        topBarIndex = selectedTab.ordinal
                    } else {
                        focusedNodeId = activeGrid.nodeIdAt(res.pos)
                    }
                    true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    val res = activeGrid.move(pos, 0, 1)
                    val nextId = activeGrid.nodeIdAt(res.pos)
                    if (nextId != currentNodeId) {
                        onPlaySound(UiSoundEvent.NAVIGATE)
                        focusedNodeId = nextId
                    }
                    true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    val res = activeGrid.move(pos, -1, 0)
                    val nextId = activeGrid.nodeIdAt(res.pos)
                    if (nextId != currentNodeId) {
                        onPlaySound(UiSoundEvent.NAVIGATE)
                        focusedNodeId = nextId
                    }
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val res = activeGrid.move(pos, 1, 0)
                    val nextId = activeGrid.nodeIdAt(res.pos)
                    if (nextId != currentNodeId) {
                        onPlaySound(UiSoundEvent.NAVIGATE)
                        focusedNodeId = nextId
                    }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_X -> {
                    if (currentNodeId != null && currentNodeId.startsWith(AegisSettingsNav.SC_ACTION_PREFIX)) {
                        val act = GlobalShortcutAction.fromId(currentNodeId.removePrefix(AegisSettingsNav.SC_ACTION_PREFIX))
                        if (act != null) {
                            val b = config.bindingFor(act)
                            onPlaySound(if (!b.enabled) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
                            onUpdateConfig { it.withShortcut(b.copy(enabled = !b.enabled)) }
                        }
                        true
                    } else false
                }
                confirmKey, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    if (currentNodeId != null) activateNode(currentNodeId)
                    true
                }
                cancelKey, KeyEvent.KEYCODE_BACK -> {
                    onPlaySound(UiSoundEvent.BACK)
                    inTopBar = true
                    topBarIndex = selectedTab.ordinal
                    true
                }
                else -> false
            }
        }

        val confirmGlyph = if (config.swapConfirmCancel) "B" else "A"
        val cancelGlyph = if (config.swapConfirmCancel) "A" else "B"

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.backgroundBrush)
                .systemBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Compact Fixed Top Header: Brand (clean, no device subtitle) + Tab Switcher + Tester
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .cocoonBevelSurface(
                                    cornerRadius = 12.dp,
                                    elevation = 8.dp,
                                    backgroundBrush = palette.accentBrush
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SportsEsports,
                                contentDescription = "Aegis",
                                tint = palette.onAccent,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Aegis",
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            color = palette.textPrimary
                        )
                    }

                    // Pill Tab Bar
                    Row(
                        modifier = Modifier
                            .height(38.dp)
                            .cocoonBevelSurface(
                                cornerRadius = 999.dp,
                                elevation = 6.dp,
                                backgroundBrush = palette.panelBrush,
                                isFocused = inTopBar && topBarIndex in 0..3
                            )
                            .padding(horizontal = 4.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        AegisSettingsTab.entries.forEach { tab ->
                            val selected = tab == selectedTab
                            val focused = inTopBar && topBarIndex == tab.ordinal
                            val fg by animateColorAsState(
                                targetValue = if (selected) palette.onAccent else palette.textSecondary,
                                animationSpec = tween(150),
                                label = "settingsTabFg"
                            )
                            Box(
                                modifier = Modifier
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (selected) palette.accentBrush
                                        else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                                    )
                                    .border(
                                        width = if (focused && !selected) 1.5.dp else 0.dp,
                                        color = if (focused && !selected) palette.accentStart else Color.Transparent,
                                        shape = RoundedCornerShape(999.dp)
                                    )
                                    .clickable {
                                        topBarIndex = tab.ordinal
                                        selectedTab = tab
                                        isEditingSlider = false
                                        focusedNodeId = null
                                    }
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(tab.labelRes),
                                    fontFamily = PoppinsFamily,
                                    fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.5.sp,
                                    color = fg,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    val testerFocused = inTopBar && topBarIndex == AegisSettingsNav.TOP_BAR_TESTER
                    Box(
                        modifier = Modifier.border(
                            width = if (testerFocused) 2.dp else 0.dp,
                            color = if (testerFocused) Color.White else Color.Transparent,
                            shape = RoundedCornerShape(18.dp)
                        )
                    ) {
                        CocoonActionCard(
                            icon = Icons.Rounded.Visibility,
                            label = stringResource(R.string.settings_test_button),
                            isPrimary = true,
                            onClick = onPreviewOverlay
                        )
                    }
                }

                // Active Tab Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (selectedTab) {
                        AegisSettingsTab.GENERAL -> GeneralTabContent(
                            config = config,
                            readiness = readiness,
                            musicPlayers = musicPlayers,
                            focusedNodeId = currentNodeId,
                            onUpdateConfig = onUpdateConfig,
                            onChangeLanguage = onChangeLanguage,
                            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                            onOpenOverlayPermission = onOpenOverlayPermission,
                            onOpenUsageAccessSettings = onOpenUsageAccessSettings,
                            onOpenWriteSettings = onOpenWriteSettings,
                            onOpenStorageSettings = onOpenStorageSettings,
                            onPickCocoonFolder = onPickCocoonFolder,
                            onRequestBatteryOptimization = onRequestBatteryOptimization,
                            onOpenMediaAccessSettings = onOpenMediaAccessSettings,
                            onReplayWalkthrough = onReplayWalkthrough
                        )

                        AegisSettingsTab.CONTROLS -> ControlsTabContent(
                            config = config,
                            showTccToggle = showTccToggle,
                            focusedNodeId = currentNodeId,
                            onUpdateConfig = onUpdateConfig
                        )

                        AegisSettingsTab.SHORTCUTS -> ShortcutsTabContent(
                            config = config,
                            readiness = readiness,
                            focusedNodeId = currentNodeId,
                            onUpdateConfig = onUpdateConfig,
                            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                            onOpenIgnoredApps = {
                                onPlaySound(UiSoundEvent.OPEN_MODAL)
                                showIgnoredAppsDialog = true
                            },
                            onEditShortcut = { editingShortcut = it }
                        )

                        AegisSettingsTab.APPEARANCE -> AppearanceTabContent(
                            config = config,
                            dynamicAccent = dynamicAccent,
                            soundPacks = soundPacks,
                            focusedNodeId = currentNodeId,
                            isEditingSlider = isEditingSlider,
                            onPreviewSoundPack = onPreviewSoundPack,
                            onUpdateConfig = onUpdateConfig
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }

                // Bottom Controller Legend Pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    val hint = when {
                        isEditingSlider -> stringResource(R.string.settings_legend_slider, confirmGlyph, cancelGlyph)
                        selectedTab == AegisSettingsTab.SHORTCUTS && !inTopBar ->
                            stringResource(R.string.settings_legend_shortcuts, confirmGlyph)
                        selectedTab == AegisSettingsTab.APPEARANCE && currentNodeId != null && activeGrid.isSlider(currentNodeId) ->
                            stringResource(R.string.settings_legend_slider_hint, confirmGlyph)
                        else -> stringResource(R.string.settings_legend_default, confirmGlyph, cancelGlyph)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.panelTop.copy(alpha = 0.8f))
                            .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = hint,
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 10.sp,
                            color = if (isEditingSlider) palette.accentStart else palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            editingShortcut?.let { current ->
                ShortcutEditorDialog(
                    initial = current,
                    allBindings = config.globalShortcuts,
                    hasDualScreen = readiness.hasSecondaryDisplay,
                    swapConfirmCancel = config.swapConfirmCancel,
                    onPlaySound = onPlaySound,
                    onDismiss = { editingShortcut = null },
                    onSave = { updated ->
                        onUpdateConfig { it.withShortcut(updated) }
                        editingShortcut = null
                    }
                )
            }

            if (showIgnoredAppsDialog) {
                IgnoredAppsDialog(
                    apps = installedApps,
                    ignoredPackages = config.ignoredShortcutPackages,
                    swapConfirmCancel = config.swapConfirmCancel,
                    onPlaySound = onPlaySound,
                    onTogglePackage = { pkg ->
                        onUpdateConfig { it.toggleIgnoredShortcutPackage(pkg) }
                    },
                    onDismiss = { showIgnoredAppsDialog = false }
                )
            }
        }
    }
}

@Composable
private fun GeneralTabContent(
    config: OverlayConfig,
    readiness: SystemReadinessState,
    musicPlayers: List<DiscoveredMusicPlayer>,
    focusedNodeId: String?,
    onUpdateConfig: ((OverlayConfig) -> OverlayConfig) -> Unit,
    onChangeLanguage: (AppLanguage) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onOpenWriteSettings: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onPickCocoonFolder: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onOpenMediaAccessSettings: () -> Unit,
    onReplayWalkthrough: () -> Unit
) {
    val palette = CocoonTheme.palette
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SettingsSectionCard(
                icon = Icons.Rounded.AutoAwesome,
                title = stringResource(R.string.settings_gen_integration_title)
            ) {
                StatusRow(stringResource(R.string.settings_status_a11y), readiness.accessibilityEnabled)
                StatusRow(stringResource(R.string.settings_status_overlay), readiness.canDrawOverlays)
                StatusRow(stringResource(R.string.settings_status_usage), readiness.hasUsageStatsAccess)
                StatusRow(
                    stringResource(R.string.settings_status_write_settings),
                    readiness.canWriteSettings,
                    fallbackLabel = stringResource(R.string.common_optional)
                )
                StatusRow(
                    stringResource(R.string.settings_status_battery),
                    readiness.isIgnoringBatteryOptimizations,
                    fallbackLabel = stringResource(R.string.common_recommended)
                )
                StatusRow(
                    stringResource(R.string.settings_status_media_access),
                    readiness.hasMediaSessionAccess,
                    fallbackLabel = stringResource(R.string.common_optional)
                )
                StatusRow(
                    stringResource(R.string.settings_status_files),
                    readiness.hasAllFilesPermission,
                    fallbackLabel = stringResource(R.string.common_optional)
                )
                StatusRow(
                    stringResource(R.string.settings_status_cocoon_folder),
                    readiness.hasCocoonStorageAccess,
                    fallbackLabel = stringResource(R.string.common_optional)
                )
                if (readiness.pServerAvailable) {
                    StatusRow(stringResource(R.string.settings_status_pserver), true)
                }
                if (readiness.mappingServiceInstalled) {
                    StatusRow(
                        stringResource(R.string.settings_status_home_hook),
                        readiness.mappingConnected,
                        fallbackLabel = stringResource(R.string.settings_status_home_connecting)
                    )
                }

                Text(
                    text = stringResource(R.string.settings_cocoon_required_note),
                    style = CocoonTheme.typography.caption,
                    color = palette.textMuted
                )

                val folderLabel = when {
                    !readiness.hasAllFilesPermission -> stringResource(R.string.settings_cocoon_folder_need_files, readiness.cocoonFolderPath)
                    readiness.hasCocoonStorageAccess -> stringResource(R.string.settings_cocoon_folder_connected, readiness.cocoonFolderPath)
                    else -> stringResource(R.string.settings_cocoon_folder_missing, readiness.cocoonFolderPath)
                }
                CocoonPillBadge(
                    modifier = Modifier.fillMaxWidth(),
                    backgroundColor = palette.insetFill
                ) {
                    Text(
                        text = folderLabel,
                        style = CocoonTheme.typography.caption,
                        color = if (readiness.hasCocoonStorageAccess) palette.accentStart else palette.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!readiness.statusFeedback.isNullOrBlank()) {
                    CocoonPillBadge(
                        modifier = Modifier.fillMaxWidth(),
                        backgroundColor = palette.insetFill
                    ) {
                        Text(
                            text = readiness.statusFeedback,
                            style = CocoonTheme.typography.caption,
                            color = palette.accentStart
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SmallSettingsButton(stringResource(R.string.settings_btn_a11y), onOpenAccessibilitySettings, focusedNodeId == AegisSettingsNav.GEN_PERM_A11Y, Modifier.weight(1f))
                        SmallSettingsButton(stringResource(R.string.settings_btn_overlay), onOpenOverlayPermission, focusedNodeId == AegisSettingsNav.GEN_PERM_OVERLAY, Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SmallSettingsButton(stringResource(R.string.settings_btn_usage), onOpenUsageAccessSettings, focusedNodeId == AegisSettingsNav.GEN_PERM_USAGE, Modifier.weight(1f))
                        SmallSettingsButton(stringResource(R.string.settings_btn_write), onOpenWriteSettings, focusedNodeId == AegisSettingsNav.GEN_PERM_WRITE, Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SmallSettingsButton(stringResource(R.string.settings_btn_files), onOpenStorageSettings, focusedNodeId == AegisSettingsNav.GEN_PERM_FILES, Modifier.weight(1f))
                        SmallSettingsButton(stringResource(R.string.settings_btn_cocoon_folder), onPickCocoonFolder, focusedNodeId == AegisSettingsNav.GEN_COCOON_FOLDER, Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SmallSettingsButton(
                            label = stringResource(R.string.settings_btn_battery_short),
                            onClick = onRequestBatteryOptimization,
                            isFocused = focusedNodeId == AegisSettingsNav.GEN_PERM_BATTERY,
                            modifier = Modifier.weight(1f)
                        )
                        SmallSettingsButton(
                            label = stringResource(R.string.settings_btn_media),
                            onClick = onOpenMediaAccessSettings,
                            isFocused = focusedNodeId == AegisSettingsNav.GEN_PERM_MEDIA,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SettingsSectionCard(
                icon = Icons.Rounded.Layers,
                title = stringResource(R.string.settings_gen_experience_title)
            ) {
                Text(
                    text = stringResource(R.string.lang_section_label),
                    style = CocoonTheme.typography.caption,
                    color = palette.textMuted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val langItems = listOf(
                        AppLanguage.SYSTEM to R.string.lang_system,
                        AppLanguage.ENGLISH to R.string.lang_english,
                        AppLanguage.FRENCH to R.string.lang_french
                    )
                    langItems.forEach { (lang, resId) ->
                        SelectableChip(
                            label = stringResource(resId),
                            selected = config.appLanguage == lang,
                            isFocused = focusedNodeId == "${AegisSettingsNav.GEN_LANG_PREFIX}${lang.id}",
                            onClick = { onChangeLanguage(lang) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (musicPlayers.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_music_source_label),
                        style = CocoonTheme.typography.caption,
                        color = palette.textMuted
                    )
                    val sourceItems = listOf(
                        MusicPlayerDiscovery.AUTO_PACKAGE to stringResource(R.string.settings_music_source_auto)
                    ) + musicPlayers.map { it.packageName to it.label }
                    sourceItems.chunked(3).forEach { chunk ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            chunk.forEach { (pkgId, label) ->
                                SelectableChip(
                                    label = label,
                                    selected = config.preferredMusicPackage == pkgId,
                                    isFocused = focusedNodeId == "${AegisSettingsNav.GEN_MUSIC_PREFIX}$pkgId",
                                    onClick = { onUpdateConfig { it.copy(preferredMusicPackage = pkgId) } },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(3 - chunk.size) { Spacer(modifier = Modifier.weight(1f)) }
                        }
                    }
                }
                if (readiness.hasSecondaryDisplay) {
                    ToggleSettingRow(
                        title = stringResource(R.string.settings_dual_screen_title),
                        subtitle = stringResource(R.string.settings_dual_screen_sub),
                        checked = config.dualScreenOverlayEnabled,
                        isFocused = focusedNodeId == AegisSettingsNav.GEN_DUAL_SCREEN,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(dualScreenOverlayEnabled = v) } }
                    )
                }
                ToggleSettingRow(
                    title = stringResource(R.string.settings_confirm_home_title),
                    subtitle = stringResource(R.string.settings_confirm_home_sub),
                    checked = config.confirmOnGoHome,
                    isFocused = focusedNodeId == AegisSettingsNav.GEN_CONFIRM_HOME,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(confirmOnGoHome = v) } }
                )
                ToggleSettingRow(
                    title = stringResource(R.string.settings_confirm_quit_title),
                    subtitle = stringResource(R.string.settings_confirm_quit_sub),
                    checked = config.confirmOnQuitGame,
                    isFocused = focusedNodeId == AegisSettingsNav.GEN_CONFIRM_QUIT,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(confirmOnQuitGame = v) } }
                )

                Spacer(modifier = Modifier.height(6.dp))
                SmallSettingsButton(
                    label = stringResource(R.string.settings_replay_guide),
                    onClick = onReplayWalkthrough,
                    isFocused = focusedNodeId == AegisSettingsNav.GEN_REPLAY_GUIDE,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun ControlsTabContent(
    config: OverlayConfig,
    showTccToggle: Boolean,
    focusedNodeId: String?,
    onUpdateConfig: ((OverlayConfig) -> OverlayConfig) -> Unit
) {
    val palette = CocoonTheme.palette
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SettingsSectionCard(
                icon = Icons.Rounded.Tune,
                title = stringResource(R.string.settings_ctl_home_title)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HomeActivationMode.entries.forEach { mode ->
                        SelectableChip(
                            label = stringResource(mode.labelRes),
                            selected = config.activationMode == mode,
                            isFocused = focusedNodeId == "${AegisSettingsNav.CTL_MODE_PREFIX}${mode.id}",
                            onClick = { onUpdateConfig { it.copy(activationMode = mode) } },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text(
                    text = stringResource(config.activationMode.shortHintRes),
                    style = CocoonTheme.typography.caption,
                    color = palette.textMuted
                )

                Spacer(modifier = Modifier.height(2.dp))
                ToggleSettingRow(
                    title = stringResource(R.string.settings_ctl_launcher_title),
                    subtitle = stringResource(R.string.settings_ctl_launcher_sub),
                    checked = config.interceptOnLauncher,
                    isFocused = focusedNodeId == AegisSettingsNav.CTL_LAUNCHER,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(interceptOnLauncher = v) } }
                )
                if (showTccToggle) {
                    ToggleSettingRow(
                        title = stringResource(R.string.settings_ctl_tcc_title),
                        subtitle = stringResource(R.string.settings_ctl_tcc_sub),
                        checked = config.listenAynTccButton,
                        isFocused = focusedNodeId == AegisSettingsNav.CTL_TCC,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(listenAynTccButton = v) } }
                    )
                }
                ToggleSettingRow(
                    title = stringResource(R.string.settings_ctl_swap_ab_title),
                    subtitle = stringResource(R.string.settings_ctl_swap_ab_sub),
                    checked = config.swapConfirmCancel,
                    isFocused = focusedNodeId == AegisSettingsNav.CTL_SWAP_AB,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(swapConfirmCancel = v) } }
                )
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SettingsSectionCard(
                icon = Icons.Rounded.Gamepad,
                title = stringResource(R.string.settings_ctl_pairs_title)
            ) {
                Text(
                    text = stringResource(R.string.settings_ctl_step_label),
                    style = CocoonTheme.typography.caption,
                    color = palette.textMuted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(2, 5, 10).forEach { step ->
                        SelectableChip(
                            label = "$step%",
                            selected = config.stepPercent == step,
                            isFocused = focusedNodeId == "${AegisSettingsNav.CTL_STEP_PREFIX}$step",
                            onClick = { onUpdateConfig { it.copy(stepPercent = step) } },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_ctl_pairs_label),
                        style = CocoonTheme.typography.caption,
                        color = palette.textMuted
                    )
                    if (!config.hasDefaultButtonPairs()) {
                        val resetFocused = focusedNodeId == AegisSettingsNav.CTL_PAIR_RESET
                        Text(
                            text = stringResource(R.string.common_reset),
                            style = CocoonTheme.typography.caption,
                            color = palette.accentStart,
                            modifier = Modifier
                                .border(
                                    width = if (resetFocused) 1.5.dp else 0.dp,
                                    color = if (resetFocused) palette.accentStart else Color.Transparent,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .clickable { onUpdateConfig { it.resetButtonPairs() } }
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }

                PairAssignableFunction.entries.forEach { fn ->
                    val selectedPair = config.pairFor(fn)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(fn.labelRes),
                            style = CocoonTheme.typography.caption,
                            color = palette.textSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ControlButtonPair.entries.forEach { pair ->
                                SelectableChip(
                                    label = pair.label,
                                    selected = selectedPair == pair,
                                    isFocused = focusedNodeId == "${AegisSettingsNav.CTL_PAIR_PREFIX}${fn.name}_${pair.id}",
                                    onClick = { onUpdateConfig { it.withAssignedPair(fn, pair) } },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutsTabContent(
    config: OverlayConfig,
    readiness: SystemReadinessState,
    focusedNodeId: String?,
    onUpdateConfig: ((OverlayConfig) -> OverlayConfig) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenIgnoredApps: () -> Unit,
    onEditShortcut: (GlobalShortcutBinding) -> Unit
) {
    val palette = CocoonTheme.palette
    SettingsSectionCard(
        icon = Icons.Rounded.SportsEsports,
        title = stringResource(R.string.settings_sc_title)
    ) {
        ToggleSettingRow(
            title = stringResource(R.string.settings_sc_master_title),
            subtitle = stringResource(R.string.settings_sc_master_sub),
            checked = config.globalShortcutsEnabled,
            isFocused = focusedNodeId == AegisSettingsNav.SC_MASTER,
            onCheckedChange = { enabled ->
                onUpdateConfig { it.copy(globalShortcutsEnabled = enabled) }
            }
        )

        if (config.globalShortcutsEnabled) {
            if (!readiness.accessibilityEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.dangerStart.copy(alpha = 0.14f))
                        .border(1.dp, palette.dangerStart.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = palette.dangerStart,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_sc_a11y_banner),
                        style = CocoonTheme.typography.caption,
                        color = palette.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    SmallSettingsButton(
                        label = stringResource(R.string.common_open),
                        isFocused = focusedNodeId == AegisSettingsNav.SC_ENABLE_A11Y,
                        onClick = onOpenAccessibilitySettings
                    )
                }
            }

            val ignoredCount = config.ignoredShortcutPackages.size
            val ignoredFocused = focusedNodeId == AegisSettingsNav.SC_IGNORED_APPS
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (ignoredFocused) palette.cardTop else palette.insetFill)
                    .border(
                        width = if (ignoredFocused) 2.dp else 1.dp,
                        color = if (ignoredFocused) palette.accentStart else palette.divider,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .clickable(onClick = onOpenIgnoredApps)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Block,
                    contentDescription = null,
                    tint = palette.accentStart,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_sc_ignored_title),
                        fontFamily = PoppinsFamily,
                        fontWeight = if (ignoredFocused) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = palette.textPrimary
                    )
                    Text(
                        text = if (ignoredCount == 0) {
                            stringResource(R.string.settings_sc_ignored_none)
                        } else {
                            pluralStringResource(R.plurals.settings_sc_ignored_count, ignoredCount, ignoredCount)
                        },
                        style = CocoonTheme.typography.caption,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                CocoonPillBadge(backgroundColor = palette.pillIdleBg) {
                    Text(
                        text = if (ignoredCount == 0) stringResource(R.string.common_manage)
                        else stringResource(R.string.settings_sc_ignored_manage_count, ignoredCount),
                        style = CocoonTheme.typography.caption,
                        color = palette.accentStart
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.settings_sc_hint),
                    style = CocoonTheme.typography.caption,
                    color = palette.textMuted,
                    modifier = Modifier.weight(1f)
                )
                if (!config.hasDefaultGlobalShortcuts()) {
                    val resetFocused = focusedNodeId == AegisSettingsNav.SC_RESET
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.common_reset),
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        color = palette.accentStart,
                        modifier = Modifier
                            .border(
                                width = if (resetFocused) 1.5.dp else 0.dp,
                                color = if (resetFocused) palette.accentStart else Color.Transparent,
                                shape = RoundedCornerShape(6.dp)
                            )
                            .clickable { onUpdateConfig { it.resetGlobalShortcuts() } }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            val grouped = GlobalShortcutAction.entries
                .filter { readiness.hasSecondaryDisplay || !it.requiresDualScreen }
                .groupBy { it.categoryRes() }
            grouped.forEach { (categoryRes, actions) ->
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(categoryRes),
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    color = palette.accentStart
                )
                actions.chunked(2).forEach { pairActions ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pairActions.forEach { action ->
                            val binding = config.bindingFor(action)
                            GlobalShortcutRowCard(
                                binding = binding,
                                hasDualScreen = readiness.hasSecondaryDisplay,
                                isFocused = focusedNodeId == "${AegisSettingsNav.SC_ACTION_PREFIX}${action.id}",
                                onEdit = { onEditShortcut(binding) },
                                onToggle = { on ->
                                    onUpdateConfig { it.withShortcut(binding.copy(enabled = on)) }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pairActions.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceTabContent(
    config: OverlayConfig,
    dynamicAccent: DynamicAccentColors?,
    soundPacks: List<CocoonSoundPack>,
    focusedNodeId: String?,
    isEditingSlider: Boolean,
    onPreviewSoundPack: (String) -> Unit,
    onUpdateConfig: ((OverlayConfig) -> OverlayConfig) -> Unit
) {
    val palette = CocoonTheme.palette
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(modifier = Modifier.weight(1.15f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SettingsSectionCard(
                icon = Icons.Rounded.Palette,
                title = stringResource(R.string.settings_app_theme_title)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CocoonThemeMode.entries.forEach { mode ->
                        SelectableChip(
                            label = stringResource(mode.labelRes),
                            selected = config.themeMode == mode,
                            isFocused = focusedNodeId == "${AegisSettingsNav.APP_THEME_PREFIX}${mode.id}",
                            onClick = { onUpdateConfig { it.copy(themeMode = mode) } },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                DynamicAccentBanner(
                    selected = config.accentPalette == CocoonAccentPalette.DYNAMIC,
                    isFocused = focusedNodeId == AegisSettingsNav.APP_ACCENT_DYNAMIC,
                    dynamicAccent = dynamicAccent,
                    onClick = { onUpdateConfig { it.copy(accentPalette = CocoonAccentPalette.DYNAMIC) } }
                )

                val staticPalettes = CocoonAccentPalette.entries.filterNot { it.isDynamic }
                staticPalettes.chunked(4).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { accent ->
                            AccentSwatchChip(
                                accent = accent,
                                selected = config.accentPalette == accent,
                                isFocused = focusedNodeId == "${AegisSettingsNav.APP_ACCENT_PREFIX}${accent.id}",
                                onClick = { onUpdateConfig { it.copy(accentPalette = accent) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(4 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        Column(modifier = Modifier.weight(0.85f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SettingsSectionCard(
                icon = Icons.Rounded.Layers,
                title = stringResource(R.string.settings_app_blur_title)
            ) {
                SliderSettingRow(
                    title = stringResource(R.string.settings_app_blur_label),
                    valueLabel = if (config.blurRadiusPx == 0) stringResource(R.string.common_disabled) else "${config.blurRadiusPx} px",
                    value = config.blurRadiusPx.toFloat(),
                    valueRange = 0f..48f,
                    isFocused = focusedNodeId == AegisSettingsNav.APP_SLIDER_BLUR,
                    isEditing = focusedNodeId == AegisSettingsNav.APP_SLIDER_BLUR && isEditingSlider,
                    onValueChange = { v -> onUpdateConfig { it.copy(blurRadiusPx = v.toInt()) } }
                )
                SliderSettingRow(
                    title = stringResource(R.string.settings_app_dim_label),
                    valueLabel = "${config.dimPercent}%",
                    value = config.dimPercent.toFloat(),
                    valueRange = 10f..65f,
                    isFocused = focusedNodeId == AegisSettingsNav.APP_SLIDER_DIM,
                    isEditing = focusedNodeId == AegisSettingsNav.APP_SLIDER_DIM && isEditingSlider,
                    onValueChange = { v -> onUpdateConfig { it.copy(dimPercent = v.toInt()) } }
                )
            }

            SettingsSectionCard(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                title = stringResource(R.string.settings_app_sfx_title)
            ) {
                ToggleSettingRow(
                    title = stringResource(R.string.settings_app_sfx_toggle),
                    subtitle = stringResource(R.string.settings_app_sfx_sub),
                    checked = config.uiSoundsEnabled,
                    isFocused = focusedNodeId == AegisSettingsNav.APP_SFX_TOGGLE,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(uiSoundsEnabled = v) } }
                )
                if (soundPacks.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_app_sfx_pack),
                        style = CocoonTheme.typography.caption,
                        color = palette.textMuted
                    )
                    soundPacks.chunked(2).forEach { rowPacks ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowPacks.forEach { pack ->
                                SelectableChip(
                                    label = pack.name,
                                    selected = CocoonSoundEngine.normalizePackId(config.soundPackId) == pack.id,
                                    isFocused = focusedNodeId == "${AegisSettingsNav.APP_SFX_PACK_PREFIX}${pack.id}",
                                    onClick = {
                                        onUpdateConfig { it.copy(soundPackId = pack.id) }
                                        onPreviewSoundPack(pack.id)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowPacks.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
                SmallSettingsButton(
                    label = stringResource(R.string.settings_app_sfx_test),
                    isFocused = focusedNodeId == AegisSettingsNav.APP_SFX_TEST,
                    onClick = { onPreviewSoundPack(config.soundPackId) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    val palette = CocoonTheme.palette
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cocoonBevelSurface(
                cornerRadius = 20.dp,
                elevation = 8.dp,
                backgroundBrush = palette.panelBrush
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(palette.accentBrush),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = palette.onAccent,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = title,
                style = CocoonTheme.typography.sectionTitle,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        content()
    }
}

@Composable
private fun StatusRow(
    label: String,
    ok: Boolean,
    fallbackLabel: String? = null
) {
    val palette = CocoonTheme.palette
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = CocoonTheme.typography.body,
            color = palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = if (ok) palette.accentEnd else palette.textMuted,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (ok) stringResource(R.string.common_active)
                else (fallbackLabel ?: stringResource(R.string.common_to_enable)),
                style = CocoonTheme.typography.caption,
                color = if (ok) palette.accentStart else palette.textMuted
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isFocused: Boolean = false
) {
    val palette = CocoonTheme.palette
    val shape = RoundedCornerShape(12.dp)
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(isFocused) {
        if (isFocused) requester.bringIntoView()
    }
    Box(
        modifier = modifier
            .bringIntoViewRequester(requester)
            .height(36.dp)
            .clip(shape)
            .background(if (selected) palette.accentBrush else Brush.verticalGradient(listOf(palette.pillIdleBg, palette.insetFill)))
            .border(
                width = if (isFocused) 2.5.dp else 1.dp,
                color = when {
                    isFocused && selected -> Color.White
                    isFocused -> palette.accentStart
                    selected -> palette.accentStart
                    else -> palette.divider
                },
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = PoppinsFamily,
            fontWeight = if (selected || isFocused) FontWeight.Bold else FontWeight.Medium,
            fontSize = 11.5.sp,
            color = if (selected) palette.onAccent else palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SmallSettingsButton(
    label: String,
    onClick: () -> Unit,
    isFocused: Boolean = false,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val shape = RoundedCornerShape(11.dp)
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(isFocused) {
        if (isFocused) requester.bringIntoView()
    }
    Box(
        modifier = modifier
            .bringIntoViewRequester(requester)
            .height(34.dp)
            .clip(shape)
            .background(if (isFocused) palette.cardTop else palette.pillIdleBg)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) palette.accentStart else palette.divider,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = CocoonTheme.typography.caption,
            color = if (isFocused) palette.accentStart else palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DynamicAccentBanner(
    selected: Boolean,
    isFocused: Boolean,
    dynamicAccent: DynamicAccentColors?,
    onClick: () -> Unit
) {
    val palette = CocoonTheme.palette
    val previewStart = Color(dynamicAccent?.startArgb ?: CocoonAccentPalette.DYNAMIC.startHex.toInt())
    val previewEnd = Color(dynamicAccent?.endArgb ?: CocoonAccentPalette.DYNAMIC.endHex.toInt())
    val shape = RoundedCornerShape(14.dp)
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(isFocused) {
        if (isFocused) requester.bringIntoView()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(requester)
            .clip(shape)
            .background(if (selected || isFocused) palette.insetFill else palette.pillIdleBg)
            .border(
                width = if (isFocused || selected) 2.dp else 1.dp,
                color = when {
                    isFocused -> Color.White
                    selected -> previewEnd
                    else -> palette.divider
                },
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(previewStart, previewEnd)))
                .border(1.dp, Color(0x66FFFFFF), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = Color(dynamicAccent?.onAccentArgb ?: 0xFF101A1C.toInt()),
                modifier = Modifier.size(15.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.accent_dynamic),
                style = CocoonTheme.typography.cardTitle,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.accent_dynamic_desc),
                style = CocoonTheme.typography.caption,
                color = palette.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = previewEnd,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AccentSwatchChip(
    accent: CocoonAccentPalette,
    selected: Boolean,
    isFocused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val shape = RoundedCornerShape(13.dp)
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(isFocused) {
        if (isFocused) requester.bringIntoView()
    }
    Column(
        modifier = modifier
            .bringIntoViewRequester(requester)
            .clip(shape)
            .background(if (selected || isFocused) palette.insetFill else palette.pillIdleBg)
            .border(
                width = if (isFocused || selected) 2.dp else 1.dp,
                color = when {
                    isFocused -> Color.White
                    selected -> Color(accent.endHex)
                    else -> palette.divider
                },
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(Color(accent.startHex), Color(accent.endHex))))
                .border(1.dp, Color(0x55FFFFFF), CircleShape)
        )
        Text(
            text = accent.labelRes?.let { stringResource(it) } ?: accent.label,
            style = CocoonTheme.typography.caption,
            color = if (selected || isFocused) palette.textPrimary else palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    isFocused: Boolean = false,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = CocoonTheme.palette
    val shape = RoundedCornerShape(12.dp)
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(isFocused) {
        if (isFocused) requester.bringIntoView()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(requester)
            .clip(shape)
            .background(if (isFocused) palette.cardTop else Color.Transparent)
            .border(
                width = if (isFocused) 1.5.dp else 0.dp,
                color = if (isFocused) palette.accentStart else Color.Transparent,
                shape = shape
            )
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = if (isFocused) 8.dp else 2.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = CocoonTheme.typography.body,
                color = palette.textPrimary
            )
            Text(
                text = subtitle,
                style = CocoonTheme.typography.caption,
                color = palette.textMuted
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accentEnd,
                uncheckedThumbColor = palette.textSecondary,
                uncheckedTrackColor = palette.insetFill,
                uncheckedBorderColor = palette.divider
            )
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SliderSettingRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    isFocused: Boolean = false,
    isEditing: Boolean = false,
    onValueChange: (Float) -> Unit
) {
    val palette = CocoonTheme.palette
    val shape = RoundedCornerShape(13.dp)
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(isFocused) {
        if (isFocused) requester.bringIntoView()
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(requester)
            .clip(shape)
            .background(
                when {
                    isEditing -> palette.accentStart.copy(alpha = 0.14f)
                    isFocused -> palette.cardTop
                    else -> Color.Transparent
                }
            )
            .border(
                width = if (isEditing) 2.dp else if (isFocused) 1.5.dp else 0.dp,
                color = if (isFocused || isEditing) palette.accentStart else Color.Transparent,
                shape = shape
            )
            .padding(horizontal = if (isFocused || isEditing) 8.dp else 2.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = CocoonTheme.typography.body,
                color = if (isEditing) palette.accentStart else palette.textPrimary
            )
            CocoonPillBadge(backgroundColor = palette.insetFill) {
                Text(
                    text = if (isEditing) "◀ $valueLabel ▶" else if (isFocused) stringResource(R.string.settings_slider_edit_hint, valueLabel) else valueLabel,
                    style = CocoonTheme.typography.caption,
                    color = palette.accentStart
                )
            }
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = palette.accentStart,
                activeTrackColor = palette.accentEnd,
                inactiveTrackColor = palette.insetFill
            )
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GlobalShortcutRowCard(
    binding: GlobalShortcutBinding,
    hasDualScreen: Boolean,
    isFocused: Boolean,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val shape = RoundedCornerShape(14.dp)
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(isFocused) {
        if (isFocused) requester.bringIntoView()
    }
    Row(
        modifier = modifier
            .bringIntoViewRequester(requester)
            .clip(shape)
            .background(
                when {
                    isFocused -> palette.cardTop
                    binding.enabled -> palette.insetFill
                    else -> palette.insetFill.copy(alpha = 0.45f)
                }
            )
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = when {
                    isFocused -> palette.accentStart
                    binding.enabled -> palette.divider
                    else -> palette.divider.copy(alpha = 0.4f)
                },
                shape = shape
            )
            .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onEdit)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = stringResource(binding.action.labelRes(hasDualScreen)),
                fontFamily = PoppinsFamily,
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 11.5.sp,
                color = if (binding.enabled) palette.textPrimary else palette.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (binding.enabled) palette.pillIdleBg else Color.Transparent)
                        .border(
                            1.dp,
                            if (binding.enabled) palette.accentStart.copy(alpha = 0.65f) else palette.divider.copy(alpha = 0.5f),
                            RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = binding.comboLabel(),
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = if (binding.enabled) palette.accentStart else palette.textMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.settings_sc_edit_btn),
                        tint = if (binding.enabled) palette.accentStart.copy(alpha = 0.85f) else palette.textMuted,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(30.dp)
                .background(palette.divider.copy(alpha = 0.65f))
        )
        Switch(
            checked = binding.enabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accentEnd,
                uncheckedThumbColor = palette.textSecondary,
                uncheckedTrackColor = palette.pillIdleBg,
                uncheckedBorderColor = palette.divider
            )
        )
    }
}

@Composable
private fun ShortcutEditorDialog(
    initial: GlobalShortcutBinding,
    allBindings: List<GlobalShortcutBinding>,
    hasDualScreen: Boolean,
    swapConfirmCancel: Boolean,
    onPlaySound: (UiSoundEvent) -> Unit,
    onDismiss: () -> Unit,
    onSave: (GlobalShortcutBinding) -> Unit
) {
    val palette = CocoonTheme.palette
    var enabled by remember(initial) { mutableStateOf(initial.enabled) }
    var modifier by remember(initial) { mutableStateOf(initial.modifier) }
    var trigger by remember(initial) { mutableStateOf(initial.trigger) }
    var dRow by remember { mutableIntStateOf(1) }
    var dCol by remember(initial) { mutableIntStateOf(ShortcutModifier.entries.indexOf(initial.modifier).coerceAtLeast(0)) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: Throwable) {
        }
    }

    val conflict = allBindings.firstOrNull {
        it.action != initial.action &&
            it.enabled &&
            enabled &&
            it.modifier == modifier &&
            it.trigger == trigger
    }

    val confirmKey = if (swapConfirmCancel) KeyEvent.KEYCODE_BUTTON_B else KeyEvent.KEYCODE_BUTTON_A
    val cancelKey = if (swapConfirmCancel) KeyEvent.KEYCODE_BUTTON_A else KeyEvent.KEYCODE_BUTTON_B
    val confirmGlyph = if (swapConfirmCancel) "B" else "A"
    val cancelGlyph = if (swapConfirmCancel) "A" else "B"

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 680.dp)
                .heightIn(max = 490.dp)
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val code = keyEvent.nativeKeyEvent.keyCode
                    when (code) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            val next = AegisSettingsNav.moveDialog(dRow, dCol, 0, -1)
                            dRow = next.first; dCol = next.second
                            onPlaySound(UiSoundEvent.NAVIGATE)
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            val next = AegisSettingsNav.moveDialog(dRow, dCol, 0, 1)
                            dRow = next.first; dCol = next.second
                            onPlaySound(UiSoundEvent.NAVIGATE)
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            val next = AegisSettingsNav.moveDialog(dRow, dCol, -1, 0)
                            dRow = next.first; dCol = next.second
                            onPlaySound(UiSoundEvent.NAVIGATE)
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            val next = AegisSettingsNav.moveDialog(dRow, dCol, 1, 0)
                            dRow = next.first; dCol = next.second
                            onPlaySound(UiSoundEvent.NAVIGATE)
                            true
                        }
                        confirmKey, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            when (dRow) {
                                0 -> {
                                    enabled = !enabled
                                    onPlaySound(if (enabled) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
                                }
                                1 -> {
                                    ShortcutModifier.entries.getOrNull(dCol)?.let {
                                        modifier = it
                                        onPlaySound(UiSoundEvent.SELECT)
                                    }
                                }
                                in 2..6 -> {
                                    val idx = (dRow - 2) * 4 + dCol
                                    ShortcutTrigger.entries.getOrNull(idx)?.let {
                                        trigger = it
                                        onPlaySound(UiSoundEvent.SELECT)
                                    }
                                }
                                7 -> {
                                    if (dCol == 0) {
                                        onPlaySound(UiSoundEvent.BACK)
                                        onDismiss()
                                    } else {
                                        onPlaySound(UiSoundEvent.SELECT)
                                        onSave(initial.copy(enabled = enabled, modifier = modifier, trigger = trigger))
                                    }
                                }
                            }
                            true
                        }
                        cancelKey, KeyEvent.KEYCODE_BACK -> {
                            onPlaySound(UiSoundEvent.BACK)
                            onDismiss()
                            true
                        }
                        else -> false
                    }
                }
                .cocoonBevelSurface(
                    cornerRadius = 22.dp,
                    elevation = 20.dp,
                    backgroundBrush = palette.panelBrush
                )
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(
                        width = if (dRow == 0) 1.5.dp else 0.dp,
                        color = if (dRow == 0) palette.accentStart else Color.Transparent,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(initial.action.labelRes(hasDualScreen)),
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = palette.textPrimary
                    )
                    Text(
                        text = "${modifier.label} + ${trigger.label}",
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = palette.accentStart
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.onAccent,
                        checkedTrackColor = palette.accentEnd
                    )
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = stringResource(R.string.dialog_sc_modifier),
                    style = CocoonTheme.typography.caption,
                    color = palette.textMuted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ShortcutModifier.entries.forEachIndexed { idx, mod ->
                        KeyChoiceChip(
                            label = mod.label,
                            selected = modifier == mod,
                            isFocused = dRow == 1 && dCol == idx,
                            onClick = { modifier = mod },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.dialog_sc_trigger),
                    style = CocoonTheme.typography.caption,
                    color = palette.textMuted
                )
                ShortcutTrigger.entries.chunked(4).forEachIndexed { rIdx, rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowItems.forEachIndexed { cIdx, trig ->
                            KeyChoiceChip(
                                label = trig.label,
                                selected = trigger == trig,
                                isFocused = dRow == 2 + rIdx && dCol == cIdx,
                                onClick = { trigger = trig },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(4 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                if (conflict != null) {
                    Text(
                        text = stringResource(R.string.dialog_sc_conflict, stringResource(conflict.action.labelRes(hasDualScreen))),
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = palette.dangerStart
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SmallSettingsButton(
                    label = stringResource(R.string.common_cancel),
                    isFocused = dRow == 7 && dCol == 0,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                SelectableChip(
                    label = stringResource(R.string.common_save),
                    selected = true,
                    isFocused = dRow == 7 && dCol == 1,
                    onClick = { onSave(initial.copy(enabled = enabled, modifier = modifier, trigger = trigger)) },
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = stringResource(R.string.settings_sc_dialog_hint, confirmGlyph, cancelGlyph),
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 10.sp,
                color = palette.textMuted,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

@Composable
private fun KeyChoiceChip(
    label: String,
    selected: Boolean,
    isFocused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val shape = RoundedCornerShape(11.dp)
    Box(
        modifier = modifier
            .height(30.dp)
            .clip(shape)
            .background(
                if (selected) palette.accentBrush
                else Brush.verticalGradient(listOf(palette.pillIdleBg, palette.insetFill))
            )
            .border(
                width = if (isFocused) 2.5.dp else 1.dp,
                color = when {
                    isFocused && selected -> Color.White
                    isFocused -> palette.accentStart
                    selected -> palette.accentStart
                    else -> palette.divider
                },
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = PoppinsFamily,
            fontWeight = if (selected || isFocused) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = 11.sp,
            color = if (selected) palette.onAccent else palette.textPrimary,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun IgnoredAppsDialog(
    apps: List<InstalledAppEntry>,
    ignoredPackages: Set<String>,
    swapConfirmCancel: Boolean,
    onPlaySound: (UiSoundEvent) -> Unit,
    onTogglePackage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = CocoonTheme.palette
    val sortedApps = remember(apps) {
        apps.sortedWith(
            compareByDescending<InstalledAppEntry> { it.packageName in ignoredPackages }
                .thenBy { it.label.lowercase() }
        )
    }
    var focusedIdx by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val confirmKey = if (swapConfirmCancel) KeyEvent.KEYCODE_BUTTON_B else KeyEvent.KEYCODE_BUTTON_A
    val cancelKey = if (swapConfirmCancel) KeyEvent.KEYCODE_BUTTON_A else KeyEvent.KEYCODE_BUTTON_B
    val confirmGlyph = if (swapConfirmCancel) "B" else "A"
    val cancelGlyph = if (swapConfirmCancel) "A" else "B"

    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: Throwable) {
        }
    }

    LaunchedEffect(focusedIdx) {
        if (sortedApps.isNotEmpty() && focusedIdx in sortedApps.indices) {
            listState.animateScrollToItem(focusedIdx)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .widthIn(max = 600.dp)
                .heightIn(max = 420.dp)
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val code = keyEvent.nativeKeyEvent.keyCode
                    when (code) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (sortedApps.isNotEmpty() && focusedIdx > 0) {
                                focusedIdx -= 1
                                onPlaySound(UiSoundEvent.NAVIGATE)
                            }
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (sortedApps.isNotEmpty() && focusedIdx < sortedApps.lastIndex) {
                                focusedIdx += 1
                                onPlaySound(UiSoundEvent.NAVIGATE)
                            }
                            true
                        }
                        confirmKey, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            val app = sortedApps.getOrNull(focusedIdx)
                            if (app != null) {
                                val nextOn = app.packageName !in ignoredPackages
                                onPlaySound(if (nextOn) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
                                onTogglePackage(app.packageName)
                            }
                            true
                        }
                        cancelKey, KeyEvent.KEYCODE_BACK -> {
                            onPlaySound(UiSoundEvent.BACK)
                            onDismiss()
                            true
                        }
                        else -> false
                    }
                }
                .cocoonBevelSurface(
                    cornerRadius = 22.dp,
                    elevation = 20.dp,
                    backgroundBrush = palette.panelBrush
                )
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.dialog_ignored_title),
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = palette.textPrimary
                    )
                    Text(
                        text = stringResource(R.string.dialog_ignored_sub),
                        style = CocoonTheme.typography.caption,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                CocoonPillBadge(backgroundColor = palette.insetFill) {
                    Text(
                        text = "${ignoredPackages.size}",
                        style = CocoonTheme.typography.caption,
                        color = palette.accentStart
                    )
                }
            }

            if (sortedApps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.dialog_ignored_loading),
                        style = CocoonTheme.typography.body,
                        color = palette.textMuted
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .heightIn(max = 268.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(sortedApps, key = { _, item -> item.packageName }) { idx, item ->
                        val isIgnored = item.packageName in ignoredPackages
                        val isFocused = idx == focusedIdx
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    when {
                                        isFocused -> palette.cardTop
                                        isIgnored -> palette.accentEnd.copy(alpha = 0.12f)
                                        else -> palette.insetFill
                                    }
                                )
                                .border(
                                    width = if (isFocused) 2.dp else 1.dp,
                                    color = when {
                                        isFocused -> palette.accentStart
                                        isIgnored -> palette.accentStart.copy(alpha = 0.45f)
                                        else -> palette.divider
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    focusedIdx = idx
                                    onPlaySound(if (!isIgnored) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
                                    onTogglePackage(item.packageName)
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.label,
                                    fontFamily = PoppinsFamily,
                                    fontWeight = if (isFocused || isIgnored) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.sp,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.packageName,
                                    fontFamily = PoppinsFamily,
                                    fontSize = 9.5.sp,
                                    color = palette.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(
                                checked = isIgnored,
                                onCheckedChange = {
                                    focusedIdx = idx
                                    onPlaySound(if (it) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
                                    onTogglePackage(item.packageName)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.onAccent,
                                    checkedTrackColor = palette.accentEnd,
                                    uncheckedThumbColor = palette.textSecondary,
                                    uncheckedTrackColor = palette.pillIdleBg,
                                    uncheckedBorderColor = palette.divider
                                )
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.dialog_ignored_legend, confirmGlyph, cancelGlyph),
                    style = CocoonTheme.typography.caption,
                    color = palette.textMuted
                )
                SmallSettingsButton(
                    label = stringResource(R.string.common_close),
                    onClick = onDismiss
                )
            }
        }
    }
}
