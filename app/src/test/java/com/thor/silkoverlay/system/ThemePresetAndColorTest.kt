package com.thor.silkoverlay.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePresetAndColorTest {

    @Test
    fun hexColor_parseAndFormatRoundTrip() {
        val argb = AccentColorExtractor.parseHexColor("#b64cf2")
        assertNotNull(argb)
        assertEquals("#B64CF2", AccentColorExtractor.formatHexColor(argb!!))
        assertEquals("#00FF88", AccentColorExtractor.formatHexColor(AccentColorExtractor.parseHexColor("00ff88")!!))
        assertNull(AccentColorExtractor.parseHexColor("#12345"))
        assertNull(AccentColorExtractor.parseHexColor("GGGGGG"))
    }

    @Test
    fun hsbRoundTrip_preservesPrimaryAndCustomColors() {
        val samples = listOf(0xFFE04856.toInt(), 0xFF18B884.toInt(), 0xFFB64CF2.toInt(), 0xFF3A8BF5.toInt())
        for (sample in samples) {
            val (h, s, b) = AccentColorExtractor.argbToHsb(sample)
            val rebuilt = AccentColorExtractor.hsbToArgb(h, s, b)
            assertEquals(sample, rebuilt)
        }
        val grad = AccentColorExtractor.fromCustomArgb(0xFFB64CF2.toInt())
        assertTrue(grad.startArgb != 0 && grad.endArgb != 0)
    }

    @Test
    fun accentLegacyIds_migrateCleanly() {
        assertEquals(CocoonAccentPalette.MINT, CocoonAccentPalette.fromId("fresh"))
        assertEquals(CocoonAccentPalette.TANGERINE, CocoonAccentPalette.fromId("silk"))
        assertEquals(CocoonAccentPalette.GOLD, CocoonAccentPalette.fromId("sunflower"))
        assertEquals(CocoonAccentPalette.CUSTOM, CocoonAccentPalette.fromId("custom"))
    }

    @Test
    fun themePresetCodec_roundTripsFullLookAndFeel() {
        val custom = OverlayConfig(
            themeMode = CocoonThemeMode.TRUE_OLED,
            accentPalette = CocoonAccentPalette.CUSTOM,
            customAccentHex = "#FF3399",
            surfaceMaterial = SurfaceMaterial.SOLID,
            blurRadiusPx = 12,
            dimPercent = 40,
            rimHighlightPercent = 85,
            focusCursorStyle = FocusCursorStyle.SOFT_GLOW,
            cursorThicknessPercent = 125,
            cornerStyle = CornerStyle.ROUNDED,
            backdropMode = OverlayBackdropMode.GAME_HERO,
            animationSpeed = AnimationSpeed.FAST
        )
        val encoded = ThemePresetCodec.encode(custom)
        assertTrue(encoded.startsWith("AEGIS-1:"))

        val decoded = ThemePresetCodec.apply(encoded, OverlayConfig())
        assertNotNull(decoded)
        assertEquals(custom.themeMode, decoded!!.themeMode)
        assertEquals(custom.accentPalette, decoded.accentPalette)
        assertEquals(custom.customAccentHex, decoded.customAccentHex)
        assertEquals(custom.surfaceMaterial, decoded.surfaceMaterial)
        assertEquals(custom.blurRadiusPx, decoded.blurRadiusPx)
        assertEquals(custom.dimPercent, decoded.dimPercent)
        assertEquals(custom.rimHighlightPercent, decoded.rimHighlightPercent)
        assertEquals(custom.focusCursorStyle, decoded.focusCursorStyle)
        assertEquals(custom.cursorThicknessPercent, decoded.cursorThicknessPercent)
        assertEquals(custom.cornerStyle, decoded.cornerStyle)
        assertEquals(custom.backdropMode, decoded.backdropMode)
        assertEquals(custom.animationSpeed, decoded.animationSpeed)

        assertNull(ThemePresetCodec.apply("INVALID", OverlayConfig()))
    }
}
