package com.thor.silkoverlay.ui.overlay

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import com.thor.silkoverlay.R
import com.thor.silkoverlay.cocoon.AppShortcutUiItem
import com.thor.silkoverlay.cocoon.DurationFormatter
import com.thor.silkoverlay.cocoon.RamStatusInfo
import com.thor.silkoverlay.cocoon.RecentGameUiItem
import com.thor.silkoverlay.cocoon.RunningTaskUiItem
import com.thor.silkoverlay.ui.components.cocoonBevelSurface
import com.thor.silkoverlay.ui.theme.CocoonTheme
import com.thor.silkoverlay.ui.theme.PoppinsFamily

enum class OverlayTab(val label: String, @StringRes val labelRes: Int) {
    NOW_PLAYING("En cours", R.string.ov_tab_now),
    MUSIC("Musique", R.string.ov_tab_music),
    QUICK_LAUNCH("Raccourcis", R.string.ov_tab_shortcuts),
    TASK_MANAGER("Tâches", R.string.ov_tab_tasks)
}

enum class ShoulderHudKind {
    VOLUME,
    BRIGHTNESS
}

@Composable
fun CocoonTopTabSwitcher(
    selectedTab: OverlayTab,
    isFocused: Boolean,
    taskCount: Int,
    onSelectTab: (OverlayTab) -> Unit,
    modifier: Modifier = Modifier,
    compactLabel: Boolean = false,
    isMusicPlaying: Boolean = false,
    visibleTabs: List<OverlayTab> = OverlayTab.entries
) {
    if (visibleTabs.size <= 1) return
    val palette = CocoonTheme.palette
    Row(
        modifier = modifier
            .height(36.dp)
            .cocoonBevelSurface(
                cornerRadius = 999.dp,
                elevation = 6.dp,
                backgroundBrush = palette.panelBrush,
                isFocused = isFocused
            )
            .padding(horizontal = 4.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        visibleTabs.forEach { tab ->
            val selected = tab == selectedTab
            val textColor by animateColorAsState(
                targetValue = if (selected) palette.onAccent else palette.textSecondary,
                animationSpec = tween(160),
                label = "tabFg"
            )
            val baseLabel = if (compactLabel && tab == OverlayTab.NOW_PLAYING) {
                stringResource(R.string.settings_tab_controls)
            } else {
                stringResource(tab.labelRes)
            }
            val displayLabel = if (tab == OverlayTab.TASK_MANAGER && taskCount > 0) {
                "$baseLabel ($taskCount)"
            } else {
                baseLabel
            }
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (selected) palette.accentBrush
                        else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                    )
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = { onSelectTab(tab) }
                    )
                    .padding(horizontal = if (compactLabel) 9.dp else 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (tab == OverlayTab.MUSIC && isMusicPlaying) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (selected) palette.onAccent else palette.accentStart)
                        )
                    }
                    Text(
                        text = displayLabel,
                        fontFamily = PoppinsFamily,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = if (compactLabel) 10.5.sp else 11.sp,
                        color = textColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun FloatingShoulderHudPill(
    kind: ShoulderHudKind,
    percent: Int,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val icon = when (kind) {
        ShoulderHudKind.VOLUME -> when {
            percent <= 0 -> Icons.AutoMirrored.Rounded.VolumeMute
            percent < 50 -> Icons.AutoMirrored.Rounded.VolumeDown
            else -> Icons.AutoMirrored.Rounded.VolumeUp
        }
        ShoulderHudKind.BRIGHTNESS -> when {
            percent < 30 -> Icons.Rounded.BrightnessLow
            percent < 70 -> Icons.Rounded.BrightnessMedium
            else -> Icons.Rounded.BrightnessHigh
        }
    }
    val label = if (kind == ShoulderHudKind.VOLUME) stringResource(R.string.pair_volume) else stringResource(R.string.pair_brightness)
    val clamped = percent.coerceIn(0, 100)

    Row(
        modifier = modifier
            .cocoonBevelSurface(
                cornerRadius = 999.dp,
                elevation = 12.dp,
                backgroundBrush = palette.panelBrush,
                isFocused = true
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = palette.accentStart,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = CocoonTheme.typography.caption,
            color = palette.textPrimary
        )
        Box(
            modifier = Modifier
                .width(120.dp)
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(palette.insetFill)
        ) {
            if (clamped > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(clamped / 100f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.accentBrush)
                )
            }
        }
        Text(
            text = "$clamped%",
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = palette.textPrimary
        )
    }
}

@Composable
fun QuickLaunchTabContent(
    state: OverlayUiState,
    onLaunchRecentGame: (RecentGameUiItem, Int) -> Unit,
    onLaunchApp: (String, Int) -> Unit,
    onOpenAppPicker: () -> Unit,
    onCloseAppPicker: () -> Unit,
    onTogglePinApp: (String) -> Unit,
    modifier: Modifier = Modifier,
    isCompactDualScreen: Boolean = false
) {
    val palette = CocoonTheme.palette
    val bgInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(interactionSource = bgInteraction, indication = null, onClick = {}),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = if (isCompactDualScreen) 512.dp else 784.dp)
                .fillMaxSize()
                .padding(vertical = if (isCompactDualScreen) 6.dp else 8.dp),
            verticalArrangement = Arrangement.Center
        ) {
            // Section 1: Jeux récents
            SectionHeaderRow(
                icon = Icons.Rounded.History,
                title = stringResource(R.string.ov_recent_games_title),
                badgeText = if (state.recentGames.isNotEmpty()) "${state.recentGames.size}" else null
            )
            Spacer(modifier = Modifier.height(8.dp))

            val recentListState = rememberLazyListState()
            LaunchedEffect(state.quickLaunchRow, state.quickLaunchCol, state.isTabBarFocused, state.isAppPickerOpen) {
                if (!state.isTabBarFocused && !state.isAppPickerOpen && state.quickLaunchRow == 0 && state.recentGames.isNotEmpty()) {
                    val idx = state.quickLaunchCol.coerceIn(0, state.recentGames.lastIndex)
                    recentListState.animateScrollToItem(idx)
                }
            }

            if (state.recentGames.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(126.dp)
                        .cocoonBevelSurface(
                            cornerRadius = 20.dp,
                            elevation = 6.dp,
                            backgroundBrush = palette.panelBrush
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.ov_recent_games_empty),
                        style = CocoonTheme.typography.body,
                        color = palette.textMuted
                    )
                }
            } else {
                LazyRow(
                    state = recentListState,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    itemsIndexed(state.recentGames, key = { _, item -> item.gameKey }) { index, item ->
                        val focused = !state.isTabBarFocused && !state.isAppPickerOpen &&
                            state.quickLaunchRow == 0 && state.quickLaunchCol == index
                        val heroBitmap = state.recentGameBitmaps[item.gameKey]
                        val fallbackIcon = item.fallbackPackage?.let { state.appIconBitmaps[it] }
                        RecentGameCard(
                            item = item,
                            heroBitmap = heroBitmap,
                            fallbackIcon = fallbackIcon,
                            isFocused = focused,
                            compact = isCompactDualScreen,
                            onClick = { onLaunchRecentGame(item, 0) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (isCompactDualScreen) 14.dp else 18.dp))

            // Section 2: Raccourcis d'applications
            SectionHeaderRow(
                icon = Icons.Rounded.Apps,
                title = stringResource(R.string.tab_app_shortcuts),
                badgeText = stringResource(if (state.hasBottomDisplay) R.string.tab_app_shortcuts_dual else R.string.tab_app_shortcuts_single)
            )
            Spacer(modifier = Modifier.height(8.dp))

            val appsListState = rememberLazyListState()
            val totalAppTiles = state.pinnedApps.size + 1 // +1 for "+ Gérer"
            LaunchedEffect(state.quickLaunchRow, state.quickLaunchCol, state.isTabBarFocused, state.isAppPickerOpen) {
                if (!state.isTabBarFocused && !state.isAppPickerOpen && state.quickLaunchRow == 1 && totalAppTiles > 0) {
                    val idx = state.quickLaunchCol.coerceIn(0, totalAppTiles - 1)
                    appsListState.animateScrollToItem(idx)
                }
            }

            LazyRow(
                state = appsListState,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(state.pinnedApps, key = { _, app -> app.packageName }) { index, app ->
                    val focused = !state.isTabBarFocused && !state.isAppPickerOpen &&
                        state.quickLaunchRow == 1 && state.quickLaunchCol == index
                    PinnedAppShortcutTile(
                        app = app,
                        iconBitmap = state.appIconBitmaps[app.packageName],
                        isFocused = focused,
                        hasBottomDisplay = state.hasBottomDisplay,
                        bottomDisplayId = state.secondaryDisplayId ?: 4,
                        compact = isCompactDualScreen,
                        onLaunchTop = { onLaunchApp(app.packageName, 0) },
                        onLaunchBottom = {
                            state.secondaryDisplayId?.let { onLaunchApp(app.packageName, it) }
                        }
                    )
                }

                item(key = "__manage_apps__") {
                    val focused = !state.isTabBarFocused && !state.isAppPickerOpen &&
                        state.quickLaunchRow == 1 && state.quickLaunchCol == state.pinnedApps.size
                    ManageAppsTile(
                        isFocused = focused,
                        compact = isCompactDualScreen,
                        onClick = onOpenAppPicker
                    )
                }
            }
        }

        // In-overlay App Picker modal
        if (state.isAppPickerOpen) {
            AppPickerModal(
                apps = state.allApps,
                iconBitmaps = state.appIconBitmaps,
                focusedIndex = state.appPickerIndex,
                isCompactDualScreen = isCompactDualScreen,
                onTogglePin = onTogglePinApp,
                onClose = onCloseAppPicker
            )
        }
    }
}

@Composable
private fun SectionHeaderRow(
    icon: ImageVector,
    title: String,
    badgeText: String? = null
) {
    val palette = CocoonTheme.palette
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = palette.accentStart,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = title,
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.5.sp,
                color = palette.textPrimary
            )
        }
        if (!badgeText.isNullOrBlank()) {
            Text(
                text = badgeText,
                style = CocoonTheme.typography.caption,
                color = palette.textMuted
            )
        }
    }
}

@Composable
private fun RecentGameCard(
    item: RecentGameUiItem,
    heroBitmap: ImageBitmap?,
    fallbackIcon: ImageBitmap?,
    isFocused: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val palette = CocoonTheme.palette
    val hasHero = heroBitmap != null
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .width(if (compact) 154.dp else 172.dp)
            .height(if (compact) 114.dp else 124.dp)
            .cocoonBevelSurface(
                cornerRadius = 18.dp,
                elevation = if (isFocused) 12.dp else 6.dp,
                backgroundBrush = palette.cardBrush,
                isFocused = isFocused,
                highlightOverride = if (hasHero) Color(0x55FFFFFF) else null
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        if (heroBitmap != null) {
            Image(
                bitmap = heroBitmap,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x330A0C10),
                            0.45f to Color(0x4D0A0C10),
                            1f to Color(0xE6090B0E)
                        )
                    )
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                palette.accentEnd.copy(alpha = 0.22f),
                                Color.Transparent
                            )
                        )
                    )
            )
            if (fallbackIcon != null) {
                Image(
                    bitmap = fallbackIcon,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(bottom = 24.dp)
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.SportsEsports,
                    contentDescription = null,
                    tint = palette.accentStart,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(bottom = 24.dp)
                        .size(34.dp)
                )
            }
        }

        // Top badges: platform + playtime
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (hasHero) Color(0xAA0C0E12) else palette.insetFill)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = item.platformBadge
                        .replace("Nintendo ", "")
                        .replace("PlayStation ", "PS"),
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 8.5.sp,
                    color = if (hasHero) Color(0xFFFAFAFA) else palette.accentStart,
                    maxLines = 1
                )
            }

            if (item.totalPlaytimeMs > 0L) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (hasHero) Color(0xAA0C0E12) else palette.insetFill)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = DurationFormatter.formatTotal(item.totalPlaytimeMs),
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 8.5.sp,
                        color = if (hasHero) Color(0xE6FAFAFA) else palette.textSecondary,
                        maxLines = 1
                    )
                }
            }
        }

        // Bottom title & emulator subtitle
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = item.title,
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                color = if (hasHero) Color(0xFFFAFAFA) else palette.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PinnedAppShortcutTile(
    app: AppShortcutUiItem,
    iconBitmap: ImageBitmap?,
    isFocused: Boolean,
    hasBottomDisplay: Boolean,
    @Suppress("UNUSED_PARAMETER") bottomDisplayId: Int,
    compact: Boolean = false,
    onLaunchTop: () -> Unit,
    onLaunchBottom: () -> Unit
) {
    val palette = CocoonTheme.palette
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .width(if (compact) 102.dp else 110.dp)
            .height(if (compact) 92.dp else 94.dp)
            .cocoonBevelSurface(
                cornerRadius = 18.dp,
                elevation = if (isFocused) 10.dp else 5.dp,
                backgroundBrush = palette.cardBrush,
                isFocused = isFocused
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onLaunchTop)
            .padding(horizontal = 8.dp, vertical = 7.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.insetFill),
                contentAlignment = Alignment.Center
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = app.label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Apps,
                        contentDescription = app.label,
                        tint = palette.accentStart,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Text(
                text = app.label,
                fontFamily = PoppinsFamily,
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 10.sp,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (hasBottomDisplay) {
                val bottomInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.pillIdleBg)
                        .border(0.75.dp, palette.divider, RoundedCornerShape(999.dp))
                        .clickable(
                            interactionSource = bottomInteraction,
                            indication = null,
                            onClick = onLaunchBottom
                        )
                        .padding(horizontal = 9.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.ov_bottom_chip),
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 8.5.sp,
                        color = palette.accentStart,
                        maxLines = 1
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun ManageAppsTile(
    isFocused: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val palette = CocoonTheme.palette
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .width(if (compact) 94.dp else 102.dp)
            .height(if (compact) 92.dp else 94.dp)
            .cocoonBevelSurface(
                cornerRadius = 18.dp,
                elevation = if (isFocused) 10.dp else 4.dp,
                backgroundBrush = palette.panelBrush,
                isFocused = isFocused
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(palette.pillIdleBg)
                .border(1.dp, palette.divider, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.ov_manage_apps_cd),
                tint = palette.accentStart,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = stringResource(R.string.ov_manage),
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.5.sp,
            color = palette.textSecondary
        )
    }
}

@Composable
private fun AppPickerModal(
    apps: List<AppShortcutUiItem>,
    iconBitmaps: Map<String, ImageBitmap>,
    focusedIndex: Int,
    isCompactDualScreen: Boolean = false,
    onTogglePin: (String) -> Unit,
    onClose: () -> Unit
) {
    val palette = CocoonTheme.palette
    val gridState = rememberLazyGridState()
    val backdropInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }

    LaunchedEffect(focusedIndex, apps.size) {
        if (apps.isNotEmpty()) {
            gridState.animateScrollToItem(focusedIndex.coerceIn(0, apps.lastIndex))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xA6000000))
            .clickable(interactionSource = backdropInteraction, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = if (isCompactDualScreen) 510.dp else 720.dp)
                .fillMaxWidth()
                .height(if (isCompactDualScreen) 372.dp else 312.dp)
                .cocoonBevelSurface(
                    cornerRadius = 24.dp,
                    elevation = 20.dp,
                    backgroundBrush = palette.panelBrush
                )
                .clickable(interactionSource = cardInteraction, indication = null, onClick = {})
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.ov_pin_apps_title, apps.count { it.isPinned }),
                    style = CocoonTheme.typography.sectionTitle,
                    color = palette.textPrimary
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.pillIdleBg)
                        .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                        .clickable(onClick = onClose)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = stringResource(R.string.ov_close_b),
                        style = CocoonTheme.typography.caption,
                        color = palette.textPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(if (isCompactDualScreen) 3 else 4),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(apps, key = { _, app -> app.packageName }) { index, app ->
                    val focused = index == focusedIndex
                    val icon = iconBitmaps[app.packageName]
                    val shape = RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier
                            .height(50.dp)
                            .clip(shape)
                            .background(
                                if (app.isPinned) palette.accentEnd.copy(alpha = 0.16f)
                                else palette.insetFill
                            )
                            .border(
                                width = if (focused) 2.dp else 1.dp,
                                color = if (focused) palette.accentStart
                                else if (app.isPinned) palette.accentEnd.copy(alpha = 0.55f)
                                else palette.divider,
                                shape = shape
                            )
                            .clickable { onTogglePin(app.packageName) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.pillIdleBg),
                            contentAlignment = Alignment.Center
                        ) {
                            if (icon != null) {
                                Image(
                                    bitmap = icon,
                                    contentDescription = app.label,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Apps,
                                    contentDescription = null,
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = app.label,
                            fontFamily = PoppinsFamily,
                            fontWeight = if (app.isPinned) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 10.5.sp,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (app.isPinned) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = stringResource(R.string.ov_pinned_cd),
                                tint = palette.accentStart,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TaskManagerTabContent(
    state: OverlayUiState,
    onSwapDisplays: () -> Unit,
    onOpenAndroidRecents: () -> Unit,
    onCloseAllTasks: () -> Unit,
    onFocusTask: (RunningTaskUiItem) -> Unit,
    onMoveTaskOtherDisplay: (RunningTaskUiItem) -> Unit,
    onCloseTask: (RunningTaskUiItem) -> Unit,
    modifier: Modifier = Modifier,
    isCompactDualScreen: Boolean = false
) {
    val palette = CocoonTheme.palette
    val bgInteraction = remember { MutableInteractionSource() }
    val ram: RamStatusInfo = state.ramStatus
    val gridState = rememberLazyGridState()

    LaunchedEffect(state.taskManagerInToolbar, state.taskManagerIndex, state.isTabBarFocused, state.runningTasks.size) {
        if (!state.isTabBarFocused && !state.taskManagerInToolbar && state.runningTasks.isNotEmpty()) {
            gridState.animateScrollToItem(state.taskManagerIndex.coerceIn(0, state.runningTasks.lastIndex))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(interactionSource = bgInteraction, indication = null, onClick = {}),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = if (isCompactDualScreen) 512.dp else 784.dp)
                .fillMaxSize()
                .padding(vertical = if (isCompactDualScreen) 6.dp else 8.dp),
            verticalArrangement = Arrangement.spacedBy(if (isCompactDualScreen) 8.dp else 10.dp)
        ) {
            val swapFocused = !state.isTabBarFocused && state.taskManagerInToolbar && state.taskManagerIndex == 0
            val recentsCol = if (state.hasBottomDisplay) 1 else 0
            val recentsFocused = !state.isTabBarFocused && state.taskManagerInToolbar && state.taskManagerIndex == recentsCol
            val closeAllCol = if (state.hasBottomDisplay) 2 else 1
            val closeAllFocused = !state.isTabBarFocused && state.taskManagerInToolbar && state.taskManagerIndex == closeAllCol
            val hasClosable = state.runningTasks.any { !it.isProtected }

            if (isCompactDualScreen) {
                // Row 1: Full-width RAM gauge
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .cocoonBevelSurface(
                            cornerRadius = 14.dp,
                            elevation = 6.dp,
                            backgroundBrush = palette.panelBrush
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = "RAM",
                        tint = palette.accentStart,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.ov_ram_usage, ram.usedGbText, ram.totalGbText),
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        color = palette.textPrimary,
                        maxLines = 1
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(7.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.insetFill)
                    ) {
                        if (ram.usedFraction > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(ram.usedFraction.coerceIn(0f, 1f))
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.accentBrush)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.ov_ram_free_pct, ram.freePercent),
                        style = CocoonTheme.typography.caption,
                        color = palette.textMuted,
                        maxLines = 1
                    )
                }

                // Row 2: 3 equal-width action pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.hasBottomDisplay) {
                        ToolbarPillButton(
                            icon = Icons.Rounded.SwapVert,
                            label = stringResource(R.string.ov_task_swap),
                            isFocused = swapFocused,
                            isPrimary = true,
                            onClick = onSwapDisplays,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    ToolbarPillButton(
                        icon = Icons.Rounded.Layers,
                        label = stringResource(R.string.ov_prompt_recents),
                        isFocused = recentsFocused,
                        onClick = onOpenAndroidRecents,
                        modifier = Modifier.weight(1f)
                    )
                    ToolbarPillButton(
                        icon = Icons.Rounded.DeleteSweep,
                        label = stringResource(R.string.ov_task_close_all),
                        isFocused = closeAllFocused,
                        isDanger = true,
                        enabled = hasClosable,
                        onClick = onCloseAllTasks,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                // Single-screen wide toolbar: RAM gauge + Swap screens + Recents + Close all
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .cocoonBevelSurface(
                                cornerRadius = 14.dp,
                                elevation = 6.dp,
                                backgroundBrush = palette.panelBrush
                            )
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Memory,
                            contentDescription = "RAM",
                            tint = palette.accentStart,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.ov_ram_usage, ram.usedGbText, ram.totalGbText),
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = palette.textPrimary,
                            maxLines = 1
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.insetFill)
                        ) {
                            if (ram.usedFraction > 0.01f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(ram.usedFraction.coerceIn(0f, 1f))
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(palette.accentBrush)
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.ov_ram_free_pct, ram.freePercent),
                            style = CocoonTheme.typography.caption,
                            color = palette.textMuted,
                            maxLines = 1
                        )
                    }

                    if (state.hasBottomDisplay) {
                        ToolbarPillButton(
                            icon = Icons.Rounded.SwapVert,
                            label = stringResource(R.string.ov_task_swap),
                            isFocused = swapFocused,
                            isPrimary = true,
                            onClick = onSwapDisplays
                        )
                    }

                    ToolbarPillButton(
                        icon = Icons.Rounded.Layers,
                        label = stringResource(R.string.ov_task_recents_r3),
                        isFocused = recentsFocused,
                        onClick = onOpenAndroidRecents
                    )

                    ToolbarPillButton(
                        icon = Icons.Rounded.DeleteSweep,
                        label = stringResource(R.string.ov_task_close_all),
                        isFocused = closeAllFocused,
                        isDanger = true,
                        enabled = hasClosable,
                        onClick = onCloseAllTasks
                    )
                }
            }

            // Running Tasks 2-column grid
            if (state.runningTasks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .cocoonBevelSurface(
                            cornerRadius = 20.dp,
                            elevation = 6.dp,
                            backgroundBrush = palette.panelBrush
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.ov_task_empty),
                        style = CocoonTheme.typography.body,
                        color = palette.textMuted
                    )
                }
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    itemsIndexed(state.runningTasks, key = { _, t -> t.taskId }) { index, task ->
                        val focused = !state.isTabBarFocused && !state.taskManagerInToolbar &&
                            state.taskManagerIndex == index
                        RunningTaskCard(
                            task = task,
                            iconBitmap = state.appIconBitmaps[task.packageName],
                            isFocused = focused,
                            hasBottomDisplay = state.hasBottomDisplay,
                            compact = isCompactDualScreen,
                            onFocus = { onFocusTask(task) },
                            onSwapScreen = { onMoveTaskOtherDisplay(task) },
                            onClose = { onCloseTask(task) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolbarPillButton(
    icon: ImageVector,
    label: String,
    isFocused: Boolean,
    isPrimary: Boolean = false,
    isDanger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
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
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .fillMaxHeight()
            .cocoonBevelSurface(
                cornerRadius = 14.dp,
                elevation = if (isFocused || isPrimary) 8.dp else 4.dp,
                backgroundBrush = bgBrush,
                isFocused = isFocused && enabled,
                isDanger = isDanger && !isPrimary
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fg,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
private fun RunningTaskCard(
    task: RunningTaskUiItem,
    iconBitmap: ImageBitmap?,
    isFocused: Boolean,
    hasBottomDisplay: Boolean,
    compact: Boolean = false,
    onFocus: () -> Unit,
    onSwapScreen: () -> Unit,
    onClose: () -> Unit
) {
    val palette = CocoonTheme.palette
    val isTopScreen = task.displayId == 0
    val screenLabel = stringResource(
        when {
            isTopScreen && compact -> R.string.ov_top_short
            isTopScreen -> R.string.ov_top_screen
            compact -> R.string.ov_bottom_short
            else -> R.string.ov_bottom_screen
        }
    )
    val interaction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) 70.dp else 74.dp)
            .cocoonBevelSurface(
                cornerRadius = 18.dp,
                elevation = if (isFocused) 10.dp else 5.dp,
                backgroundBrush = palette.cardBrush,
                isFocused = isFocused
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onFocus)
            .padding(horizontal = if (compact) 9.dp else 12.dp, vertical = if (compact) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(palette.insetFill),
            contentAlignment = Alignment.Center
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = task.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Apps,
                    contentDescription = null,
                    tint = palette.accentStart,
                    modifier = Modifier.size(21.dp)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = task.title,
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (hasBottomDisplay) {
                    Box(
                        modifier = Modifier
                            .alpha(if (task.isVisible) 1f else 0.58f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (isTopScreen) palette.accentEnd.copy(alpha = 0.22f)
                                else palette.pillIdleBg
                            )
                            .border(
                                0.75.dp,
                                if (isTopScreen) palette.accentStart.copy(alpha = 0.55f) else palette.divider,
                                RoundedCornerShape(999.dp)
                            )
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = screenLabel,
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 8.5.sp,
                            color = if (isTopScreen) palette.accentStart else palette.textSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
            Text(
                text = task.subtitle,
                style = CocoonTheme.typography.caption,
                color = palette.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (hasBottomDisplay) {
            MiniTaskIconButton(
                icon = Icons.Rounded.SwapVert,
                contentDescription = stringResource(R.string.tab_move_other_screen),
                tint = palette.accentStart,
                onClick = onSwapScreen
            )
        }

        if (!task.isProtected) {
            MiniTaskIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.ov_task_close_cd),
                tint = palette.dangerStart,
                onClick = onClose
            )
        }
    }
}

@Composable
private fun MiniTaskIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit
) {
    val palette = CocoonTheme.palette
    val shape = CircleShape
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(shape)
            .background(palette.pillIdleBg)
            .border(1.dp, palette.divider, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
    }
}
