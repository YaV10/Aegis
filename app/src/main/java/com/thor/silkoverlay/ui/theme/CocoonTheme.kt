package com.thor.silkoverlay.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.thor.silkoverlay.R
import com.thor.silkoverlay.system.AccentColorExtractor
import com.thor.silkoverlay.system.CocoonAccentPalette
import com.thor.silkoverlay.system.CocoonThemeMode
import com.thor.silkoverlay.system.DynamicAccentColors

val PoppinsFamily = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold)
)

@Immutable
data class CocoonPalette(
    val mode: CocoonThemeMode,
    val accent: CocoonAccentPalette,
    val isDark: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val backdropTop: Color,
    val backdropBottom: Color,
    val cardTop: Color,
    val cardBottom: Color,
    val panelTop: Color,
    val panelBottom: Color,
    val insetFill: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val iconMuted: Color,
    val divider: Color,
    val innerHighlight: Color,
    val innerShadow: Color,
    val outerShadow: Color,
    val accentStart: Color,
    val accentEnd: Color,
    val onAccent: Color,
    val dangerStart: Color,
    val dangerEnd: Color,
    val pillIdleBg: Color,
    val keyGlyphBg: Color,
    val keyGlyphBorder: Color
) {
    val backgroundBrush: Brush
        get() = Brush.verticalGradient(listOf(bgTop, bgBottom))

    val backdropBrush: Brush
        get() = Brush.verticalGradient(listOf(backdropTop, backdropBottom))

    val cardBrush: Brush
        get() = Brush.verticalGradient(listOf(cardTop, cardBottom))

    val panelBrush: Brush
        get() = Brush.verticalGradient(listOf(panelTop, panelBottom))

    val accentBrush: Brush
        get() = Brush.verticalGradient(listOf(accentStart, accentEnd))

    val dangerBrush: Brush
        get() = Brush.verticalGradient(listOf(dangerStart, dangerEnd))
}

fun resolveCocoonPalette(
    mode: CocoonThemeMode,
    accent: CocoonAccentPalette,
    dimPercent: Int = 28,
    dynamicAccent: DynamicAccentColors? = null
): CocoonPalette {
    val useDynamic = accent == CocoonAccentPalette.DYNAMIC && dynamicAccent != null
    val startArgb = if (useDynamic) dynamicAccent!!.startArgb else accent.startHex.toInt()
    val endArgb = if (useDynamic) dynamicAccent!!.endArgb else accent.endHex.toInt()
    val onAccentArgb = if (useDynamic) {
        dynamicAccent!!.onAccentArgb
    } else {
        AccentColorExtractor.chooseOnAccentArgb(startArgb, endArgb)
    }

    val accentStart = Color(startArgb)
    val accentEnd = Color(endArgb)
    val onAccent = Color(onAccentArgb)
    val dimFactor = (dimPercent.coerceIn(10, 65) / 100f)

    return when (mode) {
        CocoonThemeMode.METAMORPHOSIS_DARK -> CocoonPalette(
            mode = mode,
            accent = accent,
            isDark = true,
            bgTop = Color(0xFF2A2A2A),
            bgBottom = Color(0xFF1E1E1E),
            backdropTop = Color(0xFF2A2A2A).copy(alpha = (0.42f + dimFactor * 0.55f).coerceIn(0.45f, 0.85f)),
            backdropBottom = Color(0xFF181818).copy(alpha = (0.50f + dimFactor * 0.55f).coerceIn(0.55f, 0.90f)),
            cardTop = Color(0xE83D3D3D),
            cardBottom = Color(0xEF2A2A2A),
            panelTop = Color(0xDC343434),
            panelBottom = Color(0xE8232323),
            insetFill = Color(0x28101010),
            textPrimary = Color(0xFFFAFAFA),
            textSecondary = Color(0xCCFAFAFA),
            textMuted = Color(0x99FAFAFA),
            iconMuted = Color(0xB8FAFAFA),
            divider = Color(0x1AFAFAFA),
            innerHighlight = Color(0x38FAFAFA),
            innerShadow = Color(0x88111111),
            outerShadow = Color(0x66000000),
            accentStart = accentStart,
            accentEnd = accentEnd,
            onAccent = onAccent,
            dangerStart = Color(0xFFFF867C),
            dangerEnd = Color(0xFFE53935),
            pillIdleBg = Color(0x18FAFAFA),
            keyGlyphBg = Color(0x26FAFAFA),
            keyGlyphBorder = Color(0x40FAFAFA)
        )

        CocoonThemeMode.TRUE_OLED -> CocoonPalette(
            mode = mode,
            accent = accent,
            isDark = true,
            bgTop = Color(0xFF0A0A0A),
            bgBottom = Color(0xFF000000),
            backdropTop = Color(0xFF050505).copy(alpha = (0.50f + dimFactor * 0.55f).coerceIn(0.55f, 0.90f)),
            backdropBottom = Color(0xFF000000).copy(alpha = (0.58f + dimFactor * 0.55f).coerceIn(0.62f, 0.94f)),
            cardTop = Color(0xED1F1F1F),
            cardBottom = Color(0xF5101010),
            panelTop = Color(0xE6161616),
            panelBottom = Color(0xF20A0A0A),
            insetFill = Color(0x38000000),
            textPrimary = Color(0xFFFAFAFA),
            textSecondary = Color(0xCCFAFAFA),
            textMuted = Color(0x99FAFAFA),
            iconMuted = Color(0xB3FAFAFA),
            divider = Color(0x1FFFFFFF),
            innerHighlight = Color(0x2AFFFFFF),
            innerShadow = Color(0xB3000000),
            outerShadow = Color(0x99000000),
            accentStart = accentStart,
            accentEnd = accentEnd,
            onAccent = onAccent,
            dangerStart = Color(0xFFFF8A80),
            dangerEnd = Color(0xFFD32F2F),
            pillIdleBg = Color(0x1AFFFFFF),
            keyGlyphBg = Color(0x22FFFFFF),
            keyGlyphBorder = Color(0x38FFFFFF)
        )

        CocoonThemeMode.FLOAT_LIGHT -> CocoonPalette(
            mode = mode,
            accent = accent,
            isDark = false,
            bgTop = Color(0xFFEFEFF3),
            bgBottom = Color(0xFFCFCFDB),
            backdropTop = Color(0xFFEFEFF3).copy(alpha = (0.48f + dimFactor * 0.45f).coerceIn(0.50f, 0.85f)),
            backdropBottom = Color(0xFFCFCFDB).copy(alpha = (0.56f + dimFactor * 0.45f).coerceIn(0.58f, 0.90f)),
            cardTop = Color(0xF2FFFFFF),
            cardBottom = Color(0xF5F1F6FA),
            panelTop = Color(0xE8FBFDFE),
            panelBottom = Color(0xF0EBF1F7),
            insetFill = Color(0x18212121),
            textPrimary = Color(0xFF212121),
            textSecondary = Color(0xCC212121),
            textMuted = Color(0x99212121),
            iconMuted = Color(0xB0212121),
            divider = Color(0x1C212121),
            innerHighlight = Color(0xD9FFFFFF),
            innerShadow = Color(0x30212121),
            outerShadow = Color(0x33212121),
            accentStart = accentStart,
            accentEnd = accentEnd,
            onAccent = onAccent,
            dangerStart = Color(0xFFFF7961),
            dangerEnd = Color(0xFFD32F2F),
            pillIdleBg = Color(0x14212121),
            keyGlyphBg = Color(0x1A212121),
            keyGlyphBorder = Color(0x33212121)
        )
    }
}

@Immutable
data class CocoonTypography(
    val displayTitle: TextStyle = TextStyle(
        fontFamily = PoppinsFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 23.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    val sectionTitle: TextStyle = TextStyle(
        fontFamily = PoppinsFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    val cardTitle: TextStyle = TextStyle(
        fontFamily = PoppinsFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp
    ),
    val body: TextStyle = TextStyle(
        fontFamily = PoppinsFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    val caption: TextStyle = TextStyle(
        fontFamily = PoppinsFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    ),
    val metric: TextStyle = TextStyle(
        fontFamily = PoppinsFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 16.sp
    )
)

val LocalCocoonPalette = staticCompositionLocalOf {
    resolveCocoonPalette(CocoonThemeMode.METAMORPHOSIS_DARK, CocoonAccentPalette.FRESH)
}

val LocalCocoonTypography = staticCompositionLocalOf { CocoonTypography() }

object CocoonTheme {
    val palette: CocoonPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalCocoonPalette.current

    val typography: CocoonTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalCocoonTypography.current
}

@Composable
fun CocoonThemeProvider(
    themeMode: CocoonThemeMode,
    accentPalette: CocoonAccentPalette,
    dimPercent: Int = 28,
    dynamicAccent: DynamicAccentColors? = null,
    content: @Composable () -> Unit
) {
    val rawPalette = resolveCocoonPalette(themeMode, accentPalette, dimPercent, dynamicAccent)
    val animatedStart by animateColorAsState(
        targetValue = rawPalette.accentStart,
        animationSpec = tween(durationMillis = 240),
        label = "accentStart"
    )
    val animatedEnd by animateColorAsState(
        targetValue = rawPalette.accentEnd,
        animationSpec = tween(durationMillis = 240),
        label = "accentEnd"
    )
    val animatedOnAccent by animateColorAsState(
        targetValue = rawPalette.onAccent,
        animationSpec = tween(durationMillis = 240),
        label = "onAccent"
    )
    val palette = rawPalette.copy(
        accentStart = animatedStart,
        accentEnd = animatedEnd,
        onAccent = animatedOnAccent
    )
    CompositionLocalProvider(
        LocalCocoonPalette provides palette,
        LocalCocoonTypography provides CocoonTypography(),
        content = content
    )
}
