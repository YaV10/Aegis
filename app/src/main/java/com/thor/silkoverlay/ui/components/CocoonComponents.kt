package com.thor.silkoverlay.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thor.silkoverlay.system.FocusCursorStyle
import com.thor.silkoverlay.ui.theme.CocoonTheme
import com.thor.silkoverlay.ui.theme.PoppinsFamily
import kotlin.math.roundToInt

/**
 * Applies the signature Cocoon 3.0 ("Metamorphosis") tactile bevel surface:
 * soft drop shadow, vertical gradient fill, subtle top specular inner highlight,
 * bottom inner shadow, and an animated glowing focus ring when selected via gamepad.
 */
fun Modifier.cocoonBevelSurface(
    cornerRadius: Dp = 18.dp,
    elevation: Dp = 8.dp,
    backgroundBrush: Brush? = null,
    isFocused: Boolean = false,
    isDanger: Boolean = false,
    highlightOverride: Color? = null,
    shadowOverride: Color? = null
): Modifier = composed {
    val palette = CocoonTheme.palette
    val effectiveCorner = if (cornerRadius >= 900.dp) cornerRadius else cornerRadius * palette.cornerScale
    val shape = RoundedCornerShape(effectiveCorner)
    val fillBrush = backgroundBrush ?: palette.cardBrush
    val baseHighlight = highlightOverride ?: palette.innerHighlight
    val topHighlight = baseHighlight.copy(alpha = (baseHighlight.alpha * palette.rimHighlightScale).coerceIn(0f, 1f))
    val bottomShadow = shadowOverride ?: palette.innerShadow
    val focusStrokeBrush = if (isDanger) palette.dangerBrush else palette.accentBrush
    val cursorStyle = palette.focusCursorStyle

    val focusScale by animateFloatAsState(
        targetValue = if (isFocused) 1.035f else 1f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "cocoonFocusScale"
    )

    val focusAlpha by animateFloatAsState(
        targetValue = if (isFocused) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "cocoonFocusAlpha"
    )

    val pulseAlpha = if (isFocused && cursorStyle == FocusCursorStyle.OUTLINED_ANIMATED) {
        val infinite = rememberInfiniteTransition(label = "focusPulse")
        val p by infinite.animateFloat(
            initialValue = 0.72f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(850),
                repeatMode = RepeatMode.Reverse
            ),
            label = "focusPulseAlpha"
        )
        p
    } else {
        1f
    }

    this
        .scale(focusScale)
        .shadow(
            elevation = if (isFocused) elevation + 6.dp else elevation,
            shape = shape,
            ambientColor = palette.outerShadow,
            spotColor = if (isFocused) {
                (if (isDanger) palette.dangerEnd else palette.accentEnd).copy(alpha = 0.45f)
            } else {
                palette.outerShadow
            }
        )
        .clip(shape)
        .background(fillBrush)
        .drawWithContent {
            drawContent()
            val radiusPx = effectiveCorner.toPx()
            val strokePx = 1.25.dp.toPx()

            // Top specular bevel + bottom inner shadow (scaled by rim highlight preference)
            val bevelBrush = Brush.verticalGradient(
                0f to topHighlight,
                0.28f to Color.Transparent,
                0.72f to Color.Transparent,
                1f to bottomShadow
            )
            drawRoundRect(
                brush = bevelBrush,
                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                size = Size(size.width - strokePx, size.height - strokePx),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
                style = Stroke(width = strokePx)
            )

            // Subtle top glass sheen line
            if (palette.rimHighlightScale > 0.05f) {
                drawLine(
                    color = topHighlight.copy(alpha = (topHighlight.alpha * 0.85f).coerceIn(0f, 1f)),
                    start = Offset(radiusPx * 0.8f, strokePx),
                    end = Offset(size.width - radiusPx * 0.8f, strokePx),
                    strokeWidth = 1.dp.toPx()
                )
            }

            // Active gamepad focus ring (Static / Animated Pulse / Soft Glow)
            if (focusAlpha > 0.01f) {
                val effectiveFocusAlpha = (focusAlpha * pulseAlpha).coerceIn(0f, 1f)
                if (cursorStyle == FocusCursorStyle.SOFT_GLOW) {
                    drawRoundRect(
                        color = (if (isDanger) palette.dangerEnd else palette.accentEnd).copy(alpha = 0.14f * effectiveFocusAlpha),
                        topLeft = Offset.Zero,
                        size = size,
                        cornerRadius = CornerRadius(radiusPx, radiusPx)
                    )
                }
                val baseRingDp = if (cursorStyle == FocusCursorStyle.SOFT_GLOW) 3.0.dp else 2.4.dp
                val ringWidth = (baseRingDp * palette.cursorThicknessScale).toPx()
                drawRoundRect(
                    brush = focusStrokeBrush,
                    topLeft = Offset(ringWidth / 2f, ringWidth / 2f),
                    size = Size(size.width - ringWidth, size.height - ringWidth),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = ringWidth),
                    alpha = effectiveFocusAlpha
                )
            }
        }
}

@Composable
fun CocoonPillBadge(
    modifier: Modifier = Modifier,
    backgroundColor: Color? = null,
    content: @Composable () -> Unit
) {
    val palette = CocoonTheme.palette
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor ?: palette.pillIdleBg)
            .border(1.dp, palette.divider, shape)
            .padding(horizontal = 11.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
fun CocoonActionCard(
    icon: ImageVector,
    label: String,
    keyHint: String? = null,
    isFocused: Boolean = false,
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
    val contentColor = when {
        !enabled -> palette.textMuted
        isPrimary -> palette.onAccent
        isDanger && isFocused -> Color.White
        isDanger -> palette.dangerStart
        else -> palette.textPrimary
    }

    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.48f)
            .height(50.dp)
            .cocoonBevelSurface(
                cornerRadius = 16.dp,
                elevation = if (isPrimary) 10.dp else 5.dp,
                backgroundBrush = bgBrush,
                isFocused = isFocused && enabled,
                isDanger = isDanger && !isPrimary,
                highlightOverride = if (isPrimary) Color(0x70FFFFFF) else null,
                shadowOverride = if (isPrimary) Color(0x40000000) else null
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = CocoonTheme.typography.cardTitle,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!keyHint.isNullOrBlank() && enabled) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(21.dp)
                    .clip(CircleShape)
                    .background(
                        if (isPrimary) Color(0x2E000000)
                        else if (isDanger && isFocused) Color(0x38000000)
                        else palette.keyGlyphBg
                    )
                    .border(
                        1.dp,
                        if (isPrimary || (isDanger && isFocused)) Color(0x33FFFFFF) else palette.keyGlyphBorder,
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = keyHint,
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = contentColor
                )
            }
        }
    }
}

@Composable
fun CocoonBumperCap(
    label: String,
    isPressed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessHigh),
        label = "bumperScale"
    )
    val textColor by animateColorAsState(
        targetValue = if (isPressed) palette.onAccent else palette.textPrimary,
        label = "bumperTextColor"
    )
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .scale(scale)
            .widthIn(min = 44.dp)
            .height(30.dp)
            .clip(shape)
            .background(
                if (isPressed) palette.accentBrush
                else Brush.verticalGradient(listOf(palette.keyGlyphBg, palette.pillIdleBg))
            )
            .border(
                width = 1.dp,
                color = if (isPressed) palette.accentStart else palette.keyGlyphBorder,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = textColor,
            maxLines = 1
        )
    }
}

/**
 * Dual-column Cocoon slider card with live L1/R1 or L2/R2 physical trigger badges
 * that light up and depress when held on the AYN Thor.
 */
@Composable
fun CocoonBumperSliderCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    percent: Int,
    leftKeyLabel: String,
    rightKeyLabel: String,
    isLeftPressed: Boolean,
    isRightPressed: Boolean,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val clamped = percent.coerceIn(0, 100)
    val animatedFill by animateFloatAsState(
        targetValue = clamped / 100f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium),
        label = "sliderFill"
    )
    var trackWidthPx by remember { mutableIntStateOf(1) }

    Column(
        modifier = modifier
            .cocoonBevelSurface(
                cornerRadius = 20.dp,
                elevation = 8.dp,
                backgroundBrush = palette.panelBrush,
                isFocused = isLeftPressed || isRightPressed
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(palette.accentBrush),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = palette.onAccent,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = CocoonTheme.typography.sectionTitle,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = CocoonTheme.typography.caption,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            CocoonPillBadge(backgroundColor = palette.insetFill) {
                Text(
                    text = "$clamped%",
                    style = CocoonTheme.typography.metric,
                    color = palette.textPrimary
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CocoonBumperCap(
                label = leftKeyLabel,
                isPressed = isLeftPressed,
                onClick = onLeftClick
            )
            Spacer(modifier = Modifier.width(10.dp))

            // Inset Cocoon progress track (also draggable via touch)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(16.dp)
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
                                // Upper glossy highlight typical of Cocoon 3.0 pills
                                drawRoundRect(
                                    color = Color(0x55FFFFFF),
                                    topLeft = Offset(2.dp.toPx(), 1.dp.toPx()),
                                    size = Size(
                                        (size.width - 4.dp.toPx()).coerceAtLeast(0f),
                                        size.height * 0.34f
                                    ),
                                    cornerRadius = CornerRadius(size.height, size.height)
                                )
                            }
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))
            CocoonBumperCap(
                label = rightKeyLabel,
                isPressed = isRightPressed,
                onClick = onRightClick
            )
        }
    }
}

@Composable
fun ControllerPromptItem(
    glyph: String,
    label: String,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val isWide = glyph.length > 2
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .height(21.dp)
                .widthIn(min = if (isWide) 32.dp else 21.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(palette.keyGlyphBg)
                .border(1.dp, palette.keyGlyphBorder, RoundedCornerShape(999.dp))
                .padding(horizontal = if (isWide) 7.dp else 0.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = glyph,
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = palette.textPrimary,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = CocoonTheme.typography.caption,
            color = palette.textSecondary,
            maxLines = 1
        )
    }
}
