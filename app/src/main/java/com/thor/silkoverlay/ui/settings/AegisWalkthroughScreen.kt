package com.thor.silkoverlay.ui.settings

import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thor.silkoverlay.R
import com.thor.silkoverlay.system.CocoonAccentPalette
import com.thor.silkoverlay.system.CocoonThemeMode
import com.thor.silkoverlay.system.DynamicAccentColors
import com.thor.silkoverlay.system.OverlayConfig
import com.thor.silkoverlay.system.UiSoundEvent
import com.thor.silkoverlay.ui.components.CocoonActionCard
import com.thor.silkoverlay.ui.components.CocoonPillBadge
import com.thor.silkoverlay.ui.components.cocoonBevelSurface
import com.thor.silkoverlay.ui.theme.CocoonTheme
import com.thor.silkoverlay.ui.theme.CocoonThemeProvider
import com.thor.silkoverlay.ui.theme.PoppinsFamily

@Composable
fun AegisWalkthroughScreen(
    config: OverlayConfig,
    dynamicAccent: DynamicAccentColors?,
    readiness: SystemReadinessState,
    onUpdateConfig: ((OverlayConfig) -> OverlayConfig) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onOpenUsageAccessSettings: () -> Unit = {},
    onOpenWriteSettings: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onPickCocoonFolder: () -> Unit = {},
    onRequestBatteryOptimization: () -> Unit = {},
    onOpenMediaAccessSettings: () -> Unit = {},
    onPreviewOverlay: () -> Unit,
    onRegisterKeyHandler: (((KeyEvent) -> Boolean)?) -> Unit = {},
    onPlaySound: (UiSoundEvent) -> Unit = {},
    onFinish: () -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    val totalSteps = 4
    var focusedId by remember(step) { mutableStateOf("wt_next") }

    val staticAccents = remember {
        CocoonAccentPalette.entries.filterNot { it.isDynamic || it.isCustom }
    }

    val navGrid = remember(step, readiness.hasSecondaryDisplay) {
        when (step) {
            1 -> SettingsPaneGrid(
                listOf(
                    listOf(
                        listOf("wt_skip"),
                        listOf("wt_perm_a11y", "wt_perm_overlay"),
                        listOf("wt_perm_usage", "wt_perm_write"),
                        listOf("wt_perm_files", "wt_cocoon_folder"),
                        listOf("wt_perm_battery", "wt_perm_media"),
                        listOf("wt_prev", "wt_next")
                    )
                )
            )
            3 -> SettingsPaneGrid(
                listOf(
                    buildList {
                        add(listOf("wt_skip"))
                        add(listOf("wt_preview"))
                        add(listOf("wt_theme_dark", "wt_theme_oled", "wt_theme_light"))
                        add(listOf("wt_accent_${CocoonAccentPalette.DYNAMIC.id}"))
                        staticAccents.chunked(4).forEach { row ->
                            add(row.map { "wt_accent_${it.id}" })
                        }
                        if (readiness.hasSecondaryDisplay) add(listOf("wt_dual_screen"))
                        add(listOf("wt_swap_ab"))
                        add(listOf("wt_prev", "wt_next"))
                    }
                )
            )
            else -> SettingsPaneGrid(
                listOf(
                    listOf(
                        listOf("wt_skip"),
                        if (step > 0) listOf("wt_prev", "wt_next") else listOf("wt_next")
                    )
                )
            )
        }
    }

    fun activateWalkthroughNode(id: String) {
        when (id) {
            "wt_skip" -> {
                onPlaySound(UiSoundEvent.SELECT)
                onFinish()
            }
            "wt_prev" -> if (step > 0) {
                onPlaySound(UiSoundEvent.TAB_CHANGE)
                step -= 1
            }
            "wt_next" -> {
                onPlaySound(UiSoundEvent.SELECT)
                if (step < totalSteps - 1) step += 1 else onFinish()
            }
            "wt_perm_a11y" -> onOpenAccessibilitySettings()
            "wt_perm_overlay" -> onOpenOverlayPermission()
            "wt_perm_usage" -> onOpenUsageAccessSettings()
            "wt_perm_write" -> onOpenWriteSettings()
            "wt_perm_files" -> onOpenStorageSettings()
            "wt_cocoon_folder" -> onPickCocoonFolder()
            "wt_perm_battery" -> onRequestBatteryOptimization()
            "wt_perm_media" -> onOpenMediaAccessSettings()
            "wt_preview" -> {
                onPlaySound(UiSoundEvent.OPEN_OVERLAY)
                onPreviewOverlay()
            }
            "wt_dual_screen" -> {
                onPlaySound(if (!config.dualScreenOverlayEnabled) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
                onUpdateConfig { it.copy(dualScreenOverlayEnabled = !it.dualScreenOverlayEnabled) }
            }
            "wt_swap_ab" -> {
                onPlaySound(if (!config.swapConfirmCancel) UiSoundEvent.TOGGLE_ON else UiSoundEvent.TOGGLE_OFF)
                onUpdateConfig { it.copy(swapConfirmCancel = !it.swapConfirmCancel) }
            }
            else -> when {
                id.startsWith("wt_theme_") -> {
                    val modeId = id.removePrefix("wt_theme_")
                    onPlaySound(UiSoundEvent.SELECT)
                    onUpdateConfig { it.copy(themeMode = CocoonThemeMode.fromId(modeId)) }
                }
                id.startsWith("wt_accent_") -> {
                    val accId = id.removePrefix("wt_accent_")
                    onPlaySound(UiSoundEvent.SELECT)
                    onUpdateConfig { it.copy(accentPalette = CocoonAccentPalette.fromId(accId)) }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { onRegisterKeyHandler(null) }
    }

    onRegisterKeyHandler { event ->
        if (event.action != KeyEvent.ACTION_DOWN) return@onRegisterKeyHandler false
        val confirmKey = if (config.swapConfirmCancel) KeyEvent.KEYCODE_BUTTON_B else KeyEvent.KEYCODE_BUTTON_A
        val cancelKey = if (config.swapConfirmCancel) KeyEvent.KEYCODE_BUTTON_A else KeyEvent.KEYCODE_BUTTON_B
        val pos = navGrid.posOf(focusedId)

        when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_SELECT -> {
                if (step > 0) {
                    onPlaySound(UiSoundEvent.TAB_CHANGE)
                    step -= 1
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_START -> {
                if (step < totalSteps - 1) {
                    onPlaySound(UiSoundEvent.TAB_CHANGE)
                    step += 1
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                val res = navGrid.move(pos, 0, -1)
                val nextId = navGrid.nodeIdAt(res.pos)
                if (nextId != focusedId) {
                    onPlaySound(UiSoundEvent.NAVIGATE)
                    focusedId = nextId
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                val res = navGrid.move(pos, 0, 1)
                val nextId = navGrid.nodeIdAt(res.pos)
                if (nextId != focusedId) {
                    onPlaySound(UiSoundEvent.NAVIGATE)
                    focusedId = nextId
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                val res = navGrid.move(pos, -1, 0)
                val nextId = navGrid.nodeIdAt(res.pos)
                if (nextId != focusedId) {
                    onPlaySound(UiSoundEvent.NAVIGATE)
                    focusedId = nextId
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val res = navGrid.move(pos, 1, 0)
                val nextId = navGrid.nodeIdAt(res.pos)
                if (nextId != focusedId) {
                    onPlaySound(UiSoundEvent.NAVIGATE)
                    focusedId = nextId
                }
                true
            }
            confirmKey, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                activateWalkthroughNode(focusedId)
                true
            }
            cancelKey, KeyEvent.KEYCODE_BACK -> {
                if (step > 0) {
                    onPlaySound(UiSoundEvent.BACK)
                    step -= 1
                    true
                } else {
                    false
                }
            }
            else -> false
        }
    }

    CocoonThemeProvider(
        themeMode = config.themeMode,
        accentPalette = config.accentPalette,
        dimPercent = config.dimPercent,
        dynamicAccent = dynamicAccent,
        customAccentHex = config.customAccentHex,
        surfaceMaterial = config.surfaceMaterial,
        rimHighlightPercent = config.rimHighlightPercent,
        focusCursorStyle = config.focusCursorStyle,
        cursorThicknessPercent = config.cursorThicknessPercent,
        cornerStyle = config.cornerStyle
    ) {
        val palette = CocoonTheme.palette
        val confirmGlyph = if (config.swapConfirmCancel) "B" else "A"

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.backgroundBrush)
                .systemBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.accentBrush),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SportsEsports,
                                contentDescription = "Aegis",
                                tint = palette.onAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Aegis",
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = palette.textPrimary
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(totalSteps) { idx ->
                            val active = idx == step
                            val done = idx < step
                            Box(
                                modifier = Modifier
                                    .height(7.dp)
                                    .width(if (active) 28.dp else 10.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        when {
                                            active -> palette.accentBrush
                                            done -> Brush.horizontalGradient(
                                                listOf(
                                                    palette.accentStart.copy(alpha = 0.5f),
                                                    palette.accentEnd.copy(alpha = 0.5f)
                                                )
                                            )
                                            else -> Brush.horizontalGradient(
                                                listOf(palette.pillIdleBg, palette.pillIdleBg)
                                            )
                                        }
                                    )
                                    .clickable { step = idx }
                            )
                        }
                    }

                    val skipFocused = focusedId == "wt_skip"
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.pillIdleBg)
                            .border(
                                width = if (skipFocused) 2.dp else 1.dp,
                                color = if (skipFocused) palette.accentStart else palette.divider,
                                shape = RoundedCornerShape(999.dp)
                            )
                            .clickable(onClick = onFinish)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.wt_skip),
                            fontFamily = PoppinsFamily,
                            fontWeight = if (skipFocused) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.5.sp,
                            color = if (skipFocused) palette.accentStart else palette.textSecondary
                        )
                    }
                }

                // Center step card
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 10.dp)
                        .cocoonBevelSurface(
                            cornerRadius = 24.dp,
                            elevation = 12.dp,
                            backgroundBrush = palette.panelBrush
                        )
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = step,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "walkthroughStep"
                    ) { activeStep ->
                        when (activeStep) {
                            0 -> WalkthroughWelcomeStep(hasSecondaryDisplay = readiness.hasSecondaryDisplay)
                            1 -> WalkthroughPermissionsStep(
                                readiness = readiness,
                                focusedId = focusedId,
                                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                                onOpenOverlayPermission = onOpenOverlayPermission,
                                onOpenUsageAccessSettings = onOpenUsageAccessSettings,
                                onOpenWriteSettings = onOpenWriteSettings,
                                onOpenStorageSettings = onOpenStorageSettings,
                                onPickCocoonFolder = onPickCocoonFolder,
                                onRequestBatteryOptimization = onRequestBatteryOptimization,
                                onOpenMediaAccessSettings = onOpenMediaAccessSettings
                            )
                            2 -> WalkthroughShortcutsStep()
                            else -> WalkthroughStyleStep(
                                config = config,
                                dynamicAccent = dynamicAccent,
                                hasSecondaryDisplay = readiness.hasSecondaryDisplay,
                                focusedId = focusedId,
                                staticAccents = staticAccents,
                                onUpdateConfig = onUpdateConfig,
                                onPreviewOverlay = onPreviewOverlay
                            )
                        }
                    }
                }

                // Bottom navigation bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (step > 0) {
                        val prevFocused = focusedId == "wt_prev"
                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.pillIdleBg)
                                .border(
                                    width = if (prevFocused) 2.dp else 1.dp,
                                    color = if (prevFocused) palette.accentStart else palette.divider,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { step -= 1 }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = null,
                                tint = palette.textPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.wt_prev),
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = palette.textPrimary
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(120.dp))
                    }

                    Text(
                        text = stringResource(R.string.wt_step_hint, step + 1, totalSteps, confirmGlyph),
                        style = CocoonTheme.typography.caption,
                        color = palette.textMuted
                    )

                    val nextFocused = focusedId == "wt_next"
                    Row(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.accentBrush)
                            .border(
                                width = if (nextFocused) 2.dp else 0.dp,
                                color = if (nextFocused) Color.White else Color.Transparent,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                if (step < totalSteps - 1) step += 1 else onFinish()
                            }
                            .padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (step < totalSteps - 1) stringResource(R.string.wt_next) else stringResource(R.string.wt_start),
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = palette.onAccent
                        )
                        Icon(
                            imageVector = if (step < totalSteps - 1) {
                                Icons.AutoMirrored.Rounded.ArrowForward
                            } else {
                                Icons.Rounded.CheckCircle
                            },
                            contentDescription = null,
                            tint = palette.onAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WalkthroughWelcomeStep(hasSecondaryDisplay: Boolean) {
    val palette = CocoonTheme.palette
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .cocoonBevelSurface(
                    cornerRadius = 18.dp,
                    elevation = 10.dp,
                    backgroundBrush = palette.accentBrush
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.SportsEsports,
                contentDescription = null,
                tint = palette.onAccent,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.wt_welcome_title),
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            color = palette.textPrimary
        )
        Text(
            text = stringResource(R.string.wt_welcome_sub),
            style = CocoonTheme.typography.body,
            color = palette.textMuted,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            WalkthroughFeatureCard(
                icon = Icons.Rounded.Visibility,
                title = stringResource(if (hasSecondaryDisplay) R.string.wt_feat_dual_title else R.string.wt_feat_single_title),
                desc = stringResource(if (hasSecondaryDisplay) R.string.wt_feat_dual_desc else R.string.wt_feat_single_desc),
                modifier = Modifier.weight(1f)
            )
            WalkthroughFeatureCard(
                icon = Icons.Rounded.AutoAwesome,
                title = stringResource(R.string.wt_feat_noshizuku_title),
                desc = stringResource(R.string.wt_feat_noshizuku_desc),
                modifier = Modifier.weight(1f)
            )
            WalkthroughFeatureCard(
                icon = Icons.Rounded.LibraryMusic,
                title = stringResource(R.string.wt_feat_music_title),
                desc = stringResource(R.string.wt_feat_music_desc),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun WalkthroughFeatureCard(
    icon: ImageVector,
    title: String,
    desc: String,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(palette.insetFill)
            .border(1.dp, palette.divider, RoundedCornerShape(18.dp))
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = palette.accentStart,
            modifier = Modifier.size(24.dp)
        )
        Text(
            text = title,
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 12.5.sp,
            color = palette.textPrimary,
            maxLines = 1
        )
        Text(
            text = desc,
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            color = palette.textMuted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun WalkthroughPermissionsStep(
    readiness: SystemReadinessState,
    focusedId: String,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onOpenWriteSettings: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onPickCocoonFolder: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onOpenMediaAccessSettings: () -> Unit
) {
    val palette = CocoonTheme.palette
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.wt_perms_title),
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = palette.textPrimary
            )
            Text(
                text = stringResource(R.string.wt_perms_manual_sub),
                style = CocoonTheme.typography.caption,
                color = palette.textMuted
            )
            if (!readiness.statusFeedback.isNullOrBlank()) {
                CocoonPillBadge(backgroundColor = palette.insetFill) {
                    Text(
                        text = readiness.statusFeedback,
                        style = CocoonTheme.typography.caption,
                        color = palette.accentStart,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WalkthroughMiniBtn(stringResource(R.string.settings_btn_a11y), focusedId == "wt_perm_a11y", onOpenAccessibilitySettings, Modifier.weight(1f))
                    WalkthroughMiniBtn(stringResource(R.string.settings_btn_overlay), focusedId == "wt_perm_overlay", onOpenOverlayPermission, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WalkthroughMiniBtn(stringResource(R.string.settings_btn_usage), focusedId == "wt_perm_usage", onOpenUsageAccessSettings, Modifier.weight(1f))
                    WalkthroughMiniBtn(stringResource(R.string.settings_btn_write), focusedId == "wt_perm_write", onOpenWriteSettings, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WalkthroughMiniBtn(stringResource(R.string.settings_btn_files), focusedId == "wt_perm_files", onOpenStorageSettings, Modifier.weight(1f))
                    WalkthroughMiniBtn(stringResource(R.string.settings_btn_cocoon_folder), focusedId == "wt_cocoon_folder", onPickCocoonFolder, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WalkthroughMiniBtn(stringResource(R.string.wt_perm_battery_btn), focusedId == "wt_perm_battery", onRequestBatteryOptimization, Modifier.weight(1f))
                    WalkthroughMiniBtn(stringResource(R.string.settings_btn_media), focusedId == "wt_perm_media", onOpenMediaAccessSettings, Modifier.weight(1f))
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(palette.insetFill)
                .border(1.dp, palette.divider, RoundedCornerShape(18.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            WalkthroughStatusLine(stringResource(R.string.settings_status_a11y), readiness.accessibilityEnabled)
            WalkthroughStatusLine(stringResource(R.string.wt_status_overlay), readiness.canDrawOverlays)
            WalkthroughStatusLine(stringResource(R.string.wt_status_usage), readiness.hasUsageStatsAccess)
            WalkthroughStatusLine(stringResource(R.string.wt_status_brightness), readiness.canWriteSettings, optional = true)
            WalkthroughStatusLine(stringResource(R.string.settings_status_files), readiness.hasAllFilesPermission, optional = true)
            WalkthroughStatusLine(stringResource(R.string.wt_status_cocoon_folder), readiness.hasCocoonStorageAccess, optional = true)
            WalkthroughStatusLine(stringResource(R.string.wt_status_battery), readiness.isIgnoringBatteryOptimizations, optional = true)
            WalkthroughStatusLine(stringResource(R.string.wt_status_media), readiness.hasMediaSessionAccess, optional = true)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.wt_cocoon_note),
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 9.5.sp,
                lineHeight = 12.sp,
                color = palette.accentStart
            )
            if (readiness.cocoonFolderPath.isNotBlank()) {
                Text(
                    text = readiness.cocoonFolderPath,
                    fontFamily = PoppinsFamily,
                    fontSize = 9.sp,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WalkthroughStatusLine(label: String, ok: Boolean, optional: Boolean = false) {
    val palette = CocoonTheme.palette
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp,
            color = palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = if (ok) palette.accentEnd else palette.textMuted,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = when {
                    ok -> stringResource(R.string.common_ready)
                    optional -> stringResource(R.string.common_optional)
                    else -> stringResource(R.string.common_required)
                },
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.5.sp,
                color = if (ok) palette.accentStart else palette.textMuted
            )
        }
    }
}

@Composable
private fun WalkthroughShortcutsStep() {
    val palette = CocoonTheme.palette
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.wt_shortcuts_title),
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = palette.textPrimary
            )
            Text(
                text = stringResource(R.string.wt_shortcuts_sub),
                style = CocoonTheme.typography.caption,
                color = palette.textMuted
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.insetFill)
                    .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.wt_shortcuts_left_header),
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    color = palette.accentStart
                )
                CheatRow(stringResource(R.string.wt_cheat_home_tap), stringResource(R.string.wt_cheat_open_aegis))
                CheatRow(stringResource(R.string.wt_cheat_home_vol), stringResource(R.string.wt_cheat_vol))
                CheatRow(stringResource(R.string.wt_cheat_home_bright), stringResource(R.string.wt_cheat_bright))
                CheatRow(stringResource(R.string.wt_cheat_home_shot_top), stringResource(R.string.wt_cheat_shot_top))
                CheatRow(stringResource(R.string.wt_cheat_home_shot_bot), stringResource(R.string.wt_cheat_shot_bot))
                CheatRow(stringResource(R.string.wt_cheat_home_focus), stringResource(R.string.wt_cheat_focus))
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.insetFill)
                    .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.wt_shortcuts_right_header),
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    color = palette.accentEnd
                )
                CheatRow(stringResource(R.string.wt_cheat_back_tap), stringResource(R.string.wt_cheat_back_normal))
                CheatRow(stringResource(R.string.wt_cheat_back_swap), stringResource(R.string.wt_cheat_swap))
                CheatRow(stringResource(R.string.wt_cheat_back_home), stringResource(R.string.wt_cheat_home_tb))
                CheatRow(stringResource(R.string.wt_cheat_back_quit), stringResource(R.string.wt_cheat_quit_tb))
                CheatRow(stringResource(R.string.wt_cheat_home_both), stringResource(R.string.wt_cheat_both))
                CheatRow(stringResource(R.string.wt_cheat_home_music), stringResource(R.string.wt_cheat_music_recents))
            }
        }
    }
}

@Composable
private fun CheatRow(combo: String, action: String) {
    val palette = CocoonTheme.palette
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = combo,
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.5.sp,
            color = palette.textPrimary,
            maxLines = 1
        )
        Text(
            text = action,
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 10.5.sp,
            color = palette.textMuted,
            maxLines = 1
        )
    }
}

@Composable
private fun WalkthroughStyleStep(
    config: OverlayConfig,
    dynamicAccent: DynamicAccentColors?,
    hasSecondaryDisplay: Boolean,
    focusedId: String,
    staticAccents: List<CocoonAccentPalette>,
    onUpdateConfig: ((OverlayConfig) -> OverlayConfig) -> Unit,
    onPreviewOverlay: () -> Unit
) {
    val palette = CocoonTheme.palette
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.wt_style_title),
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = palette.textPrimary
                )
                Text(
                    text = stringResource(R.string.wt_style_sub),
                    style = CocoonTheme.typography.caption,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier.border(
                    width = if (focusedId == "wt_preview") 2.dp else 0.dp,
                    color = if (focusedId == "wt_preview") Color.White else Color.Transparent,
                    shape = RoundedCornerShape(18.dp)
                )
            ) {
                CocoonActionCard(
                    icon = Icons.Rounded.Visibility,
                    label = stringResource(R.string.wt_test_overlay),
                    isPrimary = true,
                    onClick = onPreviewOverlay
                )
            }
        }

        // All 3 theme modes
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CocoonThemeMode.entries.forEach { mode ->
                val selected = config.themeMode == mode
                val focused = focusedId == "wt_theme_${mode.id}"
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (selected) palette.accentBrush else Brush.verticalGradient(listOf(palette.pillIdleBg, palette.insetFill)))
                        .border(
                            width = if (focused) 2.5.dp else 1.dp,
                            color = when {
                                focused && selected -> Color.White
                                focused -> palette.accentStart
                                selected -> palette.accentStart
                                else -> palette.divider
                            },
                            shape = RoundedCornerShape(11.dp)
                        )
                        .clickable { onUpdateConfig { it.copy(themeMode = mode) } },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(mode.labelRes),
                        fontFamily = PoppinsFamily,
                        fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 11.5.sp,
                        color = if (selected) palette.onAccent else palette.textPrimary
                    )
                }
            }
        }

        // Dynamic accent banner
        val dynAccent = CocoonAccentPalette.DYNAMIC
        val dynSelected = config.accentPalette == dynAccent
        val dynFocused = focusedId == "wt_accent_${dynAccent.id}"
        val ds = Color(dynamicAccent?.startArgb ?: dynAccent.startHex.toInt())
        val de = Color(dynamicAccent?.endArgb ?: dynAccent.endHex.toInt())
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(if (dynSelected) palette.cardTop else palette.insetFill)
                .border(
                    width = if (dynFocused || dynSelected) 2.dp else 1.dp,
                    color = when {
                        dynFocused -> Color.White
                        dynSelected -> de
                        else -> palette.divider
                    },
                    shape = RoundedCornerShape(11.dp)
                )
                .clickable { onUpdateConfig { it.copy(accentPalette = dynAccent) } }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(ds, de)))
            )
            Text(
                text = stringResource(R.string.accent_dynamic),
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = palette.textPrimary
            )
            Text(
                text = stringResource(R.string.accent_dynamic_desc),
                style = CocoonTheme.typography.caption,
                color = palette.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        // All 11 static accent palettes (4 per row)
        staticAccents.chunked(4).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { accent ->
                    val selected = config.accentPalette == accent
                    val focused = focusedId == "wt_accent_${accent.id}"
                    val s = Color(accent.startHex.toInt())
                    val e = Color(accent.endHex.toInt())
                    val label = accent.labelRes?.let { stringResource(it) } ?: accent.label
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(32.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.insetFill)
                            .border(
                                width = if (focused || selected) 2.dp else 1.dp,
                                color = when {
                                    focused -> Color.White
                                    selected -> e
                                    else -> palette.divider
                                },
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { onUpdateConfig { it.copy(accentPalette = accent) } }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(s, e)))
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = label,
                            fontFamily = PoppinsFamily,
                            fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 10.5.sp,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                repeat(4 - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        if (hasSecondaryDisplay) {
            val dualFocused = focusedId == "wt_dual_screen"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.insetFill)
                    .border(
                        width = if (dualFocused) 2.dp else 1.dp,
                        color = if (dualFocused) palette.accentStart else palette.divider,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .clickable { onUpdateConfig { it.copy(dualScreenOverlayEnabled = !it.dualScreenOverlayEnabled) } }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, tint = palette.accentStart, modifier = Modifier.size(18.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.settings_dual_screen_title),
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = palette.textPrimary
                        )
                        Text(
                            text = stringResource(R.string.settings_dual_screen_sub),
                            fontFamily = PoppinsFamily,
                            fontSize = 10.sp,
                            color = palette.textMuted
                        )
                    }
                }
                Switch(
                    checked = config.dualScreenOverlayEnabled,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(dualScreenOverlayEnabled = v) } },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.onAccent,
                        checkedTrackColor = palette.accentEnd
                    )
                )
            }
        }

        val swapFocused = focusedId == "wt_swap_ab"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.insetFill)
                .border(
                    width = if (swapFocused) 2.dp else 1.dp,
                    color = if (swapFocused) palette.accentStart else palette.divider,
                    shape = RoundedCornerShape(14.dp)
                )
                .clickable { onUpdateConfig { it.copy(swapConfirmCancel = !it.swapConfirmCancel) } }
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = palette.accentEnd, modifier = Modifier.size(18.dp))
                Column {
                    Text(
                        text = stringResource(R.string.settings_ctl_swap_ab_title),
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = palette.textPrimary
                    )
                    Text(
                        text = stringResource(if (config.swapConfirmCancel) R.string.wt_swap_ab_nintendo else R.string.wt_swap_ab_xbox),
                        fontFamily = PoppinsFamily,
                        fontSize = 10.sp,
                        color = palette.textMuted
                    )
                }
            }
            Switch(
                checked = config.swapConfirmCancel,
                onCheckedChange = { v -> onUpdateConfig { it.copy(swapConfirmCancel = v) } },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.onAccent,
                    checkedTrackColor = palette.accentEnd
                )
            )
        }
    }
}

@Composable
private fun WalkthroughMiniBtn(
    label: String,
    isFocused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    Box(
        modifier = modifier
            .height(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.pillIdleBg)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) palette.accentStart else palette.divider,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = PoppinsFamily,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            fontSize = 10.sp,
            color = if (isFocused) palette.accentStart else palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
