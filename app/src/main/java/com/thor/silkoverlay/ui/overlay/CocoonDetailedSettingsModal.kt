package com.thor.silkoverlay.ui.overlay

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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thor.silkoverlay.R
import com.thor.silkoverlay.system.DetailedHardwareState
import com.thor.silkoverlay.ui.components.cocoonBevelSurface
import com.thor.silkoverlay.ui.theme.CocoonTheme
import com.thor.silkoverlay.ui.theme.PoppinsFamily
import kotlin.math.roundToInt

enum class PendingExitConfirmation {
    GO_HOME,
    QUIT_GAME
}

enum class ExitTargetScope(val label: String) {
    TOP_SCREEN("Écran Haut"),
    BOTTOM_SCREEN("Écran Bas"),
    BOTH_SCREENS("Les 2 écrans");

    fun next(): ExitTargetScope {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }

    companion object {
        fun defaultFor(topHasApp: Boolean, bottomHasApp: Boolean): ExitTargetScope = when {
            topHasApp -> TOP_SCREEN
            bottomHasApp -> BOTTOM_SCREEN
            else -> TOP_SCREEN
        }
    }
}

@Composable
fun ExitConfirmationModal(
    confirmation: PendingExitConfirmation,
    topAppTitle: String?,
    bottomAppTitle: String?,
    hasBottomDisplay: Boolean,
    selectedScope: ExitTargetScope,
    focusedRow: Int, // 0 = scope selector, 1 = action buttons
    focusedButtonIndex: Int, // 0 = Confirm, 1 = Cancel
    swapConfirmCancel: Boolean,
    onSelectScope: (ExitTargetScope) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val palette = CocoonTheme.palette
    val isQuit = confirmation == PendingExitConfirmation.QUIT_GAME
    val confirmGlyph = if (swapConfirmCancel) "B" else "A"
    val cancelGlyph = if (swapConfirmCancel) "A" else "B"
    val backdropInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }

    val effectiveScope = if (hasBottomDisplay) selectedScope else ExitTargetScope.TOP_SCREEN
    val hasClosableInScope = when (effectiveScope) {
        ExitTargetScope.TOP_SCREEN -> !topAppTitle.isNullOrBlank()
        ExitTargetScope.BOTTOM_SCREEN -> !bottomAppTitle.isNullOrBlank()
        ExitTargetScope.BOTH_SCREENS -> !topAppTitle.isNullOrBlank() || !bottomAppTitle.isNullOrBlank()
    }
    val canConfirm = !isQuit || hasClosableInScope

    val headline = when {
        isQuit && effectiveScope == ExitTargetScope.TOP_SCREEN ->
            if (!topAppTitle.isNullOrBlank()) stringResource(R.string.exit_quit_top_title, topAppTitle)
            else stringResource(R.string.exit_quit_top_generic)
        isQuit && effectiveScope == ExitTargetScope.BOTTOM_SCREEN ->
            if (!bottomAppTitle.isNullOrBlank()) stringResource(R.string.exit_quit_bot_title, bottomAppTitle)
            else stringResource(R.string.exit_quit_bot_generic)
        isQuit -> stringResource(R.string.exit_quit_both_title)
        effectiveScope == ExitTargetScope.TOP_SCREEN -> stringResource(R.string.exit_home_top_title)
        effectiveScope == ExitTargetScope.BOTTOM_SCREEN -> stringResource(R.string.exit_home_bot_title)
        else -> stringResource(R.string.exit_home_both_title)
    }

    val description = when {
        isQuit && !hasClosableInScope -> when (effectiveScope) {
            ExitTargetScope.BOTTOM_SCREEN -> stringResource(R.string.exit_no_app_bottom)
            ExitTargetScope.TOP_SCREEN -> stringResource(R.string.exit_no_app_top)
            ExitTargetScope.BOTH_SCREENS -> stringResource(R.string.exit_no_app_both)
        }
        isQuit && effectiveScope == ExitTargetScope.BOTH_SCREENS -> {
            val names = listOfNotNull(topAppTitle, bottomAppTitle).distinct()
            if (names.isNotEmpty()) stringResource(R.string.exit_desc_quit_both_named, names.joinToString(" + "))
            else stringResource(R.string.exit_desc_quit_both)
        }
        isQuit -> stringResource(R.string.exit_desc_quit_single)
        effectiveScope == ExitTargetScope.BOTTOM_SCREEN -> stringResource(R.string.exit_desc_home_bottom)
        effectiveScope == ExitTargetScope.BOTH_SCREENS -> stringResource(R.string.exit_desc_home_both)
        else -> stringResource(R.string.exit_desc_home_top)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .clickable(interactionSource = backdropInteraction, indication = null, onClick = onCancel),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 468.dp)
                .fillMaxWidth()
                .cocoonBevelSurface(
                    cornerRadius = 26.dp,
                    elevation = 24.dp,
                    backgroundBrush = palette.panelBrush,
                    isDanger = isQuit
                )
                .clickable(interactionSource = cardInteraction, indication = null, onClick = {})
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(if (isQuit) palette.dangerBrush else palette.accentBrush),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isQuit) Icons.Rounded.PowerSettingsNew else Icons.Rounded.Home,
                    contentDescription = null,
                    tint = if (isQuit) Color.White else palette.onAccent,
                    modifier = Modifier.size(27.dp)
                )
            }

            Text(
                text = headline,
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                color = palette.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = description,
                style = CocoonTheme.typography.body,
                color = palette.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (hasBottomDisplay) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExitTargetScope.entries.forEach { scope ->
                            val isSelected = selectedScope == scope
                            val isPillFocused = focusedRow == 0 && isSelected
                            val pillShape = RoundedCornerShape(12.dp)
                            val pillInteraction = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(pillShape)
                                    .background(
                                        when {
                                            isSelected && isQuit -> palette.dangerBrush
                                            isSelected -> palette.accentBrush
                                            else -> Brush.verticalGradient(listOf(palette.insetFill, palette.insetFill))
                                        }
                                    )
                                    .border(
                                        width = if (isPillFocused) 2.dp else 1.dp,
                                        color = when {
                                            isPillFocused -> Color.White
                                            isSelected -> Color.Transparent
                                            else -> palette.divider
                                        },
                                        shape = pillShape
                                    )
                                    .clickable(
                                        interactionSource = pillInteraction,
                                        indication = null,
                                        onClick = { onSelectScope(scope) }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = when (scope) {
                                        ExitTargetScope.TOP_SCREEN -> stringResource(R.string.ov_top_screen)
                                        ExitTargetScope.BOTTOM_SCREEN -> stringResource(R.string.ov_bottom_screen)
                                        ExitTargetScope.BOTH_SCREENS -> stringResource(R.string.ov_both_screens)
                                    },
                                    fontFamily = PoppinsFamily,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 10.5.sp,
                                    color = when {
                                        isSelected && isQuit -> Color.White
                                        isSelected -> palette.onAccent
                                        else -> palette.textSecondary
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.exit_scope_hint),
                        style = CocoonTheme.typography.caption,
                        color = palette.textMuted,
                        fontSize = 10.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ConfirmationPillButton(
                    label = if (isQuit) stringResource(R.string.exit_btn_quit, confirmGlyph) else stringResource(R.string.exit_btn_confirm, confirmGlyph),
                    isFocused = focusedRow == 1 && focusedButtonIndex == 0,
                    isPrimary = !isQuit,
                    isDanger = isQuit,
                    enabled = canConfirm,
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f)
                )
                ConfirmationPillButton(
                    label = stringResource(R.string.exit_btn_cancel, cancelGlyph),
                    isFocused = focusedRow == 1 && focusedButtonIndex == 1,
                    onClick = onCancel,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ConfirmationPillButton(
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
        !enabled -> palette.cardBrush
        isDanger -> palette.dangerBrush
        isPrimary -> palette.accentBrush
        else -> palette.cardBrush
    }
    val fg = when {
        !enabled -> palette.textMuted
        isDanger -> Color.White
        isPrimary -> palette.onAccent
        else -> palette.textPrimary
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(46.dp)
            .cocoonBevelSurface(
                cornerRadius = 15.dp,
                elevation = if (isFocused && enabled) 10.dp else 4.dp,
                backgroundBrush = bgBrush,
                isFocused = isFocused && enabled,
                isDanger = isDanger && enabled
            )
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 12.5.sp,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
fun DetailedSettingsModal(
    hardware: DetailedHardwareState,
    hasBottomDisplay: Boolean,
    focusedIndex: Int, // 0..9
    isEditingSlider: Boolean = false,
    swapConfirmCancel: Boolean,
    onClose: () -> Unit,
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
    onOpenFullAppSettings: () -> Unit,
    onCaptureBottomScreen: (() -> Unit)? = null,
    isCompactDualScreen: Boolean = false,
    supports120Hz: Boolean = true,
    supportsJoystickLed: Boolean = true
) {
    val palette = CocoonTheme.palette
    val confirmGlyph = if (swapConfirmCancel) "B" else "A"
    val cancelGlyph = if (swapConfirmCancel) "A" else "B"
    val backdropInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isCompactDualScreen) Color(0x88000000) else Color(0xAB000000))
            .clickable(interactionSource = backdropInteraction, indication = null, onClick = onClose)
            .padding(if (isCompactDualScreen) 10.dp else 0.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = if (isCompactDualScreen) 516.dp else 758.dp)
                .fillMaxWidth()
                .heightIn(min = 240.dp, max = if (isCompactDualScreen) 392.dp else 348.dp)
                .cocoonBevelSurface(
                    cornerRadius = 24.dp,
                    elevation = 22.dp,
                    backgroundBrush = palette.panelBrush
                )
                .clickable(interactionSource = cardInteraction, indication = null, onClick = {})
                .padding(
                    horizontal = if (isCompactDualScreen) 12.dp else 18.dp,
                    vertical = if (isCompactDualScreen) 12.dp else 14.dp
                ),
            verticalArrangement = Arrangement.spacedBy(if (isCompactDualScreen) 8.dp else 10.dp)
        ) {
            // Modal header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(if (isCompactDualScreen) R.string.qs_title_compact else R.string.qs_title_full),
                        style = CocoonTheme.typography.sectionTitle,
                        color = palette.textPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = when {
                            isEditingSlider && isCompactDualScreen -> stringResource(R.string.qs_hint_edit_compact, confirmGlyph, cancelGlyph)
                            isEditingSlider -> stringResource(R.string.qs_hint_edit_full, confirmGlyph, cancelGlyph)
                            isCompactDualScreen -> stringResource(R.string.qs_hint_compact, confirmGlyph, cancelGlyph)
                            else -> stringResource(R.string.qs_hint_full, confirmGlyph, cancelGlyph)
                        },
                        style = CocoonTheme.typography.caption,
                        color = if (isEditingSlider) palette.accentStart else palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!isCompactDualScreen && hasBottomDisplay && onCaptureBottomScreen != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.cardTop)
                                .border(1.dp, palette.accentStart.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                .clickable(onClick = onCaptureBottomScreen)
                                .padding(horizontal = 11.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoCamera,
                                contentDescription = stringResource(R.string.qs_capture_bottom),
                                tint = palette.accentStart,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = stringResource(R.string.qs_capture_bottom),
                                style = CocoonTheme.typography.caption,
                                color = palette.textPrimary
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.pillIdleBg)
                            .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                            .clickable(onClick = onClose)
                            .padding(horizontal = if (isCompactDualScreen) 10.dp else 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = if (isCompactDualScreen) stringResource(R.string.common_close) else stringResource(R.string.qs_close_full, cancelGlyph),
                            style = CocoonTheme.typography.caption,
                            color = palette.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }

            // 2-column detailed controls
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (isCompactDualScreen) 9.dp else 14.dp)
            ) {
                // Left column: Displays & Lighting
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(if (isCompactDualScreen) 7.dp else 8.dp)
                ) {
                    ModalSliderRow(
                        icon = Icons.Rounded.BrightnessHigh,
                        label = stringResource(if (hasBottomDisplay) R.string.qs_bright_top else R.string.qs_bright_single),
                        percent = hardware.topBrightnessPercent,
                        isFocused = focusedIndex == 0,
                        isEditing = isEditingSlider && focusedIndex == 0,
                        confirmGlyph = confirmGlyph,
                        onValueChange = onSetTopBrightness
                    )
                    if (hasBottomDisplay) {
                        ModalSliderRow(
                            icon = Icons.Rounded.BrightnessMedium,
                            label = stringResource(R.string.qs_bright_bottom),
                            percent = hardware.bottomBrightnessPercent,
                            isFocused = focusedIndex == 1,
                            isEditing = isEditingSlider && focusedIndex == 1,
                            confirmGlyph = confirmGlyph,
                            trailingActionIcon = Icons.Rounded.Sync,
                            onTrailingAction = onSyncBrightness,
                            onValueChange = onSetBottomBrightness
                        )
                    }
                    if (supports120Hz) {
                        ModalToggleRow(
                            icon = Icons.Rounded.Speed,
                            label = stringResource(if (isCompactDualScreen) R.string.qs_refresh_compact else R.string.qs_refresh_full),
                            valueLabel = if (hardware.is120Hz) "120 Hz" else "60 Hz",
                            active = hardware.is120Hz,
                            isFocused = focusedIndex == 2,
                            onToggle = { onSetRefresh120Hz(!hardware.is120Hz) }
                        )
                    }
                    ModalToggleRow(
                        icon = Icons.Rounded.NightlightRound,
                        label = stringResource(if (isCompactDualScreen) R.string.qs_night_compact else R.string.qs_night_full),
                        valueLabel = stringResource(if (hardware.nightLightEnabled) R.string.common_on else R.string.common_off),
                        active = hardware.nightLightEnabled,
                        isFocused = focusedIndex == 3,
                        onToggle = { onSetNightLight(!hardware.nightLightEnabled) }
                    )
                    if (supportsJoystickLed) {
                        ModalSliderRow(
                            icon = Icons.Rounded.LightMode,
                            label = stringResource(R.string.qs_led),
                            percent = hardware.joystickLedPercent,
                            isFocused = focusedIndex == 4,
                            isEditing = isEditingSlider && focusedIndex == 4,
                            confirmGlyph = confirmGlyph,
                            onValueChange = onSetJoystickLed
                        )
                    }
                }

                // Vertical divider
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(palette.divider)
                )

                // Right column: Audio & Overlay App
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(if (isCompactDualScreen) 7.dp else 8.dp)
                ) {
                    ModalSliderRow(
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        label = stringResource(
                            when {
                                !hasBottomDisplay -> R.string.qs_vol_single
                                isCompactDualScreen -> R.string.qs_vol_top_compact
                                else -> R.string.qs_vol_top_full
                            }
                        ),
                        percent = hardware.mediaVolumePercent,
                        isFocused = focusedIndex == 5,
                        isEditing = isEditingSlider && focusedIndex == 5,
                        confirmGlyph = confirmGlyph,
                        onValueChange = onSetTopVolume
                    )
                    if (hasBottomDisplay) {
                        ModalSliderRow(
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            label = stringResource(if (isCompactDualScreen) R.string.qs_vol_bot_compact else R.string.qs_vol_bot_full),
                            percent = hardware.secondaryVolumePercent,
                            isFocused = focusedIndex == 6,
                            isEditing = isEditingSlider && focusedIndex == 6,
                            confirmGlyph = confirmGlyph,
                            trailingActionIcon = Icons.Rounded.Sync,
                            onTrailingAction = onSyncVolume,
                            onValueChange = onSetSecondaryVolume
                        )
                    }
                    ModalSliderRow(
                        icon = Icons.Rounded.NotificationsActive,
                        label = stringResource(if (isCompactDualScreen) R.string.qs_notif_compact else R.string.qs_notif_full),
                        percent = hardware.notificationVolumePercent,
                        isFocused = focusedIndex == 7,
                        isEditing = isEditingSlider && focusedIndex == 7,
                        confirmGlyph = confirmGlyph,
                        onValueChange = onSetNotifVolume
                    )
                    ModalToggleRow(
                        icon = Icons.Rounded.Vibration,
                        label = stringResource(if (isCompactDualScreen) R.string.qs_haptics_compact else R.string.qs_haptics_full),
                        valueLabel = stringResource(if (hardware.hapticsEnabled) R.string.common_on else R.string.common_off),
                        active = hardware.hapticsEnabled,
                        isFocused = focusedIndex == 8,
                        onToggle = { onSetHaptics(!hardware.hapticsEnabled) }
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .cocoonBevelSurface(
                                cornerRadius = 14.dp,
                                elevation = if (focusedIndex == 9) 8.dp else 4.dp,
                                backgroundBrush = palette.accentBrush,
                                isFocused = focusedIndex == 9
                            )
                            .clickable(onClick = onOpenFullAppSettings)
                            .padding(horizontal = if (isCompactDualScreen) 10.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = stringResource(if (isCompactDualScreen) R.string.qs_open_app_compact else R.string.qs_open_app_full),
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = palette.onAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = palette.onAccent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModalSliderRow(
    icon: ImageVector,
    label: String,
    percent: Int,
    isFocused: Boolean,
    isEditing: Boolean = false,
    confirmGlyph: String = "A",
    trailingActionIcon: ImageVector? = null,
    onTrailingAction: (() -> Unit)? = null,
    onValueChange: (Int) -> Unit
) {
    val palette = CocoonTheme.palette
    val clamped = percent.coerceIn(0, 100)
    var trackWidthPx by remember { mutableIntStateOf(1) }
    val shape = RoundedCornerShape(14.dp)
    val bgColor = when {
        isFocused && isEditing -> palette.accentStart.copy(alpha = 0.14f)
        isFocused -> palette.cardTop
        else -> palette.insetFill
    }
    val borderColor = if (isFocused) palette.accentStart else palette.divider
    val borderWidth = when {
        isFocused && isEditing -> 2.2.dp
        isFocused -> 1.75.dp
        else -> 1.dp
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(bgColor)
            .border(
                width = borderWidth,
                color = borderColor,
                shape = shape
            )
            .padding(horizontal = 11.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (isFocused) palette.accentStart else palette.textSecondary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = label,
                    fontFamily = PoppinsFamily,
                    fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 10.5.sp,
                    color = palette.textPrimary,
                    maxLines = 1
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (trailingActionIcon != null && onTrailingAction != null && !isEditing) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(palette.pillIdleBg)
                            .clickable(onClick = onTrailingAction),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = trailingActionIcon,
                            contentDescription = stringResource(R.string.ov_sync),
                            tint = palette.accentStart,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
                if (isFocused && !isEditing) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(palette.keyGlyphBg)
                            .border(0.75.dp, palette.accentStart.copy(alpha = 0.65f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = confirmGlyph,
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 8.sp,
                            color = palette.accentStart
                        )
                    }
                }
                Text(
                    text = if (isFocused && isEditing) "◀ $clamped% ▶" else "$clamped%",
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.5.sp,
                    color = if (isFocused) palette.accentStart else palette.textPrimary
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
                .clip(RoundedCornerShape(999.dp))
                .background(palette.bgBottom.copy(alpha = 0.55f))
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
    }
}

@Composable
private fun ModalToggleRow(
    icon: ImageVector,
    label: String,
    valueLabel: String,
    active: Boolean,
    isFocused: Boolean,
    onToggle: () -> Unit
) {
    val palette = CocoonTheme.palette
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(shape)
            .background(if (isFocused) palette.cardTop else palette.insetFill)
            .border(
                width = if (isFocused) 1.75.dp else 1.dp,
                color = if (isFocused) palette.accentStart else palette.divider,
                shape = shape
            )
            .clickable(onClick = onToggle)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active || isFocused) palette.accentStart else palette.textSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                fontFamily = PoppinsFamily,
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.sp,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(
                    if (active) palette.accentBrush
                    else Brush.verticalGradient(listOf(palette.pillIdleBg, palette.pillIdleBg))
                )
                .border(0.75.dp, if (active) palette.accentStart else palette.divider, RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 3.dp)
        ) {
            Text(
                text = valueLabel,
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 9.5.sp,
                color = if (active) palette.onAccent else palette.textSecondary
            )
        }
    }
}
