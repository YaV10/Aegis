package com.thor.silkoverlay.ui.overlay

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
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.thor.silkoverlay.R
import com.thor.silkoverlay.cocoon.AppShortcutUiItem
import com.thor.silkoverlay.cocoon.DurationFormatter
import com.thor.silkoverlay.cocoon.RecentGameUiItem
import com.thor.silkoverlay.cocoon.RunningTaskUiItem
import com.thor.silkoverlay.music.MusicBrowseItem
import com.thor.silkoverlay.system.QuitHoldController
import com.thor.silkoverlay.ui.components.cocoonBevelSurface
import com.thor.silkoverlay.ui.theme.CocoonTheme
import com.thor.silkoverlay.ui.theme.CocoonThemeProvider
import com.thor.silkoverlay.ui.theme.PoppinsFamily

/**
 * Pure 2D grid navigation helper for the Bottom Control Hub (`Display 4`):
 * - Row 0: [0] Reprendre | [1] Accueil/Quitter | [2] Capture
 * - Row 1: [3] Écrans    | [4] Multitâche      | [5] Réglages
 * - Row 2: [6] 120/60 Hz | [7] Mode Nuit       | [8] Capture Bas
 * - Row 3: [9] Volume global (2 écrans)
 * - Row 4: [10] Luminosité globale (2 écrans)
 */
object DualScreenHubNav {
    const val IDX_RESUME = 0
    const val IDX_HOME_QUIT = 1
    const val IDX_CAPTURE_TOP = 2
    const val IDX_SWAP = 3
    const val IDX_RECENTS = 4
    const val IDX_SETTINGS = 5
    const val IDX_REFRESH_HZ = 6
    const val IDX_NIGHT_LIGHT = 7
    const val IDX_CAPTURE_BOTTOM = 8
    const val IDX_VOLUME_SLIDER = 9
    const val IDX_BRIGHTNESS_SLIDER = 10

    data class NavResult(
        val index: Int,
        val lastCol: Int,
        val focusTabBar: Boolean = false
    )

    fun isSliderIndex(index: Int): Boolean =
        index == IDX_VOLUME_SLIDER || index == IDX_BRIGHTNESS_SLIDER

    fun move(currentIndex: Int, lastCol: Int, dx: Int, dy: Int): NavResult {
        val idx = currentIndex.coerceIn(IDX_RESUME, IDX_BRIGHTNESS_SLIDER)
        val safeLastCol = lastCol.coerceIn(0, 2)

        if (dx != 0) {
            return if (idx in 0..8) {
                val row = idx / 3
                val col = idx % 3
                val nextCol = (col + dx).coerceIn(0, 2)
                NavResult(index = row * 3 + nextCol, lastCol = nextCol)
            } else {
                NavResult(index = idx, lastCol = safeLastCol)
            }
        }

        if (dy < 0) {
            return when (idx) {
                in 0..2 -> NavResult(index = idx, lastCol = idx, focusTabBar = true)
                in 3..5 -> NavResult(index = idx - 3, lastCol = idx - 3)
                in 6..8 -> NavResult(index = idx - 3, lastCol = idx - 6)
                IDX_VOLUME_SLIDER -> NavResult(index = 6 + safeLastCol, lastCol = safeLastCol)
                IDX_BRIGHTNESS_SLIDER -> NavResult(index = IDX_VOLUME_SLIDER, lastCol = safeLastCol)
                else -> NavResult(index = IDX_RESUME, lastCol = 0)
            }
        }

        if (dy > 0) {
            return when (idx) {
                in 0..2 -> NavResult(index = idx + 3, lastCol = idx)
                in 3..5 -> NavResult(index = idx + 3, lastCol = idx - 3)
                in 6..8 -> NavResult(index = IDX_VOLUME_SLIDER, lastCol = idx - 6)
                IDX_VOLUME_SLIDER -> NavResult(index = IDX_BRIGHTNESS_SLIDER, lastCol = safeLastCol)
                else -> NavResult(index = IDX_BRIGHTNESS_SLIDER, lastCol = safeLastCol)
            }
        }

        return NavResult(index = idx, lastCol = safeLastCol)
    }
}

/**
 * Top Screen (`Display 0`, 1920x1080) — Option A Cinematic Cocoon Showcase.
 * Stays clutter-free with a larger Hero card and dynamically previews focused Recent Games,
 * Pinned Apps, or Running Tasks selected on the Bottom Control Hub.
 */
@Composable
fun CocoonTopShowcaseScreen(
    state: OverlayUiState,
    onSelectTab: (OverlayTab) -> Unit,
    onResume: () -> Unit,
    onSelectExitScope: (ExitTargetScope) -> Unit,
    onConfirmExit: () -> Unit,
    onCancelExit: () -> Unit,
    onMusicTogglePlayPause: () -> Unit = {},
    onMusicPrevious: () -> Unit = {},
    onMusicNext: () -> Unit = {}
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
                            0f to palette.backdropTop.copy(alpha = (palette.backdropTop.alpha * 0.68f).coerceIn(0.24f, 0.68f)),
                            0.55f to palette.backdropTop.copy(alpha = (palette.backdropTop.alpha * 0.80f).coerceIn(0.32f, 0.78f)),
                            1f to palette.backdropBottom
                        )
                    }
                )
                .clickable(interactionSource = bgInteraction, indication = null, onClick = onResume)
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                palette.accentStart.copy(alpha = if (palette.isDark) 0.11f else 0.15f),
                                Color.Transparent
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .scale(0.96f + 0.04f * progress)
                    .padding(horizontal = 26.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                OverlayTopHeader(
                    statusLabel = when {
                        meta != null && meta.isLiveGame -> meta.platformBadge
                        !state.activeApp.isLauncher -> stringResource(R.string.ov_in_game)
                        else -> stringResource(R.string.ov_home_badge)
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

                // Large central Showcase area (~304 dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val focusedRecentGame = if (
                        state.selectedTab == OverlayTab.QUICK_LAUNCH &&
                        state.quickLaunchRow == 0 &&
                        state.recentGames.isNotEmpty()
                    ) {
                        state.recentGames.getOrNull(state.quickLaunchCol.coerceIn(0, state.recentGames.lastIndex))
                    } else null

                    val focusedPinnedApp = if (
                        state.selectedTab == OverlayTab.QUICK_LAUNCH &&
                        state.quickLaunchRow == 1 &&
                        state.quickLaunchCol < state.pinnedApps.size
                    ) {
                        state.pinnedApps.getOrNull(state.quickLaunchCol)
                    } else null

                    val focusedTask = if (
                        state.selectedTab == OverlayTab.TASK_MANAGER &&
                        !state.taskManagerInToolbar &&
                        state.runningTasks.isNotEmpty()
                    ) {
                        state.runningTasks.getOrNull(state.taskManagerIndex.coerceIn(0, state.runningTasks.lastIndex))
                    } else null

                    val cardModifier = Modifier
                        .widthIn(max = 756.dp)
                        .fillMaxWidth()
                        .height(300.dp)

                    val focusedBrowseItem = if (
                        state.selectedTab == OverlayTab.MUSIC &&
                        state.music.browseItems.isNotEmpty()
                    ) {
                        state.music.browseItems.getOrNull(
                            state.musicBrowseIndex.coerceIn(0, state.music.browseItems.lastIndex)
                        )
                    } else null

                    when {
                        state.selectedTab == OverlayTab.MUSIC -> ShowcaseMusicNowPlayingCard(
                            music = state.music,
                            artworkBitmap = state.musicArtworkBitmap,
                            focusedBrowseItem = focusedBrowseItem,
                            focusedBrowseArtwork = focusedBrowseItem?.let { state.musicBrowseArtworks[it.mediaId] },
                            modifier = cardModifier
                        )
                        focusedRecentGame != null -> ShowcaseRecentGameCard(
                            item = focusedRecentGame,
                            heroBitmap = if (state.previewGameKey == focusedRecentGame.gameKey) {
                                state.previewHeroBitmap ?: state.recentGameBitmaps[focusedRecentGame.gameKey]
                            } else {
                                state.recentGameBitmaps[focusedRecentGame.gameKey]
                            },
                            logoBitmap = if (state.previewGameKey == focusedRecentGame.gameKey) {
                                state.previewLogoBitmap
                            } else null,
                            iconBitmap = if (state.previewGameKey == focusedRecentGame.gameKey) {
                                state.previewIconBitmap ?: focusedRecentGame.fallbackPackage?.let { state.appIconBitmaps[it] }
                            } else {
                                focusedRecentGame.fallbackPackage?.let { state.appIconBitmaps[it] }
                            },
                            swapConfirmCancel = state.config.swapConfirmCancel,
                            modifier = cardModifier
                        )
                        focusedPinnedApp != null -> ShowcaseAppCard(
                            app = focusedPinnedApp,
                            iconBitmap = state.appIconBitmaps[focusedPinnedApp.packageName],
                            swapConfirmCancel = state.config.swapConfirmCancel,
                            modifier = cardModifier
                        )
                        focusedTask != null -> ShowcaseTaskCard(
                            task = focusedTask,
                            iconBitmap = state.appIconBitmaps[focusedTask.packageName],
                            ramText = stringResource(
                                R.string.hub_ram_free,
                                state.ramStatus.usedGbText,
                                state.ramStatus.totalGbText,
                                state.ramStatus.freePercent
                            ),
                            swapConfirmCancel = state.config.swapConfirmCancel,
                            modifier = cardModifier
                        )
                        else -> if (state.config.showMusicTab && state.music.hasActiveTrack) {
                            Row(
                                modifier = Modifier
                                    .widthIn(max = 768.dp)
                                    .fillMaxWidth()
                                    .height(300.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ShowcaseActiveGameCard(
                                    state = state,
                                    isCompactSplit = true,
                                    modifier = Modifier
                                        .weight(2f)
                                        .fillMaxHeight()
                                )
                                ActiveMusicMiniPanel(
                                    music = state.music,
                                    artworkBitmap = state.musicArtworkBitmap,
                                    isCompactSingleScreen = false,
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
                            ShowcaseActiveGameCard(
                                state = state,
                                isCompactSplit = false,
                                modifier = cardModifier
                            )
                        }
                    }
                }

                OverlayFooterLegend(
                    tab = state.selectedTab,
                    config = state.config,
                    canQuitApp = !state.activeApp.isLauncher || state.bottomActiveTask != null
                )
            }

            val hudKind = state.activeShoulderHudKind
            if (state.selectedTab != OverlayTab.NOW_PLAYING && hudKind != null && !state.isQuickSettingsOpen) {
                FloatingShoulderHudPill(
                    kind = hudKind,
                    percent = if (hudKind == ShoulderHudKind.VOLUME) state.volumePercent else state.brightnessPercent,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 60.dp)
                )
            }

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
private fun ShowcaseActiveGameCard(
    state: OverlayUiState,
    isCompactSplit: Boolean = false,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val meta = state.gameMeta
    val heroBitmap = state.heroBitmap
    val logoBitmap = state.logoBitmap
    val fallbackAppIcon = remember(state.activeApp.icon) {
        try {
            state.activeApp.icon?.toBitmap(width = 192, height = 192)?.asImageBitmap()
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

    HeroShowcaseFrame(
        heroBitmap = heroBitmap,
        logoBitmap = logoBitmap,
        iconBitmap = displayIcon,
        statusBadge = when {
            isLiveGame -> stringResource(R.string.ov_badge_now_playing)
            isLastPlayedPreview -> stringResource(R.string.ov_badge_last_played)
            else -> null
        },
        statusDotActive = isLiveGame,
        platformBadge = platformBadge,
        title = titleText,
        subtitle = subtitleText,
        isCompactSplit = isCompactSplit,
        modifier = modifier
    ) { hasHero ->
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

@Composable
private fun ShowcaseRecentGameCard(
    item: RecentGameUiItem,
    heroBitmap: ImageBitmap?,
    logoBitmap: ImageBitmap?,
    iconBitmap: ImageBitmap?,
    swapConfirmCancel: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val confirmGlyph = if (swapConfirmCancel) "B" else "A"
    HeroShowcaseFrame(
        heroBitmap = heroBitmap,
        logoBitmap = logoBitmap,
        iconBitmap = iconBitmap,
        statusBadge = stringResource(R.string.ov_badge_recent_game),
        statusDotActive = true,
        platformBadge = item.platformBadge,
        title = item.title,
        subtitle = item.subtitle,
        modifier = modifier
    ) { hasHero ->
        if (item.totalPlaytimeMs > 0L) {
            HeroPlaytimePill(
                icon = Icons.Rounded.History,
                label = stringResource(R.string.ov_total_time),
                value = DurationFormatter.formatTotal(item.totalPlaytimeMs),
                accentTint = palette.accentEnd,
                onDarkHero = hasHero
            )
        }
        HeroPlaytimePill(
            icon = Icons.Rounded.PlayArrow,
            label = stringResource(R.string.hub_launch),
            value = stringResource(R.string.ov_launch_top_bottom_short, confirmGlyph),
            accentTint = palette.accentStart,
            onDarkHero = hasHero
        )
    }
}

@Composable
private fun HeroShowcaseFrame(
    heroBitmap: ImageBitmap?,
    logoBitmap: ImageBitmap?,
    iconBitmap: ImageBitmap?,
    statusBadge: String?,
    statusDotActive: Boolean,
    platformBadge: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    isCompactSplit: Boolean = false,
    pills: @Composable (hasHero: Boolean) -> Unit
) {
    val palette = CocoonTheme.palette
    val hasHero = heroBitmap != null
    val textOnHero = if (hasHero) Color(0xFFFAFAFA) else palette.textPrimary
    val mutedOnHero = if (hasHero) Color(0xCCFAFAFA) else palette.textMuted
    val cardInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .cocoonBevelSurface(
                cornerRadius = 26.dp,
                elevation = 18.dp,
                backgroundBrush = palette.panelBrush,
                highlightOverride = if (hasHero) Color(0x55FFFFFF) else null,
                shadowOverride = Color(0xAA0A0A0C)
            )
            .clickable(interactionSource = cardInteraction, indication = null, onClick = {})
    ) {
        if (heroBitmap != null) {
            Image(
                bitmap = heroBitmap,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to Color(0xEB0C0E12),
                            0.42f to Color(0xB80E1015),
                            0.74f to Color(0x47101218),
                            1f to Color(0x1F101218)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x280B0D11),
                            0.45f to Color.Transparent,
                            1f to Color(0xD40A0C10)
                        )
                    )
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to palette.accentEnd.copy(alpha = if (palette.isDark) 0.18f else 0.20f),
                            0.65f to Color.Transparent
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (statusBadge != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x99101217))
                            .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(999.dp))
                            .padding(horizontal = 11.dp, vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (statusDotActive) palette.accentStart else Color(0xCCFFFFFF))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = statusBadge,
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                letterSpacing = 0.6.sp,
                                color = Color(0xFFFAFAFA)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (hasHero) Color(0x80101217) else palette.pillIdleBg)
                        .border(1.dp, if (hasHero) Color(0x2EFFFFFF) else palette.divider, RoundedCornerShape(999.dp))
                        .padding(horizontal = 11.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = platformBadge,
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        color = if (hasHero) Color(0xFFFAFAFA) else palette.accentStart,
                        maxLines = 1
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(if (isCompactSplit) 0.94f else 0.76f)
            ) {
                if (logoBitmap != null) {
                    Image(
                        bitmap = logoBitmap,
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.CenterStart,
                        modifier = Modifier
                            .heightIn(max = if (isCompactSplit) 62.dp else 76.dp)
                            .widthIn(max = if (isCompactSplit) 240.dp else 310.dp)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .cocoonBevelSurface(
                                cornerRadius = 14.dp,
                                elevation = 8.dp,
                                backgroundBrush = if (iconBitmap == null) palette.accentBrush else palette.cardBrush
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (iconBitmap != null) {
                            Image(
                                bitmap = iconBitmap,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(14.dp))
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.SportsEsports,
                                contentDescription = null,
                                tint = palette.onAccent,
                                modifier = Modifier.size(25.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = title,
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (logoBitmap != null) 18.sp else 24.sp,
                            lineHeight = if (logoBitmap != null) 22.sp else 28.sp,
                            color = textOnHero,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            style = CocoonTheme.typography.body,
                            color = mutedOnHero,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pills(hasHero)
            }
        }
    }
}

@Composable
private fun ShowcaseAppCard(
    app: AppShortcutUiItem,
    iconBitmap: ImageBitmap?,
    swapConfirmCancel: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val confirmGlyph = if (swapConfirmCancel) "B" else "A"
    Box(
        modifier = modifier.cocoonBevelSurface(
            cornerRadius = 26.dp,
            elevation = 18.dp,
            backgroundBrush = palette.panelBrush
        ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        listOf(palette.accentStart.copy(alpha = 0.14f), Color.Transparent)
                    )
                )
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .cocoonBevelSurface(cornerRadius = 22.dp, elevation = 12.dp, backgroundBrush = palette.cardBrush),
                contentAlignment = Alignment.Center
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = app.label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(22.dp))
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Apps,
                        contentDescription = app.label,
                        tint = palette.accentStart,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
            Text(
                text = app.label,
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                color = palette.textPrimary
            )
            Text(
                text = app.packageName,
                style = CocoonTheme.typography.caption,
                color = palette.textMuted
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HeroPlaytimePill(
                    icon = Icons.Rounded.PlayArrow,
                    label = stringResource(R.string.common_open),
                    value = stringResource(R.string.ov_launch_top_bottom_full, confirmGlyph),
                    accentTint = palette.accentStart,
                    onDarkHero = false
                )
            }
        }
    }
}

@Composable
private fun ShowcaseTaskCard(
    task: RunningTaskUiItem,
    iconBitmap: ImageBitmap?,
    ramText: String,
    swapConfirmCancel: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val confirmGlyph = if (swapConfirmCancel) "B" else "A"
    val screenLabel = if (task.displayId == 0) stringResource(R.string.ov_top_screen) else stringResource(R.string.ov_bottom_screen)
    Box(
        modifier = modifier.cocoonBevelSurface(
            cornerRadius = 26.dp,
            elevation = 18.dp,
            backgroundBrush = palette.panelBrush
        ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .cocoonBevelSurface(cornerRadius = 20.dp, elevation = 10.dp, backgroundBrush = palette.cardBrush),
                    contentAlignment = Alignment.Center
                ) {
                    if (iconBitmap != null) {
                        Image(
                            bitmap = iconBitmap,
                            contentDescription = task.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(20.dp))
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Layers,
                            contentDescription = null,
                            tint = palette.accentStart,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = task.title,
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        color = palette.textPrimary
                    )
                    Text(
                        text = task.subtitle,
                        style = CocoonTheme.typography.body,
                        color = palette.textMuted
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HeroPlaytimePill(
                            icon = Icons.Rounded.Layers,
                            label = stringResource(R.string.hub_label_screen),
                            value = screenLabel,
                            accentTint = palette.accentStart,
                            onDarkHero = false
                        )
                        HeroPlaytimePill(
                            icon = Icons.Rounded.Memory,
                            label = stringResource(R.string.hub_label_ram),
                            value = ramText,
                            accentTint = palette.accentEnd,
                            onDarkHero = false
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.hub_task_footer, confirmGlyph),
                style = CocoonTheme.typography.caption,
                color = palette.textSecondary
            )
        }
    }
}

/**
 * Bottom Screen (`Display 4`, 1240x1080 ≈ 538x468 dp) — Option A Interactive Control Hub.
 * 100% navigable by BOTH controller (D-Pad/Stick/A/B/X/Y/L1/R1/L2/R2/L3/R3/Select/Start) AND touch.
 */
@Composable
fun CocoonBottomHubScreen(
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
        val confirmGlyph = if (state.config.swapConfirmCancel) "B" else "A"
        val cancelGlyph = if (state.config.swapConfirmCancel) "A" else "B"
        val modalOpen = state.isQuickSettingsOpen || state.pendingExitConfirmation != null || state.isAppPickerOpen

        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(progress)
                .background(
                    Brush.verticalGradient(
                        0f to palette.backdropTop.copy(alpha = (palette.backdropTop.alpha * 0.78f).coerceIn(0.35f, 0.80f)),
                        1f to palette.backdropBottom
                    )
                )
                .clickable(interactionSource = bgInteraction, indication = null, onClick = onResume)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .scale(0.97f + 0.03f * progress)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                CocoonTopTabSwitcher(
                    selectedTab = state.selectedTab,
                    isFocused = state.isTabBarFocused,
                    taskCount = state.runningTasks.size,
                    compactLabel = true,
                    isMusicPlaying = state.music.isPlaying,
                    visibleTabs = state.config.enabledOverlayTabs(),
                    onSelectTab = onSelectTab
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when (state.selectedTab) {
                        OverlayTab.NOW_PLAYING -> BottomControlsGridBody(
                            state = state,
                            modalOpen = modalOpen,
                            confirmGlyph = confirmGlyph,
                            onResume = onResume,
                            onHomeQuitPressStart = onHomeQuitPressStart,
                            onHomeQuitPressEnd = onHomeQuitPressEnd,
                            onTakeScreenshot = onTakeScreenshot,
                            onTakeBottomScreenshot = onTakeBottomScreenshot,
                            onSwapScreens = onSwapScreens,
                            onOpenAndroidRecents = onOpenAndroidRecents,
                            onOpenQuickSettings = onOpenQuickSettings,
                            onToggle120Hz = { onSetRefresh120Hz(!state.detailedHardware.is120Hz) },
                            onToggleNightLight = { onSetNightLight(!state.detailedHardware.nightLightEnabled) },
                            onStepVolume = onStepVolume,
                            onSetVolume = onSetVolume,
                            onStepBrightness = onStepBrightness,
                            onSetBrightness = onSetBrightness
                        )

                        OverlayTab.MUSIC -> MusicTabContent(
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
                            isCompactDualScreen = true,
                            modifier = Modifier.fillMaxSize()
                        )

                        OverlayTab.QUICK_LAUNCH -> QuickLaunchTabContent(
                            state = state,
                            onLaunchRecentGame = onLaunchRecentGame,
                            onLaunchApp = onLaunchApp,
                            onOpenAppPicker = onOpenAppPicker,
                            onCloseAppPicker = onCloseAppPicker,
                            onTogglePinApp = onTogglePinApp,
                            isCompactDualScreen = true,
                            modifier = Modifier.fillMaxSize()
                        )

                        OverlayTab.TASK_MANAGER -> TaskManagerTabContent(
                            state = state,
                            onSwapDisplays = onSwapScreens,
                            onOpenAndroidRecents = onOpenAndroidRecents,
                            onCloseAllTasks = onCloseAllTasks,
                            onFocusTask = onFocusTask,
                            onMoveTaskOtherDisplay = onMoveTaskOtherDisplay,
                            onCloseTask = onCloseTask,
                            isCompactDualScreen = true,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Compact bottom status/hint strip
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.panelTop.copy(alpha = 0.78f))
                        .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hintText = when {
                        state.isEditingBottomHubSlider -> stringResource(R.string.hub_hint_slider, confirmGlyph, cancelGlyph)
                        state.selectedTab == OverlayTab.NOW_PLAYING -> stringResource(R.string.hub_hint_now, confirmGlyph, cancelGlyph)
                        state.selectedTab == OverlayTab.MUSIC -> stringResource(R.string.hub_hint_music_player, confirmGlyph, cancelGlyph)
                        state.selectedTab == OverlayTab.QUICK_LAUNCH -> stringResource(R.string.hub_hint_shortcuts, confirmGlyph)
                        else -> stringResource(R.string.hub_hint_tasks, confirmGlyph)
                    }
                    Text(
                        text = hintText,
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 9.5.sp,
                        color = if (state.isEditingBottomHubSlider) palette.accentStart else palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (state.isQuickSettingsOpen) {
                DetailedSettingsModal(
                    hardware = state.detailedHardware,
                    hasBottomDisplay = state.hasBottomDisplay,
                    focusedIndex = state.quickSettingsIndex,
                    isEditingSlider = state.isEditingQuickSettingSlider,
                    swapConfirmCancel = state.config.swapConfirmCancel,
                    isCompactDualScreen = true,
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
                    onOpenFullAppSettings = onOpenFullAppSettings
                )
            }
        }
    }
}

@Composable
private fun BottomControlsGridBody(
    state: OverlayUiState,
    modalOpen: Boolean,
    confirmGlyph: String,
    onResume: () -> Unit,
    onHomeQuitPressStart: () -> Unit,
    onHomeQuitPressEnd: () -> Unit,
    onTakeScreenshot: () -> Unit,
    onTakeBottomScreenshot: () -> Unit,
    onSwapScreens: () -> Unit,
    onOpenAndroidRecents: () -> Unit,
    onOpenQuickSettings: () -> Unit,
    onToggle120Hz: () -> Unit,
    onToggleNightLight: () -> Unit,
    onStepVolume: (Int) -> Unit,
    onSetVolume: (Int) -> Unit,
    onStepBrightness: (Int) -> Unit,
    onSetBrightness: (Int) -> Unit
) {
    val palette = CocoonTheme.palette
    val volPair = state.config.volumePair
    val brightPair = state.config.brightnessPair
    val canQuit = !state.activeApp.isLauncher || state.bottomActiveTask != null
    val focusIdx = if (!state.isTabBarFocused && !modalOpen) state.bottomHubIndex else -1
    val cardInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .widthIn(max = 510.dp)
            .fillMaxSize()
            .clickable(interactionSource = cardInteraction, indication = null, onClick = {}),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
    ) {
        // Row 0: Primary actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BottomHubActionTile(
                icon = Icons.Rounded.PlayArrow,
                label = stringResource(R.string.common_resume),
                keyHint = confirmGlyph,
                isFocused = focusIdx == DualScreenHubNav.IDX_RESUME,
                isPrimary = true,
                onClick = onResume,
                modifier = Modifier.weight(1f)
            )
            BottomHubHomeQuitTile(
                canQuit = canQuit,
                isFocused = focusIdx == DualScreenHubNav.IDX_HOME_QUIT,
                isHolding = state.isHoldingQuit,
                onPressStart = onHomeQuitPressStart,
                onPressEnd = onHomeQuitPressEnd,
                modifier = Modifier.weight(1f)
            )
            BottomHubActionTile(
                icon = Icons.Rounded.PhotoCamera,
                label = stringResource(R.string.hub_capture_top),
                keyHint = "L3+R3",
                isFocused = focusIdx == DualScreenHubNav.IDX_CAPTURE_TOP,
                onClick = onTakeScreenshot,
                modifier = Modifier.weight(1f)
            )
        }

        // Row 1: Console actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BottomHubActionTile(
                icon = Icons.Rounded.SwapVert,
                label = stringResource(R.string.hub_swap_screens),
                keyHint = "L3",
                isFocused = focusIdx == DualScreenHubNav.IDX_SWAP,
                onClick = onSwapScreens,
                modifier = Modifier.weight(1f)
            )
            BottomHubActionTile(
                icon = Icons.Rounded.Layers,
                label = stringResource(R.string.hub_recents),
                keyHint = "R3",
                isFocused = focusIdx == DualScreenHubNav.IDX_RECENTS,
                onClick = onOpenAndroidRecents,
                modifier = Modifier.weight(1f)
            )
            BottomHubActionTile(
                icon = Icons.Rounded.Tune,
                label = stringResource(R.string.common_settings),
                keyHint = "X",
                isFocused = focusIdx == DualScreenHubNav.IDX_SETTINGS,
                onClick = onOpenQuickSettings,
                modifier = Modifier.weight(1f)
            )
        }

        // Row 2: Hardware quick pills (120 Hz • Mode Nuit • Capture Bas)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BottomHubQuickPill(
                icon = Icons.Rounded.Speed,
                label = if (state.detailedHardware.is120Hz) "120 Hz" else "60 Hz",
                active = state.detailedHardware.is120Hz,
                isFocused = focusIdx == DualScreenHubNav.IDX_REFRESH_HZ,
                onClick = onToggle120Hz,
                modifier = Modifier.weight(1f)
            )
            BottomHubQuickPill(
                icon = Icons.Rounded.NightlightRound,
                label = stringResource(R.string.qs_night_compact),
                active = state.detailedHardware.nightLightEnabled,
                isFocused = focusIdx == DualScreenHubNav.IDX_NIGHT_LIGHT,
                onClick = onToggleNightLight,
                modifier = Modifier.weight(1f)
            )
            BottomHubQuickPill(
                icon = Icons.Rounded.PhotoCamera,
                label = stringResource(R.string.hub_capture_bottom),
                active = false,
                isFocused = focusIdx == DualScreenHubNav.IDX_CAPTURE_BOTTOM,
                onClick = onTakeBottomScreenshot,
                modifier = Modifier.weight(1f)
            )
        }

        // Row 3 & 4: Global Volume & Brightness sliders (both displays)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .cocoonBevelSurface(
                    cornerRadius = 22.dp,
                    elevation = 12.dp,
                    backgroundBrush = palette.panelBrush
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val volIcon = when {
                state.volumePercent <= 0 -> Icons.AutoMirrored.Rounded.VolumeMute
                state.volumePercent < 50 -> Icons.AutoMirrored.Rounded.VolumeDown
                else -> Icons.AutoMirrored.Rounded.VolumeUp
            }
            HubSliderContainer(
                isFocused = focusIdx == DualScreenHubNav.IDX_VOLUME_SLIDER,
                isEditing = focusIdx == DualScreenHubNav.IDX_VOLUME_SLIDER && state.isEditingBottomHubSlider,
                label = stringResource(R.string.hub_global_volume),
                confirmGlyph = confirmGlyph
            ) {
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
            }

            val brightIcon = when {
                state.brightnessPercent < 30 -> Icons.Rounded.BrightnessLow
                state.brightnessPercent < 70 -> Icons.Rounded.BrightnessMedium
                else -> Icons.Rounded.BrightnessHigh
            }
            HubSliderContainer(
                isFocused = focusIdx == DualScreenHubNav.IDX_BRIGHTNESS_SLIDER,
                isEditing = focusIdx == DualScreenHubNav.IDX_BRIGHTNESS_SLIDER && state.isEditingBottomHubSlider,
                label = stringResource(R.string.hub_global_brightness),
                confirmGlyph = confirmGlyph
            ) {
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
}

@Composable
private fun BottomHubActionTile(
    icon: ImageVector,
    label: String,
    keyHint: String?,
    isFocused: Boolean,
    isPrimary: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val bgBrush = if (isPrimary) palette.accentBrush else palette.cardBrush
    val fg = if (isPrimary) palette.onAccent else palette.textPrimary
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .height(78.dp)
            .cocoonBevelSurface(
                cornerRadius = 20.dp,
                elevation = if (isFocused || isPrimary) 10.dp else 5.dp,
                backgroundBrush = bgBrush,
                isFocused = isFocused,
                highlightOverride = if (isPrimary) Color(0x70FFFFFF) else null
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        if (!keyHint.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 6.dp)
                    .height(17.dp)
                    .widthIn(min = 17.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isPrimary) Color(0x2E000000) else palette.keyGlyphBg)
                    .border(0.75.dp, Color(0x33FFFFFF), RoundedCornerShape(999.dp))
                    .padding(horizontal = if (keyHint.length > 1) 5.dp else 0.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = keyHint,
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 8.sp,
                    color = fg,
                    maxLines = 1
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(25.dp)
            )
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = label,
                fontFamily = PoppinsFamily,
                fontWeight = if (isFocused || isPrimary) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 10.5.sp,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BottomHubHomeQuitTile(
    canQuit: Boolean,
    isFocused: Boolean,
    isHolding: Boolean,
    onPressStart: () -> Unit,
    onPressEnd: () -> Unit,
    modifier: Modifier = Modifier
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
            holdProgress.animateTo(0f, tween(150, easing = FastOutSlowInEasing))
        }
    }

    val p = holdProgress.value
    val showQuitVisual = canQuit && (isHolding || p > 0.16f)
    val tileScale by animateFloatAsState(
        targetValue = if (isHolding && canQuit) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessHigh),
        label = "hubHomeQuitScale"
    )
    val fg = when {
        p > 0.48f && canQuit -> Color.White
        showQuitVisual -> palette.dangerStart
        else -> palette.textPrimary
    }

    Box(
        modifier = modifier
            .scale(tileScale)
            .height(78.dp)
            .cocoonBevelSurface(
                cornerRadius = 20.dp,
                elevation = if (isFocused || isHolding) 10.dp else 5.dp,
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
                        cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx()),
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
                .padding(top = 6.dp, end = 6.dp)
                .size(17.dp)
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
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = if (showQuitVisual) Icons.Rounded.PowerSettingsNew else Icons.Rounded.Home,
                contentDescription = stringResource(if (showQuitVisual) R.string.common_quit else R.string.common_home),
                tint = fg,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = stringResource(if (showQuitVisual) R.string.hub_quitting else R.string.common_home),
                fontFamily = PoppinsFamily,
                fontWeight = if (isFocused || isHolding) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 10.5.sp,
                color = fg,
                maxLines = 1
            )
            if (canQuit && !showQuitVisual) {
                Text(
                    text = stringResource(R.string.hub_hold_to_quit),
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 7.5.sp,
                    color = palette.textMuted,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun BottomHubQuickPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    isFocused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val fg by animateColorAsState(
        targetValue = if (active) palette.onAccent else palette.textPrimary,
        label = "quickPillFg"
    )
    Row(
        modifier = modifier
            .height(44.dp)
            .cocoonBevelSurface(
                cornerRadius = 15.dp,
                elevation = if (isFocused || active) 8.dp else 4.dp,
                backgroundBrush = if (active) palette.accentBrush else palette.cardBrush,
                isFocused = isFocused
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) palette.onAccent else if (isFocused) palette.accentStart else palette.textSecondary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            fontFamily = PoppinsFamily,
            fontWeight = if (active || isFocused) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = 10.5.sp,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
private fun HubSliderContainer(
    isFocused: Boolean,
    isEditing: Boolean,
    label: String,
    confirmGlyph: String,
    content: @Composable () -> Unit
) {
    val palette = CocoonTheme.palette
    val shape = RoundedCornerShape(14.dp)
    val bg = when {
        isFocused && isEditing -> palette.accentStart.copy(alpha = 0.14f)
        isFocused -> palette.cardTop
        else -> Color.Transparent
    }
    val borderColor = when {
        isFocused -> palette.accentStart
        else -> Color.Transparent
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(if (isEditing) 2.dp else if (isFocused) 1.5.dp else 0.dp, borderColor, shape)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontFamily = PoppinsFamily,
                fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 9.5.sp,
                color = if (isFocused) palette.accentStart else palette.textMuted
            )
            if (isFocused) {
                Text(
                    text = if (isEditing) stringResource(R.string.ov_slider_adjust) else stringResource(R.string.ov_slider_edit, confirmGlyph),
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.sp,
                    color = palette.accentStart
                )
            }
        }
        content()
    }
}
