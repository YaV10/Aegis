package com.thor.silkoverlay.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccentColorExtractorTest {

    @Test
    fun extractsVibrantRedCoralAccentFromPredominantlyRedImage() {
        val width = 24
        val height = 16
        val pixels = IntArray(width * height) { 0xFFD9382E.toInt() }

        val colors = AccentColorExtractor.extractFromArgbPixels(pixels, width, height)
        val endR = (colors.endArgb ushr 16) and 0xFF
        val endG = (colors.endArgb ushr 8) and 0xFF
        val endB = colors.endArgb and 0xFF

        assertTrue("Expected red-dominant endArgb, got R=$endR G=$endG B=$endB", endR > endG && endR > endB)
        assertTrue(colors.onAccentArgb == 0xFF101A1C.toInt() || colors.onAccentArgb == 0xFFFAFAFA.toInt())
    }

    @Test
    fun ignoresBlackLetterboxBarsAndExtractsEmeraldCenter() {
        val width = 32
        val height = 18
        val pixels = IntArray(width * height) { idx ->
            val x = idx % width
            if (x < 6 || x >= width - 6) 0xFF000000.toInt() // 4:3 black bars
            else 0xFF18C97E.toInt() // Vibrant emerald game scene
        }

        val colors = AccentColorExtractor.extractFromArgbPixels(pixels, width, height)
        val endR = (colors.endArgb ushr 16) and 0xFF
        val endG = (colors.endArgb ushr 8) and 0xFF

        assertTrue("Expected green-dominant endArgb, got R=$endR G=$endG", endG > endR)
    }

    @Test
    fun grayscaleImageFallsBackToSlateMonochrome() {
        val width = 16
        val height = 16
        val pixels = IntArray(width * height) { idx ->
            val v = (idx * 255) / (width * height)
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }

        val colors = AccentColorExtractor.extractFromArgbPixels(pixels, width, height)
        assertEquals(AccentColorExtractor.monochromeFallback(), colors)
    }

    @Test
    fun chooseOnAccentReturnsDarkTextForBrightMintAndLightTextForDeepIndigo() {
        val onBrightMint = AccentColorExtractor.chooseOnAccentArgb(0xFF76D788.toInt(), 0xFF00D0B8.toInt())
        val onDeepOcean = AccentColorExtractor.chooseOnAccentArgb(0xFF8389FA.toInt(), 0xFF3140E4.toInt())

        assertEquals(0xFF101A1C.toInt(), onBrightMint)
        assertEquals(0xFFFAFAFA.toInt(), onDeepOcean)
    }
}
